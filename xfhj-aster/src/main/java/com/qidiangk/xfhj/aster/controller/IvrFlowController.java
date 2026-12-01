package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.pojo.vo.ivr.IvrFlowDetailVO;
import com.qidiangk.xfhj.aster.pojo.vo.ivr.IvrFlowPageVO;
import com.qidiangk.xfhj.aster.pojo.vo.ivr.IvrFlowQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.ivr.IvrFlowSaveVO;
import com.qidiangk.xfhj.aster.service.IIvrFlowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

/**
 * IVR 流程编排管理
 *
 * @author 心飞
 */
@Tag(name = "IVR 流程编排")
@Validated
@RestController
@RequestMapping("/ivr-flow")
@RequiredArgsConstructor
public class IvrFlowController extends BaseController {

    private final IIvrFlowService ivrFlowService;

    @Operation(summary = "流程路由分页")
    @GetMapping("/page")
    public R<Pg<IvrFlowPageVO>> page(IvrFlowQueryVO query) {
        return R.data(ivrFlowService.page(query));
    }

    @Operation(summary = "流程详情")
    @GetMapping("/{id}")
    public R<IvrFlowDetailVO> detail(@Parameter(description = "路由ID") @PathVariable("id") @NotNull Long id) {
        return R.data(ivrFlowService.detail(id));
    }

    @Operation(summary = "新建流程")
    @PostMapping
    public R<Long> create(@Valid @RequestBody IvrFlowSaveVO saveVO) {
        return R.data(ivrFlowService.create(saveVO));
    }

    @Operation(summary = "编辑流程")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody IvrFlowSaveVO saveVO) {
        return R.status(ivrFlowService.update(saveVO));
    }

    @Operation(summary = "启停流程")
    @PostMapping("/{id}/status")
    public R<Boolean> changeStatus(@Parameter(description = "路由ID") @PathVariable("id") @NotNull Long id,
                                   @Parameter(description = "是否启用") @RequestParam("status") @NotNull Boolean status) {
        return R.status(ivrFlowService.changeStatus(id, status));
    }

    @Operation(summary = "删除流程")
    @DeleteMapping("/{id}")
    public R<Boolean> delete(@Parameter(description = "路由ID") @PathVariable("id") @NotNull Long id) {
        return R.status(ivrFlowService.delete(id));
    }
}
