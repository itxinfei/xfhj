package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.agent.AgentKnowledgeDO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.AgentKnowledgeListVO;
import com.qidiangk.xfhj.aster.pojo.vo.knowledge.KnowledgeQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.knowledge.KnowledgeTestDTO;
import com.qidiangk.xfhj.aster.pojo.vo.knowledge.KnowledgeTestVO;
import com.qidiangk.xfhj.aster.service.IAgentKnowledgeService;
import com.qidiangk.xfhj.common.validated.group.Validation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

/**
 * 智能体知识库：KB-RAG 配置管理
 * <p>
 * 与 maxkb 模块的 /knowledge/select 同前缀但不同资源：这里管 call_agent_knowledge 的 CRUD，
 * 那里是 MaxKB 远端知识库下拉。类名用 Agent 前缀避免与 maxkb 的 KnowledgeController 撞 bean 名。
 *
 * @author 心飞
 */
@Tag(name = "智能体知识库")
@Validated
@RestController
@RequestMapping("/knowledge")
@RequiredArgsConstructor
public class AgentKnowledgeController extends BaseController {

    private final IAgentKnowledgeService agentKnowledgeService;

    @Operation(summary = "知识库分页", description = "支持所属智能体、名称模糊、来源、触发通道、启停筛选；列表不返回两个 JSON 配置")
    @GetMapping("/page")
    public R<Pg<AgentKnowledgeListVO>> page(KnowledgeQueryVO query) {
        return R.data(agentKnowledgeService.page(query));
    }

    @Operation(summary = "知识库详情", description = "含 searchConfig 与 triggerConfig，供编辑回填")
    @GetMapping("/{id}")
    public R<AgentKnowledgeDO> detail(@Parameter(description = "知识库ID") @PathVariable("id") @NotNull Long id) {
        return R.data(agentKnowledgeService.detail(id));
    }

    @Operation(summary = "新增知识库")
    @PostMapping
    public R<Boolean> save(@Validated(Validation.Create.class) @RequestBody AgentKnowledgeDO knowledge) {
        return R.status(agentKnowledgeService.create(knowledge));
    }

    @Operation(summary = "编辑知识库", description = "全字段覆盖，拦截器改工具调用时会把门控规则清空")
    @PutMapping
    public R<Boolean> update(@Validated(Validation.Update.class) @RequestBody AgentKnowledgeDO knowledge) {
        return R.status(agentKnowledgeService.update(knowledge));
    }

    @Operation(summary = "删除知识库")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "知识库ID") @PathVariable("id") @NotNull Long id) {
        return R.status(agentKnowledgeService.delete(id));
    }

    @Operation(summary = "启用/停用知识库", description = "停用后新会话不再装配该知识库")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "知识库ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(agentKnowledgeService.changeEnabled(id, enabled));
    }

    @Operation(summary = "知识库检索试搜", description = "用当前知识库配置现场检索一次，校验地址/凭证连通性与命中效果；失败原因在 error 返回")
    @PostMapping("/{id}/retrieve-test")
    public R<KnowledgeTestVO> retrieveTest(@Parameter(description = "知识库ID") @PathVariable("id") @NotNull Long id,
                                           @Validated @RequestBody KnowledgeTestDTO dto) {
        return R.data(agentKnowledgeService.testRetrieve(id, dto));
    }
}
