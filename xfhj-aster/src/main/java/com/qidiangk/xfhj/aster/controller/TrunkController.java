package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.trunk.CallTrunkDO;
import com.qidiangk.xfhj.aster.pojo.vo.trunk.TrunkQueryVO;
import com.qidiangk.xfhj.aster.service.ICallTrunkService;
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
 * 线路中继管理
 *
 * @author 心飞
 */
@Tag(name = "线路中继")
@Validated
@RestController
@RequestMapping("/trunk")
@RequiredArgsConstructor
public class TrunkController extends BaseController {

    private final ICallTrunkService callTrunkService;

    @Operation(summary = "中继分页")
    @GetMapping("/page")
    public R<Pg<CallTrunkDO>> page(TrunkQueryVO query) {
        return R.data(callTrunkService.page(query));
    }

    @Operation(summary = "启用中的中继列表", description = "供路由选择外呼中继")
    @GetMapping("/list")
    public R<List<CallTrunkDO>> list() {
        return R.data(callTrunkService.listEnabled());
    }

    @Operation(summary = "中继详情")
    @GetMapping("/{id}")
    public R<CallTrunkDO> detail(@Parameter(description = "中继ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callTrunkService.getById(id));
    }

    @Operation(summary = "新增中继")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody CallTrunkDO trunk) {
        return R.status(callTrunkService.create(trunk));
    }

    @Operation(summary = "编辑中继")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallTrunkDO trunk) {
        return R.status(callTrunkService.updateTrunk(trunk));
    }

    @Operation(summary = "删除中继")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "中继ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callTrunkService.delete(id));
    }

    @Operation(summary = "启用/停用中继", description = "停用会回收 Asterisk 端点")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "中继ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(callTrunkService.changeEnabled(id, enabled));
    }

    @Operation(summary = "重推中继配置", description = "把当前配置重新写入 Asterisk realtime")
    @PostMapping("/{id}/sync")
    public R<Boolean> sync(@Parameter(description = "中继ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callTrunkService.syncToAsterisk(id));
    }
}
