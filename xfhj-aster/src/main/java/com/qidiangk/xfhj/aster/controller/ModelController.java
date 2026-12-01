package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.model.ModelDO;
import com.qidiangk.xfhj.aster.dbs.entity.model.ModelVoiceDO;
import com.qidiangk.xfhj.aster.pojo.vo.SelectCodeVo;
import com.qidiangk.xfhj.aster.pojo.vo.model.AiStatusVO;
import com.qidiangk.xfhj.aster.pojo.vo.model.CallModelListVO;
import com.qidiangk.xfhj.aster.pojo.vo.model.ModelProbeVO;
import com.qidiangk.xfhj.aster.pojo.vo.model.ModelQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.model.ModelVerifyVO;
import com.qidiangk.xfhj.aster.pojo.vo.model.ModelVoiceQueryVO;
import com.qidiangk.xfhj.aster.service.ICallModelService;
import com.qidiangk.xfhj.common.validated.group.Validation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import top.jpower.core.ai.client.ChatClients;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

import java.util.List;

/**
 * 模型配置：语音大模型的接入参数（厂商、模型名、地址、Key）
 *
 * @author 心飞
 */
@Tag(name = "模型配置")
@Validated
@RestController
@RequestMapping("/model")
@RequiredArgsConstructor
public class ModelController extends BaseController {

    private final ICallModelService callModelService;

    /** 大模型客户端按需取用：没配 Key 的部署里这个 Bean 根本不存在 */
    private final ObjectProvider<ChatClients> chatClientsProvider;

    @Operation(summary = "AI 能力状态", description = "未配置大模型 API Key 时返回 false，管理端据此展示配置引导而不是报错；probe=true 时真实调用一次模型，用来确认 Key 与网关是否通")
    @GetMapping("/ai-status")
    public R<AiStatusVO> aiStatus(@Parameter(description = "是否真实调用一次模型探活")
                                  @RequestParam(value = "probe", required = false) Boolean probe) {
        ChatClients clients = chatClientsProvider.getIfAvailable();
        if (clients == null) {
            return R.data(new AiStatusVO(false, Boolean.TRUE.equals(probe) ? "未装载大模型客户端，跳过探活" : null));
        }
        if (!Boolean.TRUE.equals(probe)) {
            return R.data(new AiStatusVO(true, null));
        }
        long start = System.nanoTime();
        try {
            String reply = clients.client()
                    .prompt()
                    .system("你是连通性探针，只回答一句话，不超过 20 个字。")
                    .user(u -> u.text("请用一句话说明你是谁"))
                    .call()
                    .content();
            long ms = (System.nanoTime() - start) / 1_000_000;
            String text = reply == null ? "（空响应）" : reply.replaceAll("\\s+", " ").trim();
            if (text.length() > 60) {
                text = text.substring(0, 60) + "…";
            }
            return R.data(new AiStatusVO(true, "探活成功 " + ms + "ms：" + text));
        } catch (Exception e) {
            long ms = (System.nanoTime() - start) / 1_000_000;
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (msg.length() > 200) {
                msg = msg.substring(0, 200) + "…";
            }
            return R.data(new AiStatusVO(true, "探活失败 " + ms + "ms：" + msg));
        }
    }

    @Operation(summary = "模型分页", description = "支持名称模糊、厂商、类型筛选；列表不返回 API Key")
    @GetMapping("/page")
    public R<Pg<CallModelListVO>> page(ModelQueryVO query) {
        return R.data(callModelService.page(query));
    }

    @Operation(summary = "模型下拉选项", description = "返回模型 ID、名称与模型标识，供智能体选择")
    @GetMapping("/dropdown")
    public R<List<SelectCodeVo>> dropdown() {
        return R.data(callModelService.dropdown());
    }

    @Operation(summary = "模型详情", description = "含 API Key，仅用于编辑回填")
    @GetMapping("/{id}")
    public R<ModelDO> detail(@Parameter(description = "模型ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callModelService.detail(id));
    }

    @Operation(summary = "新增模型")
    @PostMapping
    public R<Boolean> save(@Validated(Validation.Create.class) @RequestBody ModelDO model) {
        return R.status(callModelService.create(model));
    }

    @Operation(summary = "编辑模型", description = "全字段提交；名称在同租户内唯一，地址必须是 http(s)/ws(s)")
    @PutMapping
    public R<Boolean> update(@Validated(Validation.Update.class) @RequestBody ModelDO model) {
        return R.status(callModelService.update(model));
    }

    @Operation(summary = "删除模型", description = "仍被智能体或音色引用时拒绝删除")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "模型ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callModelService.delete(id));
    }

    @Operation(summary = "模型连通性探测", description = "解析域名并做 TCP 建连（3 秒超时），只验证网络可达，不校验 Key 与模型名")
    @PostMapping("/{id}/probe")
    public R<ModelProbeVO> probe(@Parameter(description = "模型ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callModelService.probe(id));
    }

    @Operation(summary = "模型接入检测",
            description = "四段独立结论：DNS 解析 → TCP 建连 → Key 鉴权 → 模型名。"
                    + "OpenAI 兼容协议拿 Key 拉 /models（同时比对模型名），火山/讯飞等 WS 协议用握手校验 Key，"
                    + "级联模式跳过鉴权（由 ASR/TTS 各自校验）。无法校验的段落返回 ok=null，页面显示为跳过")
    @PostMapping("/{id}/verify")
    public R<ModelVerifyVO> verify(@Parameter(description = "模型ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callModelService.verify(id));
    }

    @Operation(summary = "音色分页", description = "支持按所属模型、名称模糊、创建类型筛选")
    @GetMapping("/voice/page")
    public R<Pg<ModelVoiceDO>> voicePage(ModelVoiceQueryVO query) {
        return R.data(callModelService.pageVoices(query));
    }

    @Operation(summary = "音色详情")
    @GetMapping("/voice/{id}")
    public R<ModelVoiceDO> voiceDetail(@Parameter(description = "音色ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callModelService.voiceDetail(id));
    }

    @Operation(summary = "新增音色", description = "同一模型下 voiceId 不能重复；voiceFile 可为资源文件ID或可访问地址")
    @PostMapping("/voice")
    public R<Boolean> saveVoice(@Validated(Validation.Create.class) @RequestBody ModelVoiceDO voice) {
        return R.status(callModelService.createVoice(voice));
    }

    @Operation(summary = "编辑音色")
    @PutMapping("/voice")
    public R<Boolean> updateVoice(@Validated(Validation.Update.class) @RequestBody ModelVoiceDO voice) {
        return R.status(callModelService.updateVoice(voice));
    }

    @Operation(summary = "删除音色", description = "仍被智能体选用时拒绝删除")
    @DeleteMapping("/voice/{id}")
    public R<Boolean> removeVoice(@Parameter(description = "音色ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callModelService.deleteVoice(id));
    }
}
