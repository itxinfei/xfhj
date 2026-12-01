package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.agent.AgentSkillDO;
import com.qidiangk.xfhj.aster.pojo.vo.skill.AgentSkillListVO;
import com.qidiangk.xfhj.aster.pojo.vo.skill.SkillQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.skill.SkillSimulateDTO;
import com.qidiangk.xfhj.aster.pojo.vo.skill.SkillSimulateVO;
import com.qidiangk.xfhj.aster.service.IAgentSkillService;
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
 * 智能体技能：链路型（钩子拦截）/ 工具型（模型函数调用）配置管理
 * <p>
 * 路径用 /agent-skill，避免与呼叫中心坐席技能组 /skill 冲突。
 *
 * @author 心飞
 */
@Tag(name = "智能体技能")
@Validated
@RestController
@RequestMapping("/agent-skill")
@RequiredArgsConstructor
public class AgentSkillController extends BaseController {

    private final IAgentSkillService agentSkillService;

    @Operation(summary = "技能分页", description = "支持所属智能体、名称模糊、技能类型、挂载点、启停筛选；列表不含两个配置 JSON")
    @GetMapping("/page")
    public R<Pg<AgentSkillListVO>> page(SkillQueryVO query) {
        return R.data(agentSkillService.page(query));
    }

    @Operation(summary = "技能详情", description = "含触发条件与动作配置，供编辑回填")
    @GetMapping("/{id}")
    public R<AgentSkillDO> detail(@Parameter(description = "技能ID") @PathVariable("id") @NotNull Long id) {
        return R.data(agentSkillService.detail(id));
    }

    @Operation(summary = "新增技能")
    @PostMapping
    public R<Boolean> save(@Validated(Validation.Create.class) @RequestBody AgentSkillDO skill) {
        return R.status(agentSkillService.create(skill));
    }

    @Operation(summary = "编辑技能", description = "全字段覆盖；链路型改工具型会清空挂载点与触发条件")
    @PutMapping
    public R<Boolean> update(@Validated(Validation.Update.class) @RequestBody AgentSkillDO skill) {
        return R.status(agentSkillService.update(skill));
    }

    @Operation(summary = "删除技能")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "技能ID") @PathVariable("id") @NotNull Long id) {
        return R.status(agentSkillService.delete(id));
    }

    @Operation(summary = "启用/停用技能", description = "停用后新会话不再装配该技能")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "技能ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(agentSkillService.changeEnabled(id, enabled));
    }

    @Operation(summary = "技能试跑", description = "用样例会话数据评估触发条件，不执行动作、不发起呼叫；模型理解规则按未命中处理")
    @PostMapping("/{id}/simulate")
    public R<SkillSimulateVO> simulate(@Parameter(description = "技能ID") @PathVariable("id") @NotNull Long id,
                                       @Validated @RequestBody SkillSimulateDTO dto) {
        return R.data(agentSkillService.simulate(id, dto));
    }
}
