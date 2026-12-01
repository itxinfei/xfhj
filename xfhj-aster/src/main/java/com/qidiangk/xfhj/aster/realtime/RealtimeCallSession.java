package com.qidiangk.xfhj.aster.realtime;

import cn.hutool.core.thread.ThreadUtil;
import com.qidiangk.xfhj.aster.constants.CallMessageTypeEnum;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.BotAudio;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.BotAudioDone;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.BotTranscript;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.FunctionCall;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.GreetingCheck;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.HangupRequested;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.IdleTick;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.ModelClosed;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.ModelError;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.ResponseCreated;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.ResponseDone;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.Resumed;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.SessionConfigured;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.SessionStart;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.AudioHoldRequested;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.SkillInstruct;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.SkillInstructQueued;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.SkillSpeak;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.SkillSpeakQueued;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.TransferRequested;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.UserSpeechStarted;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.UserSpeechStopped;
import com.qidiangk.xfhj.aster.realtime.SessionEvent.UserTranscript;
import com.qidiangk.xfhj.aster.realtime.budget.RealtimeQuotaManager;
import com.qidiangk.xfhj.aster.realtime.function.FunctionCallHandler;
import com.qidiangk.xfhj.aster.realtime.function.FunctionCallRequest;
import com.qidiangk.xfhj.aster.realtime.intercept.RealtimeCallControl;
import com.qidiangk.xfhj.aster.realtime.intercept.RealtimeSpeaker;
import com.qidiangk.xfhj.aster.realtime.intercept.RealtimeTurnInterceptor;
import com.qidiangk.xfhj.aster.realtime.intercept.TurnContext;
import com.qidiangk.xfhj.aster.realtime.media.RealtimeMediaPipeline;
import com.qidiangk.xfhj.aster.realtime.model.RealtimeModelAdapter;
import com.qidiangk.xfhj.aster.realtime.model.RealtimeModelSession;
import com.qidiangk.xfhj.aster.realtime.model.RealtimeSessionConfig;
import com.qidiangk.xfhj.aster.realtime.model.RealtimeSessionListener;
import com.qidiangk.xfhj.aster.realtime.skill.utils.SkillConstants;
import com.qidiangk.xfhj.aster.realtime.transfer.TransferOutcome;
import com.qidiangk.xfhj.aster.realtime.transfer.TransferRequest;
import com.qidiangk.xfhj.aster.service.IProcessService;
import jodd.util.StringPool;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.asteriskjava.manager.ManagerConnection;
import org.asteriskjava.manager.action.HangupAction;
import org.asteriskjava.manager.response.ManagerResponse;
import com.qidiangk.xfhj.aster.internal.agi.fastagi.support.AgiSupport;
import com.qidiangk.xfhj.aster.internal.media.MediaStreamSession;
import com.qidiangk.xfhj.platform.util.Fc;
import com.qidiangk.xfhj.platform.util.SpringUtil;
import com.qidiangk.xfhj.platform.util.WavUtil;

import java.io.ByteArrayOutputStream;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 端对端实时对话通话会话（单次通话的运行时状态 + 统一事件编排）
 * <br/>
 * 实现厂商中立的 {@link RealtimeSessionListener}，把模型事件翻译为电话侧动作，是"模型通信"与
 * "媒体流处理"之间的桥接层。生命周期与单通电话绑定，由 {@code ProcessServiceImpl#realtime} 创建。
 *
 * <h2>并发模型：单线程控制事件循环 + 有限状态机</h2>
 * 一通电话会被 6+ 类线程触碰（WebSocket 回调、媒体读取、AGI 主线程、巡检心跳、技能异步、AMI 回调）：
 * <ol>
 *   <li><b>控制面串行化</b>：除高频用户上行音频外，所有会改变会话状态的事件都通过 {@link #post} 投递到
 *       本会话<b>独占的单线程</b> {@link #control}，由 {@link #handle} 按 FIFO 串行处理。控制面状态
 *       （打断标志、响应生成中、轮次留档等）只由控制线程读写，均为<b>普通字段</b>，无需任何同步原语。</li>
 *   <li><b>媒体面保持实时</b>：{@link #onUserAudio} 在媒体读取线程直接执行（20ms/帧，不能排队），
 *       但只<b>读</b>阶段与模型会话快照、只调用线程安全的 {@link RealtimeMediaPipeline}，不写控制面状态。</li>
 *   <li><b>生命周期用 FSM</b>：{@link SessionPhase} 单值表达会话阶段，迁移一律 CAS。挂机与转人工竞争
 *       同一个"离开 CONVERSING"的迁移，天然互斥；{@code isOver()} 即一次阶段判等。</li>
 * </ol>
 *
 * <h2>字段的线程归属</h2>
 * 控制面状态（打断/响应生成中/轮次留档等）均为仅控制线程读写的普通字段；跨线程字段仅
 * {@link #phase}（CAS）、{@link #modelSession}/{@link #lastUserText}/{@link #ticker}（volatile）、
 * {@link #signals} 与 {@link #transferRequest}（与 AGI 线程交接），详见各字段注释。
 *
 * @author mr.g
 */
@Slf4j
public class RealtimeCallSession implements RealtimeSessionListener, RealtimeSpeaker, RealtimeCallControl {

    /** 开场仲裁等待窗口（ms）：接通后先听一拍，窗口内用户已开口则不强行播报开场语 */
    private static final long GREETING_ARBITRATION_MS = 500L;
    /** 结束语播报最长等待（ms），异常时绝对兜底挂机，防止 busy 信号卡死饿死挂机 */
    private static final long CLOSING_MAX_WAIT_MS = 15_000L;

    /**
     * 判定「机器人重复话术」的相似度线（二元组 Dice）。
     * <p>0.85 能抓住"同一句话多一两个字或换标点"，又不会把不同回复误判成重复。
     */
    private static final double REPEAT_SIMILARITY = 0.85D;
    /** 转人工播报最长等待（ms），异常时绝对兜底强制转接，防止 busy 信号卡死饿死转接（对齐 CLOSING_MAX_WAIT_MS 语义） */
    private static final long TRANSFER_ANNOUNCE_MAX_WAIT_MS = 15_000L;

    private static final String IDLE_PROMPT_INSTRUCTION =
            "系统提示：用户长时间未说话。请结合当前对话上下文，简短地主动引导用户继续对话，不超过一句话。";
    private static final String IDLE_PROMPT_FALLBACK = "请问您还在吗？";
    private static final String IDLE_CLOSING_INSTRUCTION =
            "系统提示：用户多次长时间未回应，本通电话即将结束。请礼貌告知用户并简短道别，不超过一句话。";
    private static final String IDLE_CLOSING_FALLBACK = "长时间未收到您的回应，本次通话即将结束，再见。";

    /** 全局共享的延迟调度池：仅用于开场仲裁等一次性延迟投递（任务体只是入队，绝不阻塞） */
    private static final ScheduledExecutorService DELAY_SCHEDULER = ThreadUtil.createScheduledExecutor(2);
    /** 复用的心跳事件（无字段，不可变，可安全共享） */
    private static final IdleTick IDLE_TICK = new IdleTick();

    // ─────────────────────────── 不可变依赖 ───────────────────────────

    private final RealtimeModelAdapter adapter;
    private final RealtimeSessionConfig config;
    private final AgiSupport support;
    private final RealtimeMediaPipeline pipeline;
    private final List<RealtimeTurnInterceptor> interceptors;
    private final List<FunctionCallHandler> functionHandlers;
    private final ManagerConnection managerConnection;
    /** 通话时长额度守卫（单例 Bean，进程内按智能体 + 自然日累计） */
    private final RealtimeQuotaManager quotaManager;
    /** 本通电话开始时刻（ms）：额度计时与上报的唯一基准 */
    private final long startedAtMs = System.currentTimeMillis();
    @Getter
    private final TurnContext turnContext;
    @Getter
    private final String channelName;

    /** 单线程控制事件循环：控制面状态的唯一读写线程 */
    private final ExecutorService control;

    // ─────────────────────────── 跨线程状态 ───────────────────────────

    /** 会话阶段（FSM 单一状态源，迁移一律 CAS） */
    private final AtomicReference<SessionPhase> phase = new AtomicReference<>(SessionPhase.CONVERSING);
    /** 模型会话（控制线程写；媒体线程 onUserAudio 只读快照，故 volatile） */
    private volatile RealtimeModelSession modelSession;
    /**
     * 单通时长额度已触发挂机（媒体线程置位，volatile 让同线程的下一帧立刻看到）。
     * 置位后 onUserAudio 直接丢弃上行音频：挂机流程还在控制线程排队，这段时间不再产生计费流量。
     */
    private volatile boolean quotaHangupPosted;
    /** 用户最后一句话（控制线程写，外部可能读，volatile） */
    private volatile String lastUserText = StringPool.EMPTY;
    /** 巡检心跳器（控制线程与 AGI 线程都可能启停，volatile；转人工回切时换新实例） */
    private volatile RealtimeIdleMonitor ticker;
    /**
     * 与 AGI 主线程交接的信号队列：模型关闭/出错/挂机完成投递 OVER，转人工投递 TRANSFER。
     * AGI 线程阻塞消费，据此执行必须占用通道的 {@code Queue()} 与收尾。
     */
    private final BlockingQueue<SessionSignal> signals = new LinkedBlockingQueue<>();
    /** 待执行的转人工请求（控制线程投递，AGI 主线程取出即认领，天然防重复执行） */
    private final AtomicReference<TransferRequest> transferRequest = new AtomicReference<>();

    // ─────────────────────────── 控制面状态（仅控制线程读写，普通字段） ───────────────────────────

    /** 当前模型响应是否已被终止（打断/关键字拦截/技能抢断）：终止后丢弃在途音频 */
    private boolean interrupted;
    /** 客户打断机器人的次数（同一轮只计一次，系统抢断/关键字拦截不计） */
    private int interruptCount;
    /** 机器人连续重复话术的次数（念稿循环故障的主要表征，挂断时回写通话记录） */
    private int repeatCount;
    /** 上一轮机器人真正发声的文本（已归一化），用于和下一轮比相似度 */
    private String lastBotSpeech = StringPool.EMPTY;
    /** 模型侧上报的输入 token（回调线程累加，挂断时回写通话记录） */
    private final AtomicLong promptTokens = new AtomicLong();
    /** 模型侧上报的输出 token */
    private final AtomicLong completionTokens = new AtomicLong();
    /** 关键字拦截待取消标记：转写早于 response.created 到达时置位，响应到达即取消 */
    private boolean pendingIntercept;
    /** 模型是否正在生成响应（response.created → response.done） */
    private boolean responseGenerating;
    /** 用户是否正在说话（speech_started → speech_stopped） */
    private boolean userSpeaking;
    /** 接通后用户是否已先开口（开场仲裁：先说则不强行播报开场语） */
    private boolean userSpokeFirst;
    /**
     * 下一轮 response.created 是否由系统/技能播报（speakText/speakInstruction）注入。
     * 该类响应非真实对话轮次，其 response.done 跳过 afterTurn（beforeTurn 亦跳过）。
     */
    private boolean systemSpeechArmed;
    /** 当前正在生成的响应是否为系统/技能播报轮次（created 时自 systemSpeechArmed 转入，done 后复位） */
    private boolean currentResponseSystemDriven;

    /** 当前这轮模型应答文本（responseDone 发布后立即清空，收敛大对象生命周期） */
    private String botText = StringPool.EMPTY;
    /** 当前这轮模型音频留档（WAV 封装，responseDone 发布后立即置空） */
    private byte[] botAudio;

    /** 响应序号（response.created 递增，诊断用） */
    private long responseSeq;
    /** 本轮已接收的模型音频字节数（对账用） */
    private long receivedBytes;
    /** 本轮开始时的已投喂字节快照（对账用） */
    private long playedSnapshot;
    /** 本轮开始时的累计丢弃字节快照（对账用：与 done 时刻的差值即本轮真实丢弃量） */
    private long droppedSnapshot;

    /** 连续静默次数（用户开口应答后清零） */
    private int idleCount;
    /** 本通电话已完成的转人工次数 */
    private int transferCount;
    /** 最近一次活动时间（ms），任一方活跃即刷新 */
    private long lastActivityAt = System.currentTimeMillis();
    /** 进入 CLOSING 的时间（ms），0 代表未进入 */
    private long closingStartedAt;
    /** CLOSING 阶段是否已观测到播报开始（据此判定"已播完"） */
    private boolean closingBusySeen;

    /** 转人工播报过渡态：待执行的转接请求（播完/超时兜底后由 finishAnnounceAndTransfer 取出执行；仅控制线程读写） */
    private TransferRequest pendingTransfer;
    /** 进入 TRANSFER_ANNOUNCING 的时间（ms），绝对超时兜底用 */
    private long announceStartedAt;
    /** TRANSFER_ANNOUNCING 阶段是否已观测到播报开始（据此判定"已播完"） */
    private boolean announceBusySeen;

    // ─────────────────────────── 技能播报时序控制（仅控制线程读写） ───────────────────────────

    /**
     * 音频保持截止时间（ms），0=无保持。
     * MODEL 规则异步判定期间暂停投喂模型音频：判定命中则丢弃缓冲直接播技能音频，超时则释放缓冲正常播放。
     */
    private long audioHoldUntil;
    /** 音频保持期间的 PCM 缓冲（不投喂给 pacer，仅控制线程访问无需同步） */
    private final ByteArrayOutputStream audioHoldBuffer = new ByteArrayOutputStream();
    /**
     * 待执行的队列化播报（AFTER_TURN 顺延型）：模型音频仍在播时入队，播完后由巡检心跳触发执行。
     * 用户打断（barge-in）或新轮次开始时清空。
     */
    private Runnable pendingQueuedSpeak;

    public RealtimeCallSession(RealtimeModelAdapter adapter, RealtimeSessionConfig config, AgiSupport support,
                               RealtimeMediaPipeline pipeline,
                               List<RealtimeTurnInterceptor> interceptors,
                               List<FunctionCallHandler> functionHandlers,
                               Map<String, Object> sessionVars) {
        this.adapter = adapter;
        this.config = config;
        this.support = support;
        this.pipeline = pipeline;
        this.managerConnection = SpringUtil.getBean(ManagerConnection.class);
        this.quotaManager = SpringUtil.getBean(RealtimeQuotaManager.class);
        this.channelName = support.channel().getName();
        this.interceptors = interceptors.stream()
                .sorted(Comparator.comparingInt(RealtimeTurnInterceptor::order)).toList();
        this.functionHandlers = functionHandlers;
        this.turnContext = new TurnContext(config, channelName);
        // 通话开始时间注入（技能时长类规则的唯一计时起点）
        this.turnContext.attr(SkillConstants.ATTR_CALL_START_MS, System.currentTimeMillis());
        // 会话建立期固定变量统一注入上下文属性（attr 内置 null 守卫）
        if (Fc.isNotEmpty(sessionVars)) {
            sessionVars.forEach(this.turnContext::attr);
        }
        // 每通电话独占一根守护线程作为控制事件循环
        this.control = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "realtime-ctl-" + channelName);
            t.setDaemon(true);
            return t;
        });
    }

    // ─────────────────────────── 事件投递（任意线程调用，只入队不阻塞） ───────────────────────────

    private void post(SessionEvent event) {
        try {
            control.execute(() -> dispatch(event));
        } catch (RejectedExecutionException ignore) {
            // 会话已 shutdown，控制线程不再接受任务，丢弃即可
        }
    }

    private void dispatch(SessionEvent event) {
        try {
            handle(event);
        } catch (Throwable t) {
            // 必须 catch Throwable：任一事件异常都不得终止控制循环，否则整通电话失去编排
            log.warn("[Realtime] 控制事件处理异常, event={}, channel={}==>>{}",
                    event.getClass().getSimpleName(), channelName, t.getMessage(), t);
        }
    }

    /** 控制线程串行分派：此处访问的所有控制面字段都无需同步（单线程独占） */
    private void handle(SessionEvent e) {
        if (e instanceof ResponseCreated) {
            handleResponseCreated();
        } else if (e instanceof BotAudio a) {
            handleBotAudio(a.pcm());
        } else if (e instanceof BotAudioDone) {
            handleBotAudioDone();
        } else if (e instanceof BotTranscript t) {
            botText = t.text();
            turnContext.setBotText(t.text());
            saveTranscript(t.text(), CallMessageTypeEnum.KF);
        } else if (e instanceof ResponseDone d) {
            handleResponseDone(d.truncated());
        } else if (e instanceof UserSpeechStarted) {
            handleUserSpeechStarted();
        } else if (e instanceof UserSpeechStopped) {
            userSpeaking = false;
            lastActivityAt = System.currentTimeMillis();
        } else if (e instanceof UserTranscript t) {
            handleUserTranscript(t.text());
            saveTranscript(t.text(), CallMessageTypeEnum.USER);
        } else if (e instanceof SessionConfigured c) {
            log.debug("[Realtime] 会话配置已生效, 服务端输出采样率={}, channel={}", c.outputSampleRate(), channelName);
        } else if (e instanceof FunctionCall f) {
            handleFunctionCall(f.request());
        } else if (e instanceof ModelError err) {
            handleTermination("模型出错", err.message());
        } else if (e instanceof ModelClosed c) {
            handleTermination("模型连接关闭", "code=" + c.code() + ", reason=" + c.reason());
        } else if (e instanceof IdleTick) {
            handleIdleTick();
        } else if (e instanceof SessionStart) {
            forEachInterceptor(i -> i.onSessionStart(turnContext));
            startTicker();
        } else if (e instanceof GreetingCheck) {
            handleGreetingCheck();
        } else if (e instanceof SkillSpeak s) {
            // 音频保持期间收到技能播报（MODEL 规则命中）：丢弃缓冲，取消模型响应，播放技能音频
            if (audioHoldUntil > 0) {
                releaseAudioHold(true);
            }
            pendingQueuedSpeak = null;
            suppressModelResponse();
            speakText(s.text());
        } else if (e instanceof SkillInstruct s) {
            if (audioHoldUntil > 0) {
                releaseAudioHold(true);
            }
            pendingQueuedSpeak = null;
            suppressModelResponse();
            speakInstruction(s.instruction(), s.fallbackText());
        } else if (e instanceof SkillSpeakQueued s) {
            handleSkillSpeakQueued(s.text());
        } else if (e instanceof SkillInstructQueued s) {
            handleSkillInstructQueued(s.instruction(), s.fallbackText());
        } else if (e instanceof AudioHoldRequested h) {
            handleAudioHoldRequested(h.timeoutMs());
        } else if (e instanceof HangupRequested h) {
            handleHangupRequested(h.closingMessage(), h.queued());
        } else if (e instanceof TransferRequested t) {
            handleTransferRequested(t);
        } else if (e instanceof Resumed r) {
            handleResumed(r.modelSession(), r.outcome());
        }
    }

    /**
     * 对话文本落库：控制线程内提交，实际写库走 {@code saveMessage} 的 @Async 线程，不阻塞音频收发。
     * <p>通话记录缺失（占位行未落库）时 {@code saveMessage} 自身会跳过，这里只兜异常，不重试。
     */
    private void saveTranscript(String text, CallMessageTypeEnum type) {
        if (Fc.isBlank(text)) {
            return;
        }
        try {
            SpringUtil.getBean(IProcessService.class).saveMessage(support.getUniqueId(), text, (byte[]) null, type);
        } catch (Exception ex) {
            log.warn("[Realtime] 对话文本落库失败, type={}, error={}", type, ex.getMessage());
        }
    }

    // ─────────────────────────── 对外生命周期入口 ───────────────────────────

    /** 绑定模型会话（连接建立后调用，运行在 AGI 线程，早于任何控制事件被处理） */
    public void bindModelSession(RealtimeModelSession modelSession) {
        this.modelSession = modelSession;
        this.turnContext.setSpeaker(this);
        this.turnContext.setCallControl(this);
    }

    /**
     * 会话建立完成：触发拦截器 onSessionStart、启动巡检心跳，并延迟一拍仲裁开场。
     */
    public void fireSessionStart() {
        post(new SessionStart());
        DELAY_SCHEDULER.schedule(() -> post(new GreetingCheck()), GREETING_ARBITRATION_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * 通道用户音频回调（8kHz 16位单声道 PCM）：<b>唯一在媒体读取线程执行的高频路径</b>。
     * 只读阶段与模型会话快照、只调用线程安全的管道，不写任何控制面状态，因此无需排队、不引入延迟。
     */
    public void onUserAudio(byte[] pcm) {
        if (phase.get() == SessionPhase.TERMINATED) {
            return;
        }
        // 额度到点后挂机请求已在控制线程排队：这一帧直接丢弃，不再向模型投喂（停止计费）
        if (quotaHangupPosted) {
            return;
        }
        checkCallBudget();
        // 单次快照读，避免多次读 volatile modelSession 途中被置 null 导致 NPE
        RealtimeModelSession session = modelSession;
        if (phase.get() == SessionPhase.CONVERSING && Fc.notNull(session) && !session.isClosed()) {
            session.appendAudio(pcm);
        }
        pipeline.archiveUserAudio(pcm);
    }

    /**
     * 单通时长额度硬止损（媒体线程执行，20ms 一次，代价仅一次时间差比较）
     * <br/>
     * 到达 {@code modelParams.maxCallSeconds} 后投递一次"顺延型"挂机：让模型把结束语播完再挂，
     * 用户不会听到半句话被掐断。厂商侧没有总额度封顶开关，这道闸门就是最后一道防线。
     */
    private void checkCallBudget() {
        if (quotaHangupPosted || !config.isCallLimitEnabled()) {
            return;
        }
        long limitMs = config.maxCallSeconds() * 1000L;
        if (System.currentTimeMillis() - startedAtMs < limitMs) {
            return;
        }
        quotaHangupPosted = true;
        log.warn("[Quota] 单通时长达到上限 {}s，触发礼貌挂机, channel={}", config.maxCallSeconds(), channelName);
        post(new HangupRequested(config.quotaHangupText(), true));
    }

    /**
     * 会话结束清理（运行在 AGI 线程）：置终态 → 停心跳 → 关控制线程 → 停播放 → 关模型 → onSessionEnd
     */
    public void shutdown() {
        phase.set(SessionPhase.TERMINATED);
        stopTicker();
        control.shutdownNow();
        pipeline.stopPlayback();
        closeModel();
        // 时长回写额度桶：按真实通话秒数累计，供接听前的日额度判定（同一通话只上报一次）
        quotaManager.addSeconds(config.getAgentId(), (System.currentTimeMillis() - startedAtMs) / 1000L);
        forEachInterceptor(i -> i.onSessionEnd(turnContext));
    }

    /** 会话是否已结束（供调度器收尾日志用） */
    public boolean isOver() {
        return phase.get() == SessionPhase.TERMINATED;
    }

    /** 当前会话阶段（监控页只读） */
    public SessionPhase getPhase() {
        return phase.get();
    }

    /**
     * 外部接口（REST 挂断等）触发的立即挂机：<b>可从任意线程调用</b>，非控制线程。
     */
    public void forceHangup() {
        if (phase.getAndSet(SessionPhase.TERMINATED) == SessionPhase.TERMINATED) {
            return;
        }
        log.info("[Realtime] 外部接口触发立即挂机, channel={}", channelName);
        hangupNow();
        signals.offer(SessionSignal.OVER);
    }

    /**
     * 阻塞取出一个会话生命周期信号（AGI 主线程消费）
     */
    public SessionSignal takeSignal(long timeout, TimeUnit unit) throws InterruptedException {
        return signals.poll(timeout, unit);
    }

    /** 用户最后一句话 */
    public String getLastUserText() {
        return lastUserText;
    }

    /** 取出并清空待执行的转人工请求（仅 AGI 主线程调用） */
    public TransferRequest takeTransferRequest() {
        return transferRequest.getAndSet(null);
    }

    /** 诊断统计：写入失败丢弃块数 */
    public long getDroppedFrames() {
        return pipeline.getDroppedFrames();
    }

    /** 诊断统计：写入失败丢弃字节数 */
    public long getDroppedBytes() {
        return pipeline.getDroppedBytes();
    }

    // ─────────────────────────── RealtimeSessionListener（全部只投递，不就地处理） ───────────────────────────

    @Override
    public void onUserSpeechStarted() {
        post(new UserSpeechStarted());
    }

    @Override
    public void onUserSpeechStopped() {
        post(new UserSpeechStopped());
    }

    @Override
    public void onUserTranscript(String transcript) {
        post(new UserTranscript(transcript));
    }

    @Override
    public void onResponseCreated() {
        post(new ResponseCreated());
    }

    @Override
    public void onSessionConfigured(Integer serverOutputSampleRate) {
        post(new SessionConfigured(serverOutputSampleRate));
    }

    @Override
    public void onBotAudio(byte[] pcm) {
        post(new BotAudio(pcm));
    }

    @Override
    public void onBotAudioDone() {
        post(new BotAudioDone());
    }

    @Override
    public void onBotTranscript(String transcript) {
        post(new BotTranscript(transcript));
    }

    @Override
    public void onResponseDone(boolean truncated) {
        post(new ResponseDone(truncated));
    }

    @Override
    public void onUsage(long inputTokens, long outputTokens) {
        // 回调跑在协议线程，只做原子累加，不碰控制线程状态
        long prompt = promptTokens.addAndGet(Math.max(0L, inputTokens));
        long completion = completionTokens.addAndGet(Math.max(0L, outputTokens));
        log.debug("[Realtime] 本轮 token 上报 in={}, out={}, 累计 in={}, out={}, channel={}",
                inputTokens, outputTokens, prompt, completion, channelName);
    }

    /**
     * 记一次「客户打断机器人」：
     * 同一轮里 speech_started 与服务端 truncated 可能重复上报，interrupted 已置位就只补状态不重复计数。
     */
    private void markInterrupted() {
        if (!interrupted) {
            interruptCount++;
        }
        interrupted = true;
        turnContext.setInterrupted(true);
    }

    /** 本次通话累计输入 token（模型侧上报，拿不到为 0） */
    public long promptTokens() {
        return promptTokens.get();
    }

    /** 本次通话累计输出 token */
    public long completionTokens() {
        return completionTokens.get();
    }

    /** 本次通话客户打断次数 */
    public int interruptCount() {
        return interruptCount;
    }

    /** 本次通话机器人重复话术次数（连续两轮几乎同话才算，不累计零散重复） */
    public int repeatCount() {
        return repeatCount;
    }

    /**
     * 检测机器人是否在重复上一轮的话。
     * <p>念稿循环（模型没接客户话、每轮重念开场白）在通话里很常见，靠人听录音才发现太晚，
     * 所以在每轮真实发声结束时比一次：归一化去掉标点空白后完全相同，或二元组相似度过线，就记一次重复。
     * <p>系统播报轮次（开场语、静默提示、结束语）不参与比对，避免把固定播报误判成重复话术。
     */
    private void detectRepeat(String speech) {
        String normalized = normalizeSpeech(speech);
        if (normalized.isEmpty()) {
            return;
        }
        if (!lastBotSpeech.isEmpty() && similarity(lastBotSpeech, normalized) >= REPEAT_SIMILARITY) {
            repeatCount++;
            log.warn("[Realtime] 机器人重复话术, 连续第 {} 次, channel={}, text={}",
                    repeatCount, channelName, abbreviate(speech, 60));
        }
        lastBotSpeech = normalized;
    }

    /** 去掉标点与空白，只留可用于比对的字母数字汉字（英文统一转小写） */
    private static String normalizeSpeech(String speech) {
        if (speech == null) {
            return StringPool.EMPTY;
        }
        StringBuilder sb = new StringBuilder(speech.length());
        for (char ch : speech.toCharArray()) {
            if (Character.isLetterOrDigit(ch)) {
                sb.append(Character.toLowerCase(ch));
            }
        }
        return sb.toString();
    }

    /**
     * 二元组 Dice 相似度：2|A∩B| / (|A|+|B|)。
     * <p>用于识别"同一句话换个标点/多两个字"，比编辑距离便宜，对中文短句足够稳。
     */
    private static double similarity(String a, String b) {
        if (a.equals(b)) {
            return 1.0D;
        }
        if (a.length() < 2 || b.length() < 2) {
            return 0.0D;
        }
        Map<String, Integer> grams = new HashMap<>(a.length());
        for (int i = 0; i + 1 < a.length(); i++) {
            grams.merge(a.substring(i, i + 2), 1, Integer::sum);
        }
        int common = 0;
        int totalB = 0;
        for (int i = 0; i + 1 < b.length(); i++) {
            totalB++;
            String gram = b.substring(i, i + 2);
            Integer left = grams.get(gram);
            if (left != null && left > 0) {
                common++;
                grams.put(gram, left - 1);
            }
        }
        int totalA = a.length() - 1;
        return 2.0D * common / (totalA + totalB);
    }

    /** 日志里只打前 N 个字，避免长文本刷屏 */
    private static String abbreviate(String text, int max) {
        if (text == null) {
            return StringPool.EMPTY;
        }
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    @Override
    public void onFunctionCall(FunctionCallRequest request) {
        post(new FunctionCall(request));
    }

    @Override
    public void onError(String message) {
        post(new ModelError(message));
    }

    @Override
    public void onClosed(int code, String reason) {
        post(new ModelClosed(code, reason));
    }

    // ─────────────────────────── RealtimeSpeaker / RealtimeCallControl（只投递） ───────────────────────────

    @Override
    public void speak(String text) {
        post(new SkillSpeak(text));
    }

    @Override
    public void instruct(String instruction, String fallbackText) {
        post(new SkillInstruct(instruction, fallbackText));
    }

    @Override
    public void requestAudioHold(long timeoutMs) {
        post(new AudioHoldRequested(timeoutMs));
    }

    @Override
    public void speakQueued(String text) {
        post(new SkillSpeakQueued(text));
    }

    @Override
    public void instructQueued(String instruction, String fallbackText) {
        post(new SkillInstructQueued(instruction, fallbackText));
    }

    @Override
    public void hangup(String closingMessage) {
        post(new HangupRequested(closingMessage, false));
    }

    @Override
    public void hangupQueued(String closingMessage) {
        post(new HangupRequested(closingMessage, true));
    }

    @Override
    public void transfer(String queueName, int ringTime, String announceContent, boolean announceByInstruction) {
        post(new TransferRequested(new TransferRequest(queueName, ringTime), announceContent, announceByInstruction, false));
    }

    @Override
    public void transferQueued(String queueName, int ringTime, String announceContent, boolean announceByInstruction) {
        post(new TransferRequested(new TransferRequest(queueName, ringTime), announceContent, announceByInstruction, true));
    }

    /**
     * 直呼指定坐席转人工（不经队列）：让出通道交由 {@code Dial({dialString})} 直接桥接主叫与坐席。
     * 复用“控制线程投递 → AGI 主线程 EXEC”链路（AGI 命令通道互斥，禁止跨线程直接 EXEC），仅投递即返回，
     * 实际拨号在 AGI 主线程执行；会话非 {@link SessionPhase#CONVERSING} 阶段调用将被忽略。
     *
     * @param dialString  完整拨号串（含 {@code PJSIP/} 前缀，由调用方渲染：分机={@code PJSIP/{ext}}，手机={@code PJSIP/{号码}@{线路}}）
     * @param resumeAfter 转接结束后是否回切 AI 客服继续服务
     */
    public void transferToDial(String dialString, boolean resumeAfter) {
        post(new TransferRequested(TransferRequest.toDial(dialString, 0, resumeAfter), null, false, false));
    }

    // ─────────────────────────── 控制线程：轮次事件处理 ───────────────────────────

    private void handleUserSpeechStarted() {
        userSpokeFirst = true;
        userSpeaking = true;
        lastActivityAt = System.currentTimeMillis();
        // 用户已开启新一句话，过期的关键字拦截标记作废
        pendingIntercept = false;
        // 用户打断：清除音频保持与队列化播报（旧轮次的待播内容作废）
        if (audioHoldUntil > 0) {
            releaseAudioHold(true);
        }
        pendingQueuedSpeak = null;
        // Barge-in 判定：responseGenerating（已创建未落地）或 isBotAudioPlaying（真实音频在播）。
        // 须用 isBotAudioPlaying 而非 isPlaying——后者因持续补静音帧恒为 true，会把轮次间正常开口误判为打断。
        if (responseGenerating || pipeline.isBotAudioPlaying()) {
            log.info("[Realtime] 检测到用户打断, 停止模型播放, channel={}", channelName);
            markInterrupted();
            pipeline.interrupt();
            cancelModelResponse();
        }
    }

    private void handleUserTranscript(String transcript) {
        lastUserText = transcript;
        turnContext.setUserText(transcript);
        idleCount = 0;
        lastActivityAt = System.currentTimeMillis();
        // 取出与本句转写对应的用户音频留档（内存 PCM）
        byte[] userPcm = pipeline.drainUserAudio();
        support.realtimeData(false, userPcm.length == 0 ? null : userPcm, transcript);
        // 关键字拦截：拦截器认领本句话后取消模型本轮自动应答
        for (RealtimeTurnInterceptor interceptor : interceptors) {
            try {
                if (interceptor.interceptUserText(turnContext)) {
                    claimUserTextIntercept(interceptor);
                    return;
                }
            } catch (Exception e) {
                log.warn("[Realtime] 轮次拦截器[{}]用户转写前置校验异常==>>{}",
                        interceptor.getClass().getSimpleName(), e.getMessage());
            }
        }
    }

    private void claimUserTextIntercept(RealtimeTurnInterceptor interceptor) {
        log.info("[Realtime] 拦截器[{}]认领关键字拦截, 取消模型本轮自动应答, channel={}",
                interceptor.getClass().getSimpleName(), channelName);
        interrupted = true;
        turnContext.setInterrupted(true);
        pipeline.interrupt();
        if (responseGenerating) {
            cancelModelResponse();
            return;
        }
        // 响应尚未生成（转写早于 response.created）：置位，响应到达即取消
        pendingIntercept = true;
    }

    private void handleResponseCreated() {
        responseSeq++;
        receivedBytes = 0;
        playedSnapshot = pipeline.getPlayedBytes();
        droppedSnapshot = pipeline.getDroppedBytes();
        responseGenerating = true;
        lastActivityAt = System.currentTimeMillis();
        turnContext.beginTurn();
        if (pendingIntercept) {
            // 关键字拦截待取消：本轮已被拦截器接管，取消自动应答且不触发 beforeTurn。
            // 本轮不消费 systemSpeechArmed：它即将被取消、不会发声，而标记指向的技能播报可能因服务端响应在途
            // 被协议层暂缓（其 response.create 要等本轮 response.done 后才冲刷下发），须留给真正播报的那轮，
            // 否则播报轮会被误判为对话轮次而触发 beforeTurn/afterTurn
            pendingIntercept = false;
            turnContext.setInterrupted(true);
            interrupted = true;
            currentResponseSystemDriven = false;
            cancelModelResponse();
            log.info("[Realtime] 关键字拦截: 已取消模型本轮自动应答, channel={}", channelName);
            return;
        }
        // 消费系统播报标记：判定本轮是否为 speakText/speakInstruction 注入的系统播报（非真实对话轮次）
        currentResponseSystemDriven = systemSpeechArmed;
        systemSpeechArmed = false;
        // 新一轮响应开始，复位打断状态
        interrupted = false;
        // 系统播报轮次无用户输入，跳过 beforeTurn（前置技能注入对固定/指令播报无意义且可能干扰）
        if (!currentResponseSystemDriven) {
            forEachInterceptor(i -> i.beforeTurn(turnContext));
        }
        log.debug("[Realtime] 模型新一轮响应开始, 打断状态已复位, seq={}, 系统播报={}", responseSeq, currentResponseSystemDriven);
    }

    private void handleBotAudio(byte[] pcm) {
        // 留档始终累积（含被打断前已生成的部分）
        pipeline.archiveBotAudio(pcm);
        receivedBytes += pcm.length;
        if (interrupted) {
            return;
        }
        // 音频保持期间：缓冲不投喂，等待 MODEL 规则异步判定结果（命中则丢弃，超时则释放）
        if (audioHoldUntil > System.currentTimeMillis()) {
            audioHoldBuffer.write(pcm, 0, pcm.length);
            return;
        }
        // 入匀速投喂队列，按 20ms 节拍写入播放器
        pipeline.feedBotAudio(pcm);
    }

    private void handleBotAudioDone() {
        byte[] data = pipeline.drainBotAudio();
        if (data.length == 0) {
            return;
        }
        turnContext.setBotAudio(data);
        botAudio = WavUtil.wrapPcm(data, adapter.getOutputSampleRate(config));
    }

    private void handleResponseDone(boolean truncated) {
        responseGenerating = false;
        lastActivityAt = System.currentTimeMillis();
        // 截断时 response.done 可能先于 speech_started 到达（interrupted 仍 false）；truncated 是服务端权威终态，
        // 据此补置打断状态，让 afterTurn 读到正确的 isInterrupted。已置位则跳过，下一轮 created 会复位。
        if (truncated && !interrupted) {
            markInterrupted();
            log.info("[Realtime] 本轮响应经服务端截断(用户打断/触顶/出错), 已播音频短于完整文本, 据实补置打断状态, seq={}, 接收={}字节, channel={}",
                    responseSeq, receivedBytes, channelName);
        }
        // 推送本轮机器人话语到实时会话（音频与文本对应）。例外：被打断且 receivedBytes==0，说明模型只生成了
        // 转写文本却从未发声，用户并未听到，跳过留档并清空 botText 保持“这句话不存在”语义，避免 afterTurn 误读。
        if (interrupted && receivedBytes == 0) {
            turnContext.setBotText(StringPool.EMPTY);
            log.debug("[Realtime] 本轮被打断且无音频下发, 机器人实际未发声, 跳过留档, seq={}, channel={}", responseSeq, channelName);
        } else {
            support.realtimeData(true, botAudio, botText);
            // 只有真实对话轮次才比对重复：系统播报是固定话术，天然重复，不能算故障
            if (!currentResponseSystemDriven) {
                detectRepeat(botText);
            }
        }
        // 系统播报轮次（技能 SAY/挂机结束语/转接引导语/开场语/静默提示等）不触发 afterTurn，仅真实对话轮次收尾才评估后置技能
        if (currentResponseSystemDriven) {
            currentResponseSystemDriven = false;
            log.debug("[Realtime] 系统播报轮次收尾, 跳过 afterTurn, seq={}, channel={}", responseSeq, channelName);
        } else {
            forEachInterceptor(i -> i.afterTurn(turnContext));
        }
        // 字节对账：played<received 属正常（done 后仍有队列余量按节拍播放），丢字只看 dropped（缓冲溢出）
        long played = pipeline.getPlayedBytes() - playedSnapshot;
        long dropped = pipeline.getDroppedBytes() - droppedSnapshot;
        int bytesPerMs = adapter.getOutputSampleRate(config) * 2 / 1000;
        log.debug("[Realtime] 本轮音频对账, 接收={}字节(≈{}ms), done时已投喂={}字节(≈{}ms), 丢弃={}字节(≈{}ms), seq={}",
                receivedBytes, receivedBytes / bytesPerMs, played, played / bytesPerMs, dropped, dropped / bytesPerMs, responseSeq);
        // 立即释放本轮大对象引用（PCM 生命周期收敛点，避免滞留到下一轮或整段排队期）
        botAudio = null;
        botText = StringPool.EMPTY;
        turnContext.setBotAudio(null);
    }

    private void handleFunctionCall(FunctionCallRequest request) {
        RealtimeModelSession session = modelSession;
        if (Fc.isNull(session)) {
            return;
        }
        FunctionCallHandler handler = Fc.isEmpty(functionHandlers) ? null
                : functionHandlers.stream().filter(h -> h.supports(request)).findFirst().orElse(null);
        if (Fc.isNull(handler)) {
            log.warn("[Realtime] 模型请求调用工具[{}]但无可用 FunctionCallHandler, 回传失败结果, callId={}",
                    request.getName(), request.getCallId());
            session.submitFunctionResult(request.getCallId(), "{\"error\":\"no handler for tool: " + request.getName() + "\"}");
            return;
        }
        log.info("[Realtime] 模型请求调用工具[{}], callId={}, arguments={}",
                request.getName(), request.getCallId(), request.getArguments());
        // 业务侧异步执行工具，结果回传模型（回切后可能已是新会话，故回调内重新取快照）
        handler.handle(request, turnContext, result -> {
            if (Fc.isNull(result)) {
                return;
            }
            RealtimeModelSession current = modelSession;
            if (Fc.notNull(current) && !current.isClosed()) {
                // triggerResponse 由工具执行结果决定：系统已直接播报时仅回传结果收尾，不再触发模型应答
                current.submitFunctionResult(result.getCallId(), result.getOutput(), result.isTriggerResponse());
            }
        });
    }

    // ─────────────────────────── 控制线程：终止 / 挂机 / 转人工 ───────────────────────────

    /**
     * 模型侧终止（关闭/出错）：转人工拆除期间的回调属预期内自我拆除，忽略；
     * 播报过渡态期间退化为首要动作——引导语期直接转接、结束语期直接挂机；其余进入终态并唤醒 AGI 主循环
     */
    private void handleTermination(String scene, String detail) {
        SessionPhase p = phase.get();
        if (p == SessionPhase.TRANSFERRING || p == SessionPhase.RESUMING) {
            log.debug("[Realtime] 转人工拆除模型连接期间的{}回调已忽略==>>{}", scene, detail);
            return;
        }
        // 引导语播报期模型终止：播报已无法继续，退化为直接转接
        if (p == SessionPhase.TRANSFER_ANNOUNCING) {
            log.warn("[Realtime] 转人工播报期间{}, 退化为直接转接, channel={}==>>{}", scene, channelName, detail);
            finishAnnounceAndTransfer();
            return;
        }
        // 结束语播报期模型终止：结束语已无法播完，挂机意图不变，退化为直接挂机
        if (p == SessionPhase.CLOSING) {
            log.warn("[Realtime] 挂机结束语播报期间{}, 退化为直接挂机, channel={}==>>{}", scene, channelName, detail);
            finishHangup("结束语播报期间模型终止, 退化挂机");
            return;
        }
        if (p == SessionPhase.TERMINATED) {
            return;
        }
        log.info("[Realtime] {}, 会话终止, channel={}==>>{}", scene, channelName, detail);
        phase.set(SessionPhase.TERMINATED);
        signals.offer(SessionSignal.OVER);
    }

    private void handleHangupRequested(String closingMessage, boolean queued) {
        // 仅在 CONVERSING 受理：转人工/回切/收尾/终态期间忽略，靠 CAS 与转人工天然互斥
        if (phase.get() != SessionPhase.CONVERSING) {
            return;
        }
        // 音频保持期间收到挂机请求（INTERCEPT_USER_TEXT + MODEL 规则命中）：丢弃缓冲，模型音频不再播放
        if (audioHoldUntil > 0) {
            releaseAudioHold(true);
        }
        pendingQueuedSpeak = null;

        // AFTER_TURN 顺延型挂机：模型音频仍在播时入队，等待播完后再执行挂机序列
        if (queued && (responseGenerating || pipeline.isBotAudioPlaying())) {
            log.debug("[Realtime] 队列化挂机入队(模型音频仍在播), channel={}", channelName);
            pendingQueuedSpeak = () -> executeHangupSequence(closingMessage);
            return;
        }
        executeHangupSequence(closingMessage);
    }

    /** 执行挂机序列：CAS 进入 CLOSING → 抢断在途音频 → 播报结束语 → 心跳观测播完后收尾 */
    private void executeHangupSequence(String closingMessage) {
        if (phase.get() != SessionPhase.CONVERSING) {
            return;
        }
        if (Fc.isBlank(closingMessage)) {
            if (!phase.compareAndSet(SessionPhase.CONVERSING, SessionPhase.CLOSING)) {
                return;
            }
            closingStartedAt = System.currentTimeMillis();
            log.info("[Realtime] 技能触发挂机(无结束语), channel={}", channelName);
            finishHangup("技能触发挂机");
            return;
        }
        if (!phase.compareAndSet(SessionPhase.CONVERSING, SessionPhase.CLOSING)) {
            return;
        }
        closingStartedAt = System.currentTimeMillis();
        closingBusySeen = false;
        log.info("[Realtime] 技能触发挂机, 结束语={}, channel={}", closingMessage, channelName);
        // 抢断在途模型响应：结束语独占声道
        suppressModelResponse();
        speakText(closingMessage);
        // 停留在 CLOSING，由巡检心跳观测播完后收尾（无需阻塞等待）
    }

    private void handleTransferRequested(TransferRequested t) {
        TransferRequest request = t.request();
        // 目标非法（既无队列名也无直呼分机）直接忽略
        if (Fc.isNull(request) || (Fc.isBlank(request.queueName()) && Fc.isBlank(request.dialString()))) {
            return;
        }
        // 音频保持期间收到转接请求（INTERCEPT_USER_TEXT + MODEL 规则命中）：丢弃缓冲，模型音频不再播放
        if (audioHoldUntil > 0) {
            releaseAudioHold(true);
        }
        pendingQueuedSpeak = null;
    
        // AFTER_TURN 顺延型转接：模型音频仍在播时入队，等待播完后再执行转接序列
        if (t.queued() && (responseGenerating || pipeline.isBotAudioPlaying())) {
            log.debug("[Realtime] 队列化转接入队(模型音频仍在播), channel={}", channelName);
            pendingQueuedSpeak = () -> executeTransferSequence(request, t.announceContent(), t.announceByInstruction());
            return;
        }
        executeTransferSequence(request, t.announceContent(), t.announceByInstruction());
    }
    
    /** 执行转接序列：有播报则进入 TRANSFER_ANNOUNCING 过渡态，无播报则直接进入 TRANSFERRING */
    private void executeTransferSequence(TransferRequest request, String announceContent, boolean announceByInstruction) {
        if (phase.get() != SessionPhase.CONVERSING) {
            return;
        }
        // 配置了转人工前播报：进入播报过渡态，播完（或兜底超时）后再让出通道执行转接
        if (Fc.isNotBlank(announceContent)) {
            // 与挂机竞争同一个“离开 CONVERSING”的迁移：谁先 CAS 成功谁生效，另一个自动落空
            if (!phase.compareAndSet(SessionPhase.CONVERSING, SessionPhase.TRANSFER_ANNOUNCING)) {
                return;
            }
            pendingTransfer = request;
            announceStartedAt = System.currentTimeMillis();
            announceBusySeen = false;
            log.info("[Realtime] 触发转人工(先播报引导语), 目标={}, 超时={}秒, 播报模式={}, channel={}",
                    request.target(), request.ringTime(), announceByInstruction ? "指令驱动" : "固定话术", channelName);
            // 抢断在途模型响应：转接引导语独占声道
            suppressModelResponse();
            if (announceByInstruction) {
                speakInstruction(announceContent, announceContent);
            } else {
                speakText(announceContent);
            }
            // 停留在 TRANSFER_ANNOUNCING，由巡检心跳观测播完后执行转接
            return;
        }
        // 无播报：直接让出通道执行转接
        if (!phase.compareAndSet(SessionPhase.CONVERSING, SessionPhase.TRANSFERRING)) {
            return;
        }
        log.info("[Realtime] 触发转人工, 目标={}, 超时={}秒, channel={}", request.target(), request.ringTime(), channelName);
        doTransfer(request);
    }

    /**
     * 让出通道执行真正转接：停心跳、抢断在途音频、关闭模型会话，投递 TRANSFER 信号交 AGI 主线程执行阻塞的 Queue()/Dial()。
     * <br/>
     * 调用前须已完成 →{@link SessionPhase#TRANSFERRING} 的 CAS 迁移（无播报路径由 {@link #handleTransferRequested} 迁移，
     * 播报路径由 {@link #finishAnnounceAndTransfer} 迁移），据此与挂机/回切天然互斥。底层动作均幂等，退化路径重复调用安全。
     */
    private void doTransfer(TransferRequest request) {
        // 转接期间由坐席/队列音乐接管，停心跳、抢断在途音频、关闭模型会话让出通道
        stopTicker();
        pipeline.interrupt();
        pipeline.stopPlayback();
        closeModel();
        // 释放半轮留档大对象（转接可能持续数十秒，不应白白占着内存）
        botAudio = null;
        botText = StringPool.EMPTY;
        turnContext.setBotAudio(null);
        // 交由 AGI 主线程执行阻塞的 Queue()/Dial()
        transferRequest.set(request);
        signals.offer(SessionSignal.TRANSFER);
    }

    /**
     * 播报过渡态收尾执行转接：心跳观测播完、绝对超时兜底、模型终止退化三条路径均汇聚于此，
     * 靠 →{@link SessionPhase#TRANSFERRING} 的 CAS 保证仅首个成功者执行一次转接（其余自动落空）。
     */
    private void finishAnnounceAndTransfer() {
        TransferRequest req = pendingTransfer;
        if (Fc.isNull(req)) {
            return;
        }
        if (!phase.compareAndSet(SessionPhase.TRANSFER_ANNOUNCING, SessionPhase.TRANSFERRING)) {
            return;
        }
        pendingTransfer = null;
        log.info("[Realtime] 转人工播报完毕, 让出通道执行转接, 目标={}, channel={}", req.target(), channelName);
        doTransfer(req);
    }

    /**
     * 转人工结束后把通道接回 AI 客服（仅 AGI 主线程调用）
     * <br/>
     * 通道相关重建（媒体流 + 模型连接）必须在持有通道的 AGI 线程执行；重建成功后把"复位轮次状态 +
     * 绑定新会话 + 进入 CONVERSING"交回控制线程（{@link Resumed} 事件），保证 modelSession 单写与状态一致。
     *
     * @return true=已回切（或回切事件已投递），主循环继续等待；false=通道已挂断或回切失败，主循环收尾
     */
    public boolean resumeAfterTransfer(TransferOutcome outcome) {
        if (support.isHangup()) {
            return false;
        }
        // 从 TRANSFERRING 抢占进入 RESUMING：期间模型终止回调、挂机/转人工请求均被阶段守卫忽略
        if (!phase.compareAndSet(SessionPhase.TRANSFERRING, SessionPhase.RESUMING)) {
            return false;
        }
        MediaStreamSession newStreamSession;
        try {
            newStreamSession = support.streamSession();
        } catch (Exception e) {
            log.warn("[Realtime] 回切重建媒体流异常, 退化为挂机, channel={}==>>{}", channelName, e.getMessage());
            failResume(null);
            return false;
        }
        if (Fc.isNull(newStreamSession)) {
            log.warn("[Realtime] 回切重建媒体流失败, 退化为挂机, channel={}", channelName);
            failResume(null);
            return false;
        }
        // 媒体流先就绪：模型连接一旦建立即可能回调音频事件，播放链路必须已可用
        pipeline.rebind(newStreamSession);
        RealtimeModelSession newModelSession = null;
        try {
            newModelSession = adapter.createSession(config, this);
            newModelSession.connect();
        } catch (Exception e) {
            log.warn("[Realtime] 回切重建模型连接失败, 退化为挂机, channel={}==>>{}", channelName, e.getMessage());
            failResume(newModelSession);
            return false;
        }
        // 交回控制线程完成状态复位与 CONVERSING 迁移（FIFO 保证早于新会话的任何模型事件被处理）
        post(new Resumed(newModelSession, outcome));
        return true;
    }

    /** 回切失败退化：关闭半成品会话 → 挂机 → 终态 → 唤醒主循环（运行在 AGI 线程） */
    private void failResume(RealtimeModelSession halfBuilt) {
        if (Fc.notNull(halfBuilt)) {
            try {
                halfBuilt.close();
            } catch (Exception ignore) {
                // 关闭失败无需处理，通道即将挂断
            }
        }
        hangupNow();
        phase.set(SessionPhase.TERMINATED);
        signals.offer(SessionSignal.OVER);
    }

    /** 控制线程：回切收尾——复位轮次状态、绑定新会话、进入 CONVERSING、重启心跳、播报承接 */
    private void handleResumed(RealtimeModelSession newModelSession, TransferOutcome outcome) {
        // 复位轮次状态（整体重建，避免逐字段人工清零遗漏）
        interrupted = false;
        pendingIntercept = false;
        responseGenerating = false;
        userSpeaking = false;
        botAudio = null;
        botText = StringPool.EMPTY;
        turnContext.setInterrupted(false);
        turnContext.setBotAudio(null);
        turnContext.setBotText(null);
        idleCount = 0;
        closingStartedAt = 0;
        closingBusySeen = false;
        // 复位转人工播报过渡态字段（回切后重新进入 CONVERSING，清理上一次播报残留）
        pendingTransfer = null;
        announceStartedAt = 0;
        announceBusySeen = false;
        // 复位技能播报时序控制字段（回切后新轮次从干净状态开始）
        audioHoldUntil = 0;
        audioHoldBuffer.reset();
        pendingQueuedSpeak = null;
        systemSpeechArmed = false;
        currentResponseSystemDriven = false;
        lastActivityAt = System.currentTimeMillis();
        // 清掉触发本次回切的 TRANSFER 等残留信号，主循环以干净队列重新等待
        signals.clear();
        // 绑定新模型会话（控制线程单写）
        this.modelSession = newModelSession;
        int count = ++transferCount;
        turnContext.attr(SkillConstants.ATTR_TRANSFER_COUNT, count);
        phase.set(SessionPhase.CONVERSING);
        // 心跳换新实例重启：旧实例已随转人工停止
        startTicker();
        log.info("[Realtime] 已回切 AI 客服, 坐席接听={}, 第{}次转人工, channel={}",
                outcome.answered(), count, channelName);
        speakResumePrompt(outcome);
    }

    // ─────────────────────────── 控制线程：静默巡检 / 结束语收尾 ───────────────────────────

    private void handleIdleTick() {
        SessionPhase p = phase.get();
        if (p == SessionPhase.CLOSING) {
            closingTick();
            return;
        }
        if (p == SessionPhase.TRANSFER_ANNOUNCING) {
            transferAnnounceTick();
            return;
        }
        if (p != SessionPhase.CONVERSING) {
            return;
        }
        // 音频保持超时释放（MODEL 规则异步判定窗口到期，未命中则恢复缓冲投喂）
        checkAudioHoldExpiry();
        // 队列化播报：模型音频播完后接续执行（AFTER_TURN 顺延型场景）
        flushPendingQueuedSpeak();

        if (!config.isIdleEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean busy = userSpeaking || responseGenerating || pipeline.isBotAudioPlaying();
        if (busy) {
            lastActivityAt = now;
            return;
        }
        if (now - lastActivityAt < config.getIdleTimeoutMs()) {
            return;
        }
        // 静默超时：复位计时防连续触发，按连续次数决定引导或挂机
        lastActivityAt = now;
        idleCount++;
        if (config.isIdleHangupEnabled() && idleCount >= config.getIdleHangupCount()) {
            log.info("[Realtime] 连续静默{}次达到挂机阈值, 播报结束语, channel={}", idleCount, channelName);
            enterClosing();
        } else {
            log.info("[Realtime] 用户静默超时(第{}次), 播报引导语, channel={}", idleCount, channelName);
            speakInstruction(IDLE_PROMPT_INSTRUCTION, IDLE_PROMPT_FALLBACK);
        }
    }

    /** 进入结束语阶段（静默挂机路径）：CAS 迁移，与技能挂机/转人工互斥 */
    private void enterClosing() {
        if (!phase.compareAndSet(SessionPhase.CONVERSING, SessionPhase.CLOSING)) {
            return;
        }
        closingStartedAt = System.currentTimeMillis();
        closingBusySeen = false;
        suppressModelResponse();
        if (config.hasIdleHangupText()) {
            speakText(config.getIdleHangupText());
        } else {
            speakInstruction(IDLE_CLOSING_INSTRUCTION, IDLE_CLOSING_FALLBACK);
        }
    }

    /**
     * 结束语阶段收尾判定：绝对超时兜底优先于活跃判定，busy 信号异常恒真时也不饿死挂机。
     */
    private void closingTick() {
        long now = System.currentTimeMillis();
        if (now - closingStartedAt >= CLOSING_MAX_WAIT_MS) {
            finishHangup("结束语阶段等待超时(" + CLOSING_MAX_WAIT_MS + "ms), 强制挂机");
            return;
        }
        boolean busy = responseGenerating || pipeline.isBotAudioPlaying();
        if (busy) {
            closingBusySeen = true;
            return;
        }
        if (closingBusySeen) {
            finishHangup("结束语播报完毕");
        }
    }

    /**
     * 转人工播报阶段收尾判定：绝对超时兜底优先于活跃判定，busy 信号异常恒真时也不饿死转接
     * （与 {@link #closingTick()} 对称，同属巡检心跳驱动的关键动作收尾）。
     */
    private void transferAnnounceTick() {
        long now = System.currentTimeMillis();
        if (now - announceStartedAt >= TRANSFER_ANNOUNCE_MAX_WAIT_MS) {
            log.warn("[Realtime] 转人工播报等待超时({}ms), 强制执行转接, channel={}", TRANSFER_ANNOUNCE_MAX_WAIT_MS, channelName);
            finishAnnounceAndTransfer();
            return;
        }
        boolean busy = responseGenerating || pipeline.isBotAudioPlaying();
        if (busy) {
            announceBusySeen = true;
            return;
        }
        if (announceBusySeen) {
            finishAnnounceAndTransfer();
        }
    }

    /** 收尾挂机：挂机动作 → 终态 → 唤醒 AGI 主循环 */
    private void finishHangup(String reason) {
        if (phase.get() == SessionPhase.TERMINATED) {
            return;
        }
        log.info("[Realtime] {}, 挂断通话, channel={}", reason, channelName);
        hangupNow();
        phase.set(SessionPhase.TERMINATED);
        signals.offer(SessionSignal.OVER);
    }

    // ─────────────────────────── 播报 / 打断 / 挂机底层动作（控制线程或 AGI 线程，均用快照） ───────────────────────────

    private void handleGreetingCheck() {
        if (phase.get() != SessionPhase.CONVERSING) {
            return;
        }
        if (userSpokeFirst) {
            log.info("[Realtime] 用户已先开口, 跳过开场播报, channel={}", channelName);
            return;
        }
        if (config.hasGreeting()) {
            speakText(config.getGreeting());
            return;
        }
        RealtimeModelSession session = modelSession;
        if (Fc.isNull(session) || session.isClosed()) {
            log.warn("[Realtime] 模型会话不可用, 跳过模型主动开场, channel={}", channelName);
            return;
        }
        session.startConversation();
    }

    private void speakResumePrompt(TransferOutcome outcome) {
        if (outcome.answered()) {
            speakInstruction(SkillConstants.RESUME_INSTRUCTION_ANSWERED, SkillConstants.RESUME_TEXT_ANSWERED);
            return;
        }
        speakInstruction(SkillConstants.RESUME_INSTRUCTION_UNANSWERED, SkillConstants.RESUME_TEXT_UNANSWERED);
    }

    /** 推送文本给模型朗读（原文播报，走正常响应链路，可被打断） */
    private void speakText(String text) {
        RealtimeModelSession session = modelSession;
        if (Fc.isNull(session) || session.isClosed()) {
            log.warn("[Realtime] 模型会话不可用, 跳过文本朗读, channel={}", channelName);
            return;
        }
        // 标记下一轮响应为系统播报：其 response.done 跳过 afterTurn
        systemSpeechArmed = true;
        session.speakText(text);
    }

    /** 注入系统指令驱动模型生成一轮播报，不支持指令的模型退化为朗读兜底文案 */
    private void speakInstruction(String instruction, String fallbackText) {
        RealtimeModelSession session = modelSession;
        if (Fc.isNull(session) || session.isClosed()) {
            log.warn("[Realtime] 模型会话不可用, 跳过指令播报, channel={}", channelName);
            return;
        }
        // 标记下一轮响应为系统播报（同 speakText）
        systemSpeechArmed = true;
        try {
            session.speakInstruction(instruction);
        } catch (UnsupportedOperationException e) {
            session.speakText(fallbackText);
        }
    }

    /** 取消模型当前生成（打断兜底，快照读防 NPE） */
    private void cancelModelResponse() {
        RealtimeModelSession session = modelSession;
        if (Fc.notNull(session)) {
            session.cancelResponse();
        }
    }

    /**
     * 技能播报抢断：打断仍在生成/播放的模型自动应答，防止双音频流叠加；无在途响应时为空操作。
     */
    private void suppressModelResponse() {
        // 在途判定：responseGenerating（生成中未落地）或 isBotAudioPlaying（真实音频，非补静音帧的 isPlaying）
        boolean inFlight = responseGenerating || pipeline.isBotAudioPlaying();
        // pendingIntercept=true 表示刚拦截一句话，VAD 自动应答很可能在途（response.created 未抵达，inFlight 为假），
        // 也需抢断；在途取消的协议竞态由 cancelResponse() 内部按自身状态处理。
        if (!inFlight && !pendingIntercept) {
            return;
        }
        log.info("[Realtime] 技能播报抢断模型在途响应, channel={}", channelName);
        interrupted = true;
        turnContext.setInterrupted(true);
        pipeline.interrupt();
        if (responseGenerating) {
            cancelModelResponse();
            return;
        }
    }

    // ─────────────────────────── 技能播报时序控制（音频保持 + 队列化播报） ───────────────────────────

    /**
     * 处理音频保持请求：设置保持截止时间，窗口内模型音频缓冲不投喂。
     * 多次请求取最长窗口（后到的 timeoutMs 更大时延长保持）。
     */
    private void handleAudioHoldRequested(long timeoutMs) {
        long newUntil = System.currentTimeMillis() + timeoutMs;
        if (newUntil > audioHoldUntil) {
            audioHoldUntil = newUntil;
            log.debug("[Realtime] 音频保持已激活, 窗口={}ms, channel={}", timeoutMs, channelName);
        }
    }

    /**
     * 释放音频保持
     *
     * @param discard true=丢弃缓冲（技能命中，取消模型响应）；false=释放缓冲到 pacer（超时/未命中，恢复正常播放）
     */
    private void releaseAudioHold(boolean discard) {
        audioHoldUntil = 0;
        if (discard) {
            int discarded = audioHoldBuffer.size();
            audioHoldBuffer.reset();
            if (discarded > 0) {
                log.debug("[Realtime] 音频保持释放(丢弃), 丢弃缓冲={}字节, channel={}", discarded, channelName);
            }
            return;
        }
        if (audioHoldBuffer.size() > 0) {
            byte[] buffered = audioHoldBuffer.toByteArray();
            audioHoldBuffer.reset();
            pipeline.feedBotAudio(buffered);
            log.debug("[Realtime] 音频保持释放(补投), 缓冲={}字节, channel={}", buffered.length, channelName);
        }
    }

    /** 巡检心跳：音频保持超时检查（窗口到期则释放缓冲恢复正常投喂） */
    private void checkAudioHoldExpiry() {
        if (audioHoldUntil > 0 && System.currentTimeMillis() >= audioHoldUntil) {
            log.debug("[Realtime] 音频保持窗口到期, 释放缓冲, channel={}", channelName);
            releaseAudioHold(false);
        }
    }

    /**
     * 队列化固定文本播报（AFTER_TURN 顺延型）：
     * 模型音频仍在播时入队等待，播完后由巡检心跳触发执行；无音频在播则立即执行。
     */
    private void handleSkillSpeakQueued(String text) {
        if (responseGenerating || pipeline.isBotAudioPlaying()) {
            log.debug("[Realtime] 队列化播报入队(模型音频仍在播), channel={}", channelName);
            pendingQueuedSpeak = () -> speakText(text);
            return;
        }
        speakText(text);
    }

    /**
     * 队列化指令驱动播报（AFTER_TURN 顺延型）：
     * 模型音频仍在播时入队等待，播完后由巡检心跳触发执行；无音频在播则立即执行。
     */
    private void handleSkillInstructQueued(String instruction, String fallbackText) {
        if (responseGenerating || pipeline.isBotAudioPlaying()) {
            log.debug("[Realtime] 队列化指令播报入队(模型音频仍在播), channel={}", channelName);
            pendingQueuedSpeak = () -> speakInstruction(instruction, fallbackText);
            return;
        }
        speakInstruction(instruction, fallbackText);
    }

    /** 巡检心跳：队列化播报触发（模型音频播完后接续执行 AFTER_TURN 顺延型播报） */
    private void flushPendingQueuedSpeak() {
        if (Fc.isNull(pendingQueuedSpeak)) {
            return;
        }
        if (responseGenerating || pipeline.isBotAudioPlaying()) {
            return;
        }
        Runnable action = pendingQueuedSpeak;
        pendingQueuedSpeak = null;
        log.info("[Realtime] 模型音频播完, 执行队列化播报, channel={}", channelName);
        action.run();
    }

    /** 关闭并清空模型会话（快照后置 null，避免并发读旧引用） */
    private void closeModel() {
        RealtimeModelSession session = modelSession;
        modelSession = null;
        if (Fc.notNull(session)) {
            try {
                session.close();
            } catch (Exception e) {
                log.warn("[Realtime] 关闭模型会话异常, channel={}==>>{}", channelName, e.getMessage());
            }
        }
    }

    /**
     * 立即挂机：切断音频投喂链路 → 关闭模型会话 → AMI 带外挂断（失败退化为断流 + AGI 挂机）。
     * <p>
     * 必须先切断音频投喂链路（停心跳 + 抢断在途音频 + 停投喂器/播放器）：挂机信号发出后 AudioSocket 随即关闭，
     * 若投喂器仍在运行会持续向已关闭的播放器补静音帧（{@code player.write} 恒返回 false），既刷屏无效日志又空耗线程。
     * <p>
     * 带外挂机原因：AGI 命令通道正被 EXEC AudioSocket 占用，AGI HANGUP 在此期间无法被 Asterisk 处理。
     */
    private void hangupNow() {
        // 优先切断音频投喂链路：停心跳 → 抢断在途音频 → 停投喂器与播放器，杜绝向即将关闭的管道继续投喂
        stopTicker();
        pipeline.interrupt();
        pipeline.stopPlayback();
        closeModel();
        if (Fc.notNull(managerConnection)) {
            try {
                managerConnection.sendAction(new HangupAction(channelName), this::onAmiHangupResponse);
                return;
            } catch (Exception e) {
                log.warn("[Realtime] AMI 挂机下发失败, 退化为断流+AGI挂机, channel={}==>>{}", channelName, e.getMessage());
            }
        }
        hangupFallback();
    }

    /** AMI 挂机响应判定：响应失败时退化为断流 + AGI 挂机（通道已不存在视为挂机已生效） */
    private void onAmiHangupResponse(ManagerResponse response) {
        if (Fc.isNull(response)) {
            log.warn("[Realtime] AMI 挂机响应为空, 退化为断流+AGI挂机, channel={}", channelName);
            hangupFallback();
            return;
        }
        String responseTag = response.getResponse();
        if (Fc.isBlank(responseTag) || "Success".equalsIgnoreCase(responseTag)) {
            return;
        }
        String message = response.getMessage();
        if (Fc.notNull(message) && message.toLowerCase().contains("does not exist")) {
            return;
        }
        log.warn("[Realtime] AMI 挂机响应异常, 退化为断流+AGI挂机, channel={}==>>{}:{}", channelName, responseTag, message);
        hangupFallback();
    }

    /** 挂机退化路径：断开 AudioSocket 释放 AGI 命令通道，随后异步 AGI HANGUP */
    private void hangupFallback() {
        try {
            pipeline.closeStreamSession();
        } catch (Exception e) {
            log.warn("[Realtime] 关闭媒体流会话异常, channel={}==>>{}", channelName, e.getMessage());
        }
        ThreadUtil.execute(() -> {
            try {
                support.hangup();
            } catch (Exception e) {
                log.warn("[Realtime] 退化 AGI 挂机执行异常, channel={}==>>{}", channelName, e.getMessage());
            }
        });
    }

    // ─────────────────────────── 巡检心跳启停 / 拦截器工具 ───────────────────────────

    private void startTicker() {
        stopTicker();
        RealtimeIdleMonitor monitor = new RealtimeIdleMonitor(channelName, () -> post(IDLE_TICK));
        this.ticker = monitor;
        monitor.start();
    }

    private void stopTicker() {
        RealtimeIdleMonitor monitor = ticker;
        ticker = null;
        if (Fc.notNull(monitor)) {
            monitor.stop();
        }
    }

    /** 顺序执行拦截器链，单个拦截器异常不影响通话 */
    private void forEachInterceptor(java.util.function.Consumer<RealtimeTurnInterceptor> action) {
        for (RealtimeTurnInterceptor interceptor : interceptors) {
            try {
                action.accept(interceptor);
            } catch (Exception e) {
                log.warn("[Realtime] 轮次拦截器[{}]执行异常==>>{}", interceptor.getClass().getSimpleName(), e.getMessage());
            }
        }
    }
}
