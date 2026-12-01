package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.number.CallNumberDO;
import com.qidiangk.xfhj.aster.pojo.vo.number.NumberQueryVO;
import com.qidiangk.xfhj.aster.service.ICallNumberService;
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

/**
 * 号码管理
 *
 * @author 心飞
 */
@Tag(name = "号码管理")
@Validated
@RestController
@RequestMapping("/number")
@RequiredArgsConstructor
public class NumberController extends BaseController {

    private final ICallNumberService callNumberService;

    @Operation(summary = "号码分页")
    @GetMapping("/page")
    public R<Pg<CallNumberDO>> page(NumberQueryVO query) {
        return R.data(callNumberService.page(query));
    }

    @Operation(summary = "号码详情")
    @GetMapping("/{id}")
    public R<CallNumberDO> detail(@Parameter(description = "号码ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callNumberService.getById(id));
    }

    @Operation(summary = "新增号码")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody CallNumberDO number) {
        return R.status(callNumberService.create(number));
    }

    @Operation(summary = "编辑号码")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallNumberDO number) {
        return R.status(callNumberService.updateNumber(number));
    }

    @Operation(summary = "删除号码")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "号码ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callNumberService.delete(id));
    }

    @Operation(summary = "启用/停用号码")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "号码ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(callNumberService.changeEnabled(id, enabled));
    }
}
