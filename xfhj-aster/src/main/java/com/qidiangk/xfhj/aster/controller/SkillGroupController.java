package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.skill.CallSkillGroupDO;
import com.qidiangk.xfhj.aster.pojo.vo.skill.SeatSkillAssignVO;
import com.qidiangk.xfhj.aster.pojo.vo.skill.SeatSkillVO;
import com.qidiangk.xfhj.aster.pojo.vo.skill.SkillGroupQueryVO;
import com.qidiangk.xfhj.aster.service.ICallSkillGroupService;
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
 * 技能组管理
 *
 * @author 心飞
 */
@Tag(name = "技能组管理")
@Validated
@RestController
@RequestMapping("/skill")
@RequiredArgsConstructor
public class SkillGroupController extends BaseController {

    private final ICallSkillGroupService callSkillGroupService;

    @Operation(summary = "技能组分页")
    @GetMapping("/page")
    public R<Pg<CallSkillGroupDO>> page(SkillGroupQueryVO query) {
        return R.data(callSkillGroupService.page(query));
    }

    @Operation(summary = "启用中的技能组列表")
    @GetMapping("/list")
    public R<List<CallSkillGroupDO>> list() {
        return R.data(callSkillGroupService.listEnabled());
    }

    @Operation(summary = "技能组详情")
    @GetMapping("/{id}")
    public R<CallSkillGroupDO> detail(@Parameter(description = "技能组ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callSkillGroupService.getById(id));
    }

    @Operation(summary = "新增技能组")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody CallSkillGroupDO group) {
        return R.status(callSkillGroupService.create(group));
    }

    @Operation(summary = "编辑技能组")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallSkillGroupDO group) {
        return R.status(callSkillGroupService.updateGroup(group));
    }

    @Operation(summary = "删除技能组")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "技能组ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callSkillGroupService.delete(id));
    }

    @Operation(summary = "启用/停用技能组")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "技能组ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(callSkillGroupService.changeEnabled(id, enabled));
    }

    @Operation(summary = "技能组下的坐席")
    @GetMapping("/{id}/seats")
    public R<List<SeatSkillVO>> listSeats(@Parameter(description = "技能组ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callSkillGroupService.listSeats(id));
    }

    @Operation(summary = "分配坐席（覆盖式）")
    @PostMapping("/{id}/seats")
    public R<Boolean> assignSeats(@Parameter(description = "技能组ID") @PathVariable("id") @NotNull Long id,
                                  @RequestBody @Valid List<SeatSkillAssignVO> seats) {
        return R.status(callSkillGroupService.assignSeats(id, seats));
    }

    @Operation(summary = "移除技能组内的坐席")
    @DeleteMapping("/{id}/seats/{seatId}")
    public R<Boolean> removeSeat(@Parameter(description = "技能组ID") @PathVariable("id") @NotNull Long id,
                                 @Parameter(description = "坐席ID") @PathVariable("seatId") @NotNull Long seatId) {
        return R.status(callSkillGroupService.removeSeat(id, seatId));
    }

    @Operation(summary = "重推到 Asterisk", description = "重建 queues / queue_members 并发 AMI queue reload，PBX 恢复后可用")
    @PostMapping("/{id}/sync")
    public R<Boolean> sync(@Parameter(description = "技能组ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callSkillGroupService.syncToAsterisk(id));
    }
}
