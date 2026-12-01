package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.schedule.CallScheduleDO;
import com.qidiangk.xfhj.aster.pojo.vo.schedule.ScheduleQueryVO;
import com.qidiangk.xfhj.aster.service.ICallScheduleService;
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
 * 日程管理
 *
 * @author 心飞
 */
@Tag(name = "日程管理")
@Validated
@RestController
@RequestMapping("/schedule")
@RequiredArgsConstructor
public class ScheduleController extends BaseController {

    private final ICallScheduleService callScheduleService;

    @Operation(summary = "日程分页")
    @GetMapping("/page")
    public R<Pg<CallScheduleDO>> page(ScheduleQueryVO query) {
        return R.data(callScheduleService.page(query));
    }

    @Operation(summary = "启用中的日程列表", description = "按优先级倒序，供路由与技能组按时间段选择")
    @GetMapping("/list")
    public R<List<CallScheduleDO>> list() {
        return R.data(callScheduleService.listEnabled());
    }

    @Operation(summary = "日程详情")
    @GetMapping("/{id}")
    public R<CallScheduleDO> detail(@Parameter(description = "日程ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callScheduleService.getById(id));
    }

    @Operation(summary = "新增日程")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody CallScheduleDO schedule) {
        return R.status(callScheduleService.create(schedule));
    }

    @Operation(summary = "编辑日程")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallScheduleDO schedule) {
        return R.status(callScheduleService.updateSchedule(schedule));
    }

    @Operation(summary = "删除日程")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "日程ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callScheduleService.delete(id));
    }

    @Operation(summary = "启用/停用日程")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "日程ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(callScheduleService.changeEnabled(id, enabled));
    }
}
