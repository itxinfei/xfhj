package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.number.CallNumberPoolDO;
import com.qidiangk.xfhj.aster.pojo.vo.number.NumberPoolNextVO;
import com.qidiangk.xfhj.aster.pojo.vo.number.NumberPoolQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.number.NumberPoolRelAssignVO;
import com.qidiangk.xfhj.aster.pojo.vo.number.NumberPoolRelVO;
import com.qidiangk.xfhj.aster.service.ICallNumberPoolService;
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
 * 号码池管理
 *
 * @author 心飞
 */
@Tag(name = "号码池管理")
@Validated
@RestController
@RequestMapping("/number-pool")
@RequiredArgsConstructor
public class NumberPoolController extends BaseController {

    private final ICallNumberPoolService callNumberPoolService;

    @Operation(summary = "号码池分页")
    @GetMapping("/page")
    public R<Pg<CallNumberPoolDO>> page(NumberPoolQueryVO query) {
        return R.data(callNumberPoolService.page(query));
    }

    @Operation(summary = "启用中的号码池列表")
    @GetMapping("/list")
    public R<List<CallNumberPoolDO>> list() {
        return R.data(callNumberPoolService.listEnabled());
    }

    @Operation(summary = "号码池详情")
    @GetMapping("/{id}")
    public R<CallNumberPoolDO> detail(@Parameter(description = "号码池ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callNumberPoolService.getById(id));
    }

    @Operation(summary = "新增号码池")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody CallNumberPoolDO pool) {
        return R.status(callNumberPoolService.create(pool));
    }

    @Operation(summary = "编辑号码池")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallNumberPoolDO pool) {
        return R.status(callNumberPoolService.updatePool(pool));
    }

    @Operation(summary = "删除号码池")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "号码池ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callNumberPoolService.delete(id));
    }

    @Operation(summary = "启用/停用号码池")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "号码池ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(callNumberPoolService.changeEnabled(id, enabled));
    }

    @Operation(summary = "号码池内的号码")
    @GetMapping("/{id}/numbers")
    public R<List<NumberPoolRelVO>> listNumbers(@Parameter(description = "号码池ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callNumberPoolService.listNumbers(id));
    }

    @Operation(summary = "分配号码（覆盖式）")
    @PostMapping("/{id}/numbers")
    public R<Boolean> assignNumbers(@Parameter(description = "号码池ID") @PathVariable("id") @NotNull Long id,
                                    @RequestBody @Valid List<NumberPoolRelAssignVO> numbers) {
        return R.status(callNumberPoolService.assignNumbers(id, numbers));
    }

    @Operation(summary = "移除号码池内的号码")
    @DeleteMapping("/{id}/numbers/{numberId}")
    public R<Boolean> removeNumber(@Parameter(description = "号码池ID") @PathVariable("id") @NotNull Long id,
                                   @Parameter(description = "号码ID") @PathVariable("numberId") @NotNull Long numberId) {
        return R.status(callNumberPoolService.removeNumber(id, numberId));
    }

    @Operation(summary = "取下一个外显号码", description = "按池策略（随机/轮询）返回，轮询游标落库")
    @GetMapping("/{id}/next")
    public R<NumberPoolNextVO> next(@Parameter(description = "号码池ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "号码类型 1:主叫显号 2:被叫显号，缺省 1")
                                    @RequestParam(value = "type", required = false) Integer type) {
        return R.data(callNumberPoolService.next(id, type));
    }
}
