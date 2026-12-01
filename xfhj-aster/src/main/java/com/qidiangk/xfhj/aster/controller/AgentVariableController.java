package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.variable.VariableDO;
import com.qidiangk.xfhj.aster.pojo.vo.variable.AgentVariableQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.variable.VariableListVO;
import com.qidiangk.xfhj.aster.service.IVariableService;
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
 * 智能体变量：第三方接口取数 + JSON 路径映射，供提示词 ${变量ID.字段} 占位符使用
 * <p>
 * 路径用 /agent-variable，与呼叫中心其它 /variable 概念区分。
 *
 * @author 心飞
 */
@Tag(name = "智能体变量")
@Validated
@RestController
@RequestMapping("/agent-variable")
@RequiredArgsConstructor
public class AgentVariableController extends BaseController {

    private final IVariableService variableService;

    @Operation(summary = "变量分页", description = "支持名称模糊与启用状态筛选；列表不含请求头/参数/变量定义三个 JSON")
    @GetMapping("/page")
    public R<Pg<VariableListVO>> page(AgentVariableQueryVO query) {
        return R.data(variableService.page(query));
    }

    @Operation(summary = "变量详情", description = "含请求头、请求参数、变量定义，供编辑回填")
    @GetMapping("/{id}")
    public R<VariableDO> detail(@Parameter(description = "变量ID") @PathVariable("id") @NotNull Long id) {
        return R.data(variableService.detail(id));
    }

    @Operation(summary = "新增变量", description = "未显式传状态时默认停用，确认接口可用后再启用")
    @PostMapping
    public R<Boolean> save(@Validated(Validation.Create.class) @RequestBody VariableDO variable) {
        return R.status(variableService.create(variable));
    }

    @Operation(summary = "编辑变量", description = "全字段覆盖，允许清空请求头/请求参数/变量定义")
    @PutMapping
    public R<Boolean> update(@Validated(Validation.Update.class) @RequestBody VariableDO variable) {
        return R.status(variableService.update(variable));
    }

    @Operation(summary = "删除变量")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "变量ID") @PathVariable("id") @NotNull Long id) {
        return R.status(variableService.delete(id));
    }

    @Operation(summary = "启用/停用变量", description = "停用后占位符不再发起第三方请求，直接使用「无」")
    @PostMapping("/{id}/status")
    public R<Boolean> changeStatus(@Parameter(description = "变量ID") @PathVariable("id") @NotNull Long id,
                                   @Parameter(description = "是否启用") @RequestParam("status") @NotNull Boolean status) {
        return R.status(variableService.toggleStatus(id, status));
    }
}
