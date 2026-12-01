package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.agent.AgentDO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.AgentDetailVO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.AgentModelOptionVO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.AgentQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.AgentVoiceOptionVO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.DialogueAgentListVO;
import com.qidiangk.xfhj.aster.service.ICallAgentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

import java.util.List;

/**
 * AI 智能体管理
 *
 * @author 心飞
 */
@Tag(name = "AI 智能体")
@Validated
@RestController
@RequestMapping("/agent")
@RequiredArgsConstructor
public class AgentController extends BaseController {

    private final ICallAgentService callAgentService;

    @Operation(summary = "智能体分页", description = "支持名称模糊、厂商、启停状态筛选")
    @GetMapping("/page")
    public R<Pg<DialogueAgentListVO>> page(AgentQueryVO query) {
        return R.data(callAgentService.page(query));
    }

    @Operation(summary = "可选模型", description = "只返回模型名称、厂商与模型标识，不含 API Key")
    @GetMapping("/model/list")
    public R<List<AgentModelOptionVO>> models() {
        return R.data(callAgentService.listModels());
    }

    @Operation(summary = "可选音色", description = "按模型筛选音色，返回音色名称与传给模型的 voiceId")
    @GetMapping("/voice/list")
    public R<List<AgentVoiceOptionVO>> voices(
            @Parameter(description = "模型ID") @RequestParam(value = "modelId", required = false) Long modelId) {
        return R.data(callAgentService.listVoices(modelId));
    }

    @Operation(summary = "智能体详情", description = "包含技能与知识库配置")
    @GetMapping("/{id}")
    public R<AgentDetailVO> detail(@Parameter(description = "智能体ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callAgentService.detail(id));
    }

    @Operation(summary = "新增智能体")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody AgentDO agent) {
        return R.status(callAgentService.create(agent));
    }

    @Operation(summary = "编辑智能体", description = "全字段覆盖，可清空描述、开场语、静默挂机等可选项")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody AgentDO agent) {
        return R.status(callAgentService.updateAgent(agent));
    }

    @Operation(summary = "删除智能体", description = "同时删除其技能与知识库配置")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "智能体ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callAgentService.delete(id));
    }

    @Operation(summary = "启用/停用智能体", description = "停用后新呼叫不再装配该智能体")
    @PostMapping("/{id}/status")
    public R<Boolean> changeStatus(@Parameter(description = "智能体ID") @PathVariable("id") @NotNull Long id,
                                   @Parameter(description = "是否启用") @RequestParam("status") @NotNull Boolean status) {
        return R.status(callAgentService.changeStatus(id, status));
    }
}
