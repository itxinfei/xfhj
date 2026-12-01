package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.dao.asterisk.EndpointsDao;
import com.qidiangk.xfhj.aster.dbs.entity.asterisk.EndpointsDO;
import com.qidiangk.xfhj.aster.dbs.entity.number.CallDidDO;
import com.qidiangk.xfhj.aster.pojo.vo.number.DidQueryVO;
import com.qidiangk.xfhj.aster.service.ICallDidService;
import com.qidiangk.xfhj.aster.service.support.InboundDidGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

/**
 * 呼入 DID 归属管理
 *
 * @author 心飞
 */
@Tag(name = "DID 归属管理")
@Validated
@RestController
@RequestMapping("/did")
@RequiredArgsConstructor
public class DidController extends BaseController {

    private final ICallDidService callDidService;
    private final InboundDidGuard inboundDidGuard;
    private final EndpointsDao endpointsDao;

    @Operation(summary = "DID 分页")
    @GetMapping("/page")
    public R<Pg<CallDidDO>> page(DidQueryVO query) {
        return R.data(callDidService.page(query));
    }

    @Operation(summary = "DID 详情")
    @GetMapping("/{id}")
    public R<CallDidDO> detail(@PathVariable Long id) {
        return R.data(callDidService.getById(id));
    }

    @Operation(summary = "新增 DID")
    @PostMapping
    public R<Boolean> add(@Valid @RequestBody CallDidDO did) {
        return R.data(callDidService.create(did));
    }

    @Operation(summary = "修改 DID")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallDidDO did) {
        return R.data(callDidService.updateDid(did));
    }

    @Operation(summary = "删除 DID")
    @DeleteMapping("/{id}")
    public R<Boolean> delete(@PathVariable Long id) {
        return R.data(callDidService.delete(id));
    }

    @Operation(summary = "启用/停用 DID")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@PathVariable Long id,
                                    @Parameter(description = "是否启用") @RequestParam Boolean enabled) {
        return R.data(callDidService.changeEnabled(id, enabled));
    }

    /**
     * 入站判定诊断：不发起真实呼叫，只跑与 AGI 相同的 DID/中继/租户校验，便于上线前核对配置。
     */
    @Operation(summary = "预检入站 DID 判定")
    @GetMapping("/check")
    public R<DidCheckResult> check(@RequestParam @NotBlank String phone,
                                   @RequestParam @NotBlank String endpointId,
                                   @RequestParam(required = false) String channelTenant) {
        EndpointsDO endpoint = endpointsDao.getById(endpointId);
        if (endpoint == null) {
            return R.data(new DidCheckResult(false, "ENDPOINT_NOT_FOUND", null, null, null, null));
        }
        InboundDidGuard.Result result = inboundDidGuard.resolve(phone, endpointId,
                endpoint.getTenantid(), channelTenant);
        Long routeId = result.route() == null ? null : result.route().getId();
        String routeName = result.route() == null ? null : result.route().getName();
        Long didId = result.did() == null ? null : result.did().getId();
        return R.data(new DidCheckResult(result.allowed(), result.reason(), result.tenant(),
                didId, routeId, routeName));
    }

    public record DidCheckResult(boolean allowed, String reason, String tenant,
                                 Long didId, Long routeId, String routeName) {
    }
}
