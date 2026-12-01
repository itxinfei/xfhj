package com.qidiangk.xfhj.aster.controller;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformAuditQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformAuditVO;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformTenantQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformTenantVO;
import com.qidiangk.xfhj.aster.service.IPlatformTenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

import java.util.Date;

/**
 * 平台租户后台。
 *
 * <p>只有平台根角色可用；进入租户签发短期令牌，业务接口不接受直接指定 tenantCode。</p>
 */
@Tag(name = "平台租户后台")
@Validated
@RestController
@RequestMapping("/platform/tenant")
@RequiredArgsConstructor
public class PlatformTenantController extends BaseController {

    private final IPlatformTenantService platformTenantService;

    @Operation(summary = "租户分页")
    @GetMapping("/page")
    public R<Pg<PlatformTenantVO>> page(PlatformTenantQueryVO query) {
        return R.data(platformTenantService.page(query));
    }

    @Operation(summary = "租户详情与配额用量")
    @GetMapping("/{tenantCode}")
    public R<PlatformTenantVO> detail(@PathVariable String tenantCode) {
        return R.data(platformTenantService.detail(tenantCode));
    }

    @Operation(summary = "启用/停用租户")
    @PostMapping("/{tenantCode}/status")
    public R<Boolean> status(@PathVariable String tenantCode,
                             @Parameter(description = "是否启用") @RequestParam Boolean enabled,
                             @Parameter(description = "操作原因") @RequestParam(required = false) String reason) {
        return R.data(platformTenantService.changeStatus(tenantCode, enabled, reason));
    }

    @Operation(summary = "调整租户账号额度与过期时间")
    @PutMapping("/{tenantCode}/quota")
    public R<Boolean> quota(@PathVariable String tenantCode, @Valid @RequestBody QuotaRequest request) {
        return R.data(platformTenantService.updateQuota(tenantCode, request.accountNumber(),
                request.expireTime(), request.reason()));
    }

    @Operation(summary = "签发进入租户的短期作用域令牌")
    @PostMapping("/{tenantCode}/enter")
    public R<IPlatformTenantService.EnterResult> enter(@PathVariable String tenantCode,
                                                       @Valid @RequestBody EnterRequest request) {
        return R.data(platformTenantService.enter(tenantCode, request.reason(), request.minutes()));
    }

    @Operation(summary = "平台操作审计分页")
    @GetMapping("/audit/page")
    public R<Pg<PlatformAuditVO>> auditPage(PlatformAuditQueryVO query) {
        return R.data(platformTenantService.auditPage(query));
    }

    /**
     * @param accountNumber 账号额度，-1 不限
     * @param expireTime    过期时间
     * @param reason        操作原因
     */
    public record QuotaRequest(Integer accountNumber,
                               @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8") Date expireTime,
                               String reason) {
    }

    /**
     * @param reason  进入原因
     * @param minutes 有效分钟数，5-120，默认 30
     */
    public record EnterRequest(String reason, Integer minutes) {
    }
}
