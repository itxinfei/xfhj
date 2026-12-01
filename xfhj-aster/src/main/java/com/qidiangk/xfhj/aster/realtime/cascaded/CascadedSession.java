package com.qidiangk.xfhj.aster.realtime.cascaded;

import com.alibaba.dashscope.audio.omni.OmniRealtimeCallback;
import com.alibaba.dashscope.audio.omni.OmniRealtimeConfig;
import com.alibaba.dashscope.audio.omni.OmniRealtimeConversation;
import com.alibaba.dashscope.audio.omni.OmniRealtimeModality;
import com.alibaba.dashscope.audio.omni.OmniRealtimeParam;
import com.alibaba.dashscope.audio.omni.OmniRealtimeTranscriptionParam;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.qidiangk.xfhj.aster.realtime.model.RealtimeModelSession;
import com.qidiangk.xfhj.aster.realtime.model.RealtimeSessionConfig;
import com.qidiangk.xfhj.aster.realtime.model.RealtimeSessionListener;
import com.qidiangk.xfhj.aster.tripartite.dashscope.DashScopeQwenTtsClient;
import com.qidiangk.xfhj.aster.tripartite.property.DashScopeProperty;
import lombok.extern.slf4j.Slf4j;
import com.qidiangk.xfhj.aster.internal.audio.TtsClient;
import com.qidiangk.xfhj.aster.internal.audio.TtsResult;
import com.qidiangk.xfhj.platform.util.BeanUtil;
import com.qidiangk.xfhj.platform.util.Fc;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * 级联式实时对话会话（ASR → 文本大模型 → TTS）
 * <br/>
 * 把"听得懂 + 想得出 + 说得出"三段拆开拼装，目的是让只有文本能力的大模型（DeepSeek、智谱、Kimi、
 * 火山方舟、百川、阶跃、零一万物等 OpenAI 兼容端点）也能接进电话：
 * <ul>
 *   <li>上行：媒体线程收到的 8kHz PCM 实时转发给百炼 Qwen-ASR，断句交给服务端 VAD</li>
 *   <li>中间：ASR 每吐一句话，进对话历史并调对话补全接口拿回复</li>
 *   <li>下行：回复文本走 TTS 流式合成，边合成边按帧回调 {@code onBotAudio}，交给上层匀速播放</li>
 * </ul>
 * <br/>
 * <b>为什么用长连接而不是"每句一次识别"</b>：Qwen-ASR 的实时接口按音频时间轴推进，
 * 整段音频突发灌入服务端不会触发 VAD；而长连接里音频按真实节奏流入，用户说完约 800ms 即可出文本，
 * 延迟最低，且一次连接可连续识别多句。
 * <br/>
 * <b>线程约束</b>：{@link #appendAudio} 运行在媒体读取线程，只做能量判定 + 转发，不做任何阻塞调用；
 * 对话与合成在虚拟线程里跑，播报串行（同一时刻只有一句在说）。
 *
 * @author mr.g
 */
@Slf4j
public class CascadedSession implements RealtimeModelSession {

    /** 电话侧采样率（8kHz 16bit 单声道） */
    public static final int RATE = 8000;

    /** 每帧时长（ms） */
    private static final int FRAME_MS = 20;

    /** 有效语音最少帧数（低于此值视为噪声，不触发"用户开口"） */
    private static final int MIN_SPEECH_FRAMES = 5;

    /** 默认能量阈值（归一化 RMS，0~1；电话话音通常 0.05~0.3，线路底噪 0.005~0.02） */
    private static final double DEFAULT_VAD_THRESHOLD = 0.02;

    /** 默认服务端 VAD 断句静音（ms） */
    private static final int DEFAULT_SILENCE_MS = 800;

    /** 对话历史保留条数（user/assistant 各算一条） */
    private static final int HISTORY_LIMIT = 20;

    private final RealtimeSessionConfig config;
    private final RealtimeSessionListener listener;
    private final ObjectMapper objectMapper;
    private final DashScopeProperty dashScope;
    private final OpenAiChatClient chatClient;

    /** 采样率与断句参数（构造时定死，媒体线程只读） */
    private final int silenceMs;
    private final double vadThreshold;

    /** ASR 长连接 / TTS 客户端（每通电话各建一份） */
    private AsrStream asrStream;
    private TtsClient ttsClient;

    /** 播报串行锁：同一时刻只说一句 */
    private final Object speakLock = new Object();

    private final AtomicBoolean speaking = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    /** 打断代际：每次 cancelResponse 自增，TTS 按代际丢弃后续音频 */
    private final AtomicLong epoch = new AtomicLong(0);

    /** 对话历史（user/assistant 交替） */
    private final List<Map<String, Object>> history = new ArrayList<>();

    // ── 以下状态只在媒体线程读写，无需同步 ──
    private boolean inSpeech = false;
    private int speechFrames = 0;
    private int silentFrames = 0;

    public CascadedSession(RealtimeSessionConfig config, RealtimeSessionListener listener,
                           DashScopeProperty dashScope, ObjectMapper objectMapper) {
        this.config = config;
        this.listener = listener;
        this.dashScope = dashScope;
        this.objectMapper = objectMapper;
        this.chatClient = new OpenAiChatClient(objectMapper);
        this.silenceMs = resolveSilenceMs(config);
        this.vadThreshold = resolveVadThreshold(config);
    }

    // ─────────────────────────── RealtimeModelSession ───────────────────────────

    @Override
    public void connect() {
        if (closed.get()) {
            throw new IllegalStateException("会话已关闭");
        }
        // 对话模型必填项校验：宁可拨号时立刻报错，也不要接通后沉默
        if (Fc.isBlank(config.getUrl())) {
            throw new IllegalStateException("级联模式需要填写模型地址（OpenAI 兼容接口，如 https://api.deepseek.com/v1）");
        }
        if (Fc.isBlank(config.getApiKey())) {
            throw new IllegalStateException("级联模式需要填写 API Key");
        }
        initAsr();
        initTts();
        if (config.hasTools()) {
            log.warn("[Cascaded] 级联模式暂不支持 Function Calling, 已忽略 {} 个工具定义", config.getTools().size());
        }
        listener.onSessionConfigured(RATE);
        log.info("[Cascaded] 会话就绪, model={}, url={}, asr={}, tts={}, voice={}, 断句={}ms",
                config.getModel(), config.getUrl(),
                dashScope.getAsrOption().getModel(), dashScope.getTtsOption().getModel(),
                dashScope.getTtsOption().getVoice(), silenceMs);
    }

    @Override
    public void appendAudio(byte[] pcm) {
        if (closed.get() || Fc.isNull(pcm) || pcm.length == 0) {
            return;
        }
        // ① 上行音频实时转发给 ASR：断句由服务端 VAD 负责，本地不再缓冲整句
        AsrStream asr = asrStream;
        if (Fc.notNull(asr)) {
            asr.send(pcm);
        }

        // ② 本地能量判定：只负责"用户是否开口"，用于打断播报与话务状态
        boolean voiced = level(pcm) >= vadThreshold;
        if (voiced) {
            if (!inSpeech) {
                inSpeech = true;
                silentFrames = 0;
                speechFrames = 0;
                // 用户抢话：立即停掉本地播报，并通知编排层做打断处理
                if (speaking.get()) {
                    interruptLocal();
                }
                listener.onUserSpeechStarted();
            }
            speechFrames++;
        } else if (inSpeech) {
            silentFrames++;
            if (silentFrames * FRAME_MS >= silenceMs) {
                inSpeech = false;
                if (speechFrames >= MIN_SPEECH_FRAMES) {
                    listener.onUserSpeechStopped();
                }
                speechFrames = 0;
                silentFrames = 0;
            }
        }
    }

    @Override
    public void cancelResponse() {
        if (closed.get()) {
            return;
        }
        interruptLocal();
        log.info("[Cascaded] 已打断本轮播报, epoch={}", epoch.get());
    }

    @Override
    public void speakText(String text) {
        if (closed.get() || Fc.isBlank(text)) {
            return;
        }
        long myEpoch = epoch.get();
        Thread.ofVirtual().name("cascaded-speak-", 0).start(() -> speakInternal(text, myEpoch));
    }

    @Override
    public void speakInstruction(String instruction) {
        if (closed.get() || Fc.isBlank(instruction)) {
            return;
        }
        long myEpoch = epoch.get();
        Thread.ofVirtual().name("cascaded-instruct-", 0).start(() -> {
            String reply;
            try {
                List<Map<String, Object>> messages = buildMessages();
                messages.add(Map.of("role", "user", "content", "（系统指令，请直接播报给用户）" + instruction));
                OpenAiChatClient.ChatResult result =
                        chatClient.chatWithUsage(config.getUrl(), config.getApiKey(), config.getModel(), messages, temperature());
                reportUsage(result);
                reply = result.text();
            } catch (Exception e) {
                // 指令生成失败不影响话务：退化为通用兜底文案
                log.warn("[Cascaded] 指令播报生成失败, 退化固定文案: {}", e.getMessage());
                reply = "您好，请问还有什么可以帮您？";
            }
            speakInternal(reply, myEpoch);
        });
    }

    @Override
    public void startConversation() {
        speakText("您好，请问有什么可以帮您？");
    }

    @Override
    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        epoch.incrementAndGet();
        speaking.set(false);
        AsrStream asr = asrStream;
        asrStream = null;
        if (Fc.notNull(asr)) {
            asr.close();
        }
        closeTts();
        listener.onClosed(1000, "cascaded closed");
        log.info("[Cascaded] 会话已关闭, 历史消息数={}", history.size());
    }

    // ─────────────────────────── 单轮处理 ───────────────────────────

    /** 上报本轮 LLM 的 token 用量；服务端没给 usage 就不报，不本地估算 */
    private void reportUsage(OpenAiChatClient.ChatResult result) {
        if (result == null || (result.promptTokens() <= 0 && result.completionTokens() <= 0)) {
            return;
        }
        listener.onUsage(result.promptTokens(), result.completionTokens());
    }

    /** ASR 吐出一句完整的话：进历史 → 调对话模型 → 播报 */
    private void handleUserSentence(String userText) {
        if (closed.get() || Fc.isBlank(userText)) {
            return;
        }
        listener.onUserTranscript(userText);
        appendHistory("user", userText);

        Thread.ofVirtual().name("cascaded-turn-", 0).start(() -> {
            if (closed.get()) {
                return;
            }
            String reply;
            try {
                OpenAiChatClient.ChatResult result = chatClient.chatWithUsage(config.getUrl(), config.getApiKey(),
                        config.getModel(), buildMessages(), temperature());
                reportUsage(result);
                reply = result.text();
            } catch (Exception e) {
                log.warn("[Cascaded] 对话接口调用失败: {}", e.getMessage());
                listener.onError("对话接口调用失败：" + e.getMessage());
                return;
            }
            appendHistory("assistant", reply);
            speakInternal(reply, epoch.get());
        });
    }

    /** TTS 播报一段文本：行内串行，边合成边回调音频 */
    private void speakInternal(String text, long myEpoch) {
        if (closed.get() || Fc.isBlank(text)) {
            return;
        }
        synchronized (speakLock) {
            // 排队期间已被打断或已挂机，直接放弃
            if (closed.get() || myEpoch != epoch.get()) {
                log.debug("[Cascaded] 播报已被取消(排队期间打断), epoch={}", myEpoch);
                return;
            }
            TtsClient client = ttsClient;
            if (Fc.isNull(client)) {
                listener.onError("TTS 客户端未初始化");
                return;
            }
            speaking.set(true);
            listener.onResponseCreated();
            listener.onBotTranscript(text);
            long startAt = System.currentTimeMillis();
            try {
                TtsResult result = client.process(text, new BotAudioSink(myEpoch));
                result.future().join();
            } catch (Exception e) {
                log.warn("[Cascaded] 语音合成失败: {}", e.getMessage());
                listener.onError("语音合成失败：" + e.getMessage());
            } finally {
                speaking.set(false);
                boolean truncated = myEpoch != epoch.get();
                listener.onBotAudioDone();
                listener.onResponseDone(truncated);
                log.info("[Cascaded] 播报结束, 耗时={}ms, 文本长度={}, 被打断={}",
                        System.currentTimeMillis() - startAt, text.length(), truncated);
            }
        }
    }

    // ─────────────────────────── 内部工具 ───────────────────────────

    private void initAsr() {
        DashScopeProperty prop = copyProperty();
        DashScopeProperty.AsrOption asrOpt = prop.getAsrOption();
        // 级联送的是电话侧裸 PCM（无 RIFF 头），采样率固定 8kHz
        asrOpt.setSampleRate(RATE);
        asrOpt.setFormat("pcm");
        asrOpt.setEnableTurnDetection(Boolean.TRUE);
        asrOpt.setMaxEndSilence(silenceMs);
        asrOpt.setTurnDetectionThreshold((float) vadThreshold);
        applyModelParam(asrOpt, "asrModel", asrOpt::setModel);
        applyModelParam(asrOpt, "asrLanguage", asrOpt::setLanguage);
        try {
            asrStream = new AsrStream(prop, this::handleUserSentence);
            asrStream.start();
        } catch (Exception e) {
            throw new IllegalStateException("ASR 初始化失败（检查 ivr.dashscope.apiKey 是否配置）：" + e.getMessage(), e);
        }
    }

    private void initTts() {
        DashScopeProperty prop = copyProperty();
        prop.getTtsOption().setSampleRate(RATE);
        // 音色只认级联专用参数 ttsVoice：智能体上的 voice 是给端对端 Omni 模型准备的，
        // 直接拿来喂 Qwen-TTS 会因音色不存在而整段合成失败
        applyModelParam(prop.getTtsOption(), "ttsVoice", prop.getTtsOption()::setVoice);
        applyModelParam(prop.getTtsOption(), "ttsModel", prop.getTtsOption()::setModel);
        if (Fc.notNull(config.getModelParams().get("speechRate"))) {
            try {
                prop.getTtsOption().setSpeechRate(Float.parseFloat(String.valueOf(config.getModelParams().get("speechRate"))));
            } catch (NumberFormatException ignored) {
                // 配错就用默认语速，不影响通话
            }
        }
        try {
            ttsClient = new DashScopeQwenTtsClient(prop);
        } catch (Exception e) {
            throw new IllegalStateException("TTS 初始化失败（检查 ivr.dashscope.apiKey 是否配置）：" + e.getMessage(), e);
        }
    }

    /** 复制全局配置，避免改采样率/音色时污染其他会话 */
    private DashScopeProperty copyProperty() {
        if (Fc.isNull(dashScope)) {
            throw new IllegalStateException("缺少 ivr.dashscope 配置");
        }
        DashScopeProperty prop = BeanUtil.copyProperties(dashScope, DashScopeProperty.class);
        prop.setAsrOption(BeanUtil.copyProperties(dashScope.getAsrOption(), DashScopeProperty.AsrOption.class));
        prop.setTtsOption(BeanUtil.copyProperties(dashScope.getTtsOption(), DashScopeProperty.TtsOption.class));
        if (Fc.isBlank(prop.getApiKey()) || prop.getApiKey().startsWith("${")) {
            throw new IllegalStateException("缺少 DASHSCOPE_API_KEY（ASR/TTS 走百炼，需配置该项）");
        }
        return prop;
    }

    /** 从 modelParams 取覆盖项（后台可配，未配则沿用全局默认） */
    private void applyModelParam(Object option, String key, Consumer<String> setter) {
        Object value = config.getModelParams().get(key);
        if (Fc.notNull(value) && Fc.isNotBlank(String.valueOf(value))) {
            setter.accept(String.valueOf(value));
        }
    }

    private static int resolveSilenceMs(RealtimeSessionConfig config) {
        if (Fc.notNull(config.getSilenceDurationMs()) && config.getSilenceDurationMs() > 0) {
            return config.getSilenceDurationMs();
        }
        Object custom = config.getModelParams().get("silenceMs");
        if (Fc.notNull(custom)) {
            try {
                int value = Integer.parseInt(String.valueOf(custom));
                if (value >= 200 && value <= 3000) {
                    return value;
                }
            } catch (NumberFormatException ignored) {
                // 配错用默认
            }
        }
        return DEFAULT_SILENCE_MS;
    }

    private static double resolveVadThreshold(RealtimeSessionConfig config) {
        Object custom = config.getModelParams().get("vadThreshold");
        if (Fc.notNull(custom)) {
            try {
                double value = Double.parseDouble(String.valueOf(custom));
                if (value > 0 && value < 1) {
                    return value;
                }
            } catch (NumberFormatException ignored) {
                // 配错用默认
            }
        }
        return DEFAULT_VAD_THRESHOLD;
    }

    private Double temperature() {
        Object value = config.getModelParams().get("temperature");
        if (Fc.notNull(value)) {
            try {
                return Double.parseDouble(String.valueOf(value));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /** 拼装发给对话模型的消息：系统提示词在前，历史在后 */
    private List<Map<String, Object>> buildMessages() {
        List<Map<String, Object>> messages = new ArrayList<>();
        if (Fc.isNotBlank(config.getInstructions())) {
            messages.add(Map.of("role", "system", "content", config.getInstructions()));
        }
        synchronized (history) {
            messages.addAll(history);
        }
        return messages;
    }

    private void appendHistory(String role, String content) {
        synchronized (history) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("role", role);
            item.put("content", content);
            history.add(item);
            while (history.size() > HISTORY_LIMIT) {
                history.remove(0);
            }
        }
    }

    private void interruptLocal() {
        epoch.incrementAndGet();
        speaking.set(false);
    }

    private void closeTts() {
        TtsClient client = ttsClient;
        ttsClient = null;
        if (Fc.isNull(client)) {
            return;
        }
        try {
            client.close();
        } catch (Exception e) {
            log.debug("[Cascaded] 关闭 TTS 客户端忽略异常: {}", e.getMessage());
        }
    }

    /** 帧能量（归一化 RMS）：16bit 小端单声道 */
    private static double level(byte[] pcm) {
        long sum = 0;
        int samples = pcm.length / 2;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int sample = (pcm[i] & 0xFF) | (pcm[i + 1] << 8);
            sum += (long) sample * sample;
        }
        if (samples == 0) {
            return 0;
        }
        return Math.sqrt((double) sum / samples) / 32768.0;
    }

    /** TTS 音频输出流：边合成边回调，代际不符立即丢弃 */
    private final class BotAudioSink extends OutputStream {

        private final long sinkEpoch;

        private BotAudioSink(long sinkEpoch) {
            this.sinkEpoch = sinkEpoch;
        }

        @Override
        public void write(int b) {
            write(new byte[]{(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] b, int off, int len) {
            if (closed.get() || sinkEpoch != epoch.get()) {
                return;
            }
            byte[] chunk = new byte[len];
            System.arraycopy(b, off, chunk, 0, len);
            listener.onBotAudio(chunk);
        }
    }

    // ─────────────────────────── ASR 长连接 ───────────────────────────

    /**
     * Qwen-ASR 实时长连接：整通电话一条 WebSocket，音频按真实节奏流入，
     * 服务端 VAD 断句后通过 {@code input_audio_transcription.completed} 回调一句话文本。
     */
    private static final class AsrStream {

        private final DashScopeProperty property;
        private final Consumer<String> sentenceSink;
        private final Base64.Encoder encoder = Base64.getEncoder();
        private final Object sendLock = new Object();
        /** 音频聚合缓冲：媒体线程 20ms 一帧，攒到 200ms 再发，降低 WebSocket 消息频次 */
        private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream(4096);
        private static final int FLUSH_BYTES = 3200;

        private OmniRealtimeConversation conversation;
        private volatile boolean stopped = false;

        private AsrStream(DashScopeProperty property, Consumer<String> sentenceSink) {
            this.property = property;
            this.sentenceSink = sentenceSink;
        }

        private void start() throws Exception {
            DashScopeProperty.AsrOption asrOpt = property.getAsrOption();
            String url = property.getWebsocketUrl();
            if (Fc.isNotBlank(url)) {
                OmniRealtimeParam.baseWebsocketApiUrl = url;
            }

            OmniRealtimeTranscriptionParam transcriptionParam = new OmniRealtimeTranscriptionParam();
            transcriptionParam.setLanguage(asrOpt.getLanguage());
            transcriptionParam.setInputSampleRate(asrOpt.getSampleRate());
            transcriptionParam.setInputAudioFormat(asrOpt.getFormat());
            if (Fc.isNotBlank(asrOpt.getCorpusText())) {
                transcriptionParam.setCorpusText(asrOpt.getCorpusText());
            }

            OmniRealtimeConfig sessionConfig = OmniRealtimeConfig.builder()
                    .modalities(Collections.singletonList(OmniRealtimeModality.TEXT))
                    .enableTurnDetection(Boolean.TRUE)
                    .turnDetectionThreshold(asrOpt.getTurnDetectionThreshold())
                    .turnDetectionSilenceDurationMs(asrOpt.getMaxEndSilence())
                    .transcriptionConfig(transcriptionParam)
                    .build();

            OmniRealtimeCallback callback = new OmniRealtimeCallback() {
                @Override
                public void onOpen() {
                    log.info("[Cascaded-ASR] WebSocket 已连接");
                }

                @Override
                public void onEvent(JsonObject message) {
                    String type = getString(message, "type");
                    if (type == null) {
                        return;
                    }
                    switch (type) {
                        case "conversation.item.input_audio_transcription.completed":
                            String transcript = getString(message, "transcript");
                            if (Fc.isNotBlank(transcript)) {
                                log.info("[Cascaded-ASR] 识别结果: {}", transcript);
                                sentenceSink.accept(transcript);
                            }
                            break;
                        case "conversation.item.input_audio_transcription.failed":
                        case "error":
                            log.warn("[Cascaded-ASR] 服务端异常事件: {}", message);
                            break;
                        default:
                            // session.created / speech_started / committed 等不需要处理
                            break;
                    }
                }

                @Override
                public void onClose(int code, String reason) {
                    log.info("[Cascaded-ASR] 连接关闭: code={}, reason={}", code, reason);
                }
            };

            OmniRealtimeParam param = OmniRealtimeParam.builder()
                    .model(asrOpt.getModel())
                    .apikey(property.getApiKey())
                    .url(Fc.isNotBlank(url) ? url : null)
                    .build();

            conversation = new OmniRealtimeConversation(param, callback);
            conversation.connect();
            conversation.updateSession(sessionConfig);
            log.info("[Cascaded-ASR] 连接成功, model={}, rate={}, format={}, 断句={}ms",
                    asrOpt.getModel(), asrOpt.getSampleRate(), asrOpt.getFormat(), asrOpt.getMaxEndSilence());
        }

        /** 转发一帧音频（运行在媒体线程，只做编码 + 发送，不做等待） */
        private void send(byte[] pcm) {
            OmniRealtimeConversation conv = conversation;
            if (stopped || Fc.isNull(conv)) {
                return;
            }
            try {
                synchronized (sendLock) {
                    buffer.writeBytes(pcm);
                    if (buffer.size() < FLUSH_BYTES) {
                        return;
                    }
                    conv.appendAudio(encoder.encodeToString(buffer.toByteArray()));
                    buffer.reset();
                }
            } catch (Exception e) {
                log.warn("[Cascaded-ASR] 音频帧发送失败: {}", e.getMessage());
            }
        }

        private void close() {
            stopped = true;
            OmniRealtimeConversation conv = conversation;
            conversation = null;
            if (Fc.isNull(conv)) {
                return;
            }
            try {
                conv.endSessionAsync();
                conv.close();
            } catch (Exception e) {
                log.debug("[Cascaded-ASR] 关闭连接忽略异常: {}", e.getMessage());
            }
        }

        private static String getString(JsonObject obj, String key) {
            if (obj == null || !obj.has(key)) {
                return null;
            }
            JsonElement element = obj.get(key);
            if (element == null || element.isJsonNull()) {
                return null;
            }
            return element.getAsString();
        }
    }
}
