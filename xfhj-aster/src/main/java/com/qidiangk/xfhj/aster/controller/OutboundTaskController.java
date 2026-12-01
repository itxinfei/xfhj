package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.ivr.OutTaskDO;
import com.qidiangk.xfhj.aster.dbs.entity.trunk.CallTrunkDO;
import com.qidiangk.xfhj.aster.pojo.vo.outbound.OutboundPhoneImportVO;
import com.qidiangk.xfhj.aster.pojo.vo.outbound.OutboundPhoneQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.outbound.OutboundRouteOptionVO;
import com.qidiangk.xfhj.aster.pojo.vo.outbound.OutboundTaskPageVO;
import com.qidiangk.xfhj.aster.pojo.vo.outbound.OutboundTaskQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.outbound.OutboundTaskSaveVO;
import com.qidiangk.xfhj.aster.pojo.vo.outbound.OutboundTaskStatsVO;
import com.qidiangk.xfhj.aster.pojo.vo.task.PhoneListVO;
import com.qidiangk.xfhj.aster.service.IOutboundTaskService;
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

import java.util.List;

/**
 * 外呼任务管理
 *
 * @author 心飞
 */
@Tag(name = "外呼任务")
@Validated
@RestController
@RequestMapping("/outbound")
@RequiredArgsConstructor
public class OutboundTaskController extends BaseController {

    private final IOutboundTaskService outboundTaskService;

    @Operation(summary = "外呼任务分页", description = "含线路号、呼出模板名与号码量统计")
    @GetMapping("/page")
    public R<Pg<OutboundTaskPageVO>> page(OutboundTaskQueryVO query) {
        return R.data(outboundTaskService.page(query));
    }

    @Operation(summary = "可选呼出模板", description = "只返回启用中的呼出流程")
    @GetMapping("/route/list")
    public R<List<OutboundRouteOptionVO>> routes() {
        return R.data(outboundTaskService.listRoutes());
    }

    @Operation(summary = "可选外呼线路", description = "只返回启用且支持呼出的中继")
    @GetMapping("/trunk/list")
    public R<List<CallTrunkDO>> trunks() {
        return R.data(outboundTaskService.listTrunks());
    }

    @Operation(summary = "任务详情")
    @GetMapping("/{id}")
    public R<OutTaskDO> detail(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id) {
        return R.data(outboundTaskService.detail(id));
    }

    @Operation(summary = "新增任务")
    @PostMapping
    public R<Boolean> save(@RequestBody OutboundTaskSaveVO task) {
        return R.status(outboundTaskService.create(task));
    }

    @Operation(summary = "编辑任务", description = "进行中的任务必须先暂停")
    @PutMapping
    public R<Boolean> update(@RequestBody OutboundTaskSaveVO task) {
        return R.status(outboundTaskService.updateTask(task));
    }

    @Operation(summary = "删除任务", description = "同时删除任务下的号码记录")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id) {
        return R.status(outboundTaskService.delete(id));
    }

    @Operation(summary = "启动任务", description = "校验线路、模板与待拨打号码后置为进行中")
    @PostMapping("/{id}/start")
    public R<Boolean> start(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id) {
        return R.status(outboundTaskService.start(id));
    }

    @Operation(summary = "暂停任务")
    @PostMapping("/{id}/pause")
    public R<Boolean> pause(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id) {
        return R.status(outboundTaskService.pause(id));
    }

    @Operation(summary = "结束任务", description = "结束后需导入新号码才能再次启动")
    @PostMapping("/{id}/finish")
    public R<Boolean> finish(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id) {
        return R.status(outboundTaskService.finish(id));
    }

    @Operation(summary = "任务号码量统计")
    @GetMapping("/{id}/stats")
    public R<OutboundTaskStatsVO> stats(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id) {
        return R.data(outboundTaskService.stats(id));
    }

    @Operation(summary = "任务号码分页")
    @GetMapping("/{id}/phones")
    public R<Pg<PhoneListVO>> phones(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id,
                                     OutboundPhoneQueryVO query) {
        return R.data(outboundTaskService.phones(id, query));
    }

    @Operation(summary = "导入号码", description = "换行/逗号/分号分隔，单次最多 5000 个；可带整批共享参数")
    @PostMapping("/{id}/phones")
    public R<Integer> importPhones(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id,
                                   @RequestBody OutboundPhoneImportVO request) {
        return R.data(outboundTaskService.importPhones(id, request));
    }

    @Operation(summary = "删除未拨打号码")
    @DeleteMapping("/{id}/phones/{phoneId}")
    public R<Boolean> removePhone(@Parameter(description = "任务ID") @PathVariable("id") @NotNull Long id,
                                  @Parameter(description = "号码记录ID") @PathVariable("phoneId") @NotNull Long phoneId) {
        return R.status(outboundTaskService.removePhone(id, phoneId));
    }
}
