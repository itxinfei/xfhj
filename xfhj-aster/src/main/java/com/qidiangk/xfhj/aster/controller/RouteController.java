package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.route.CallRouteDO;
import com.qidiangk.xfhj.aster.pojo.vo.route.RouteQueryVO;
import com.qidiangk.xfhj.aster.service.ICallRouteService;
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
 * 号码路由管理
 *
 * @author 心飞
 */
@Tag(name = "号码路由")
@Validated
@RestController
@RequestMapping("/route")
@RequiredArgsConstructor
public class RouteController extends BaseController {

    private final ICallRouteService callRouteService;

    @Operation(summary = "路由分页")
    @GetMapping("/page")
    public R<Pg<CallRouteDO>> page(RouteQueryVO query) {
        return R.data(callRouteService.page(query));
    }

    @Operation(summary = "路由详情")
    @GetMapping("/{id}")
    public R<CallRouteDO> detail(@Parameter(description = "路由ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callRouteService.getById(id));
    }

    @Operation(summary = "新增路由")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody CallRouteDO route) {
        return R.status(callRouteService.create(route));
    }

    @Operation(summary = "编辑路由")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallRouteDO route) {
        return R.status(callRouteService.updateRoute(route));
    }

    @Operation(summary = "删除路由")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "路由ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callRouteService.delete(id));
    }

    @Operation(summary = "启用/停用路由")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "路由ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(callRouteService.changeEnabled(id, enabled));
    }

    @Operation(summary = "匹配路由", description = "按号码与方向匹配，返回优先级最高且日程生效的路由；无命中 data 为空")
    @GetMapping("/match")
    public R<CallRouteDO> match(@Parameter(description = "号码") @RequestParam("number") String number,
                                @Parameter(description = "方向 1:呼入 2:呼出") @RequestParam(value = "type", defaultValue = "1") Integer type) {
        return R.data(callRouteService.match(number, type));
    }
}
