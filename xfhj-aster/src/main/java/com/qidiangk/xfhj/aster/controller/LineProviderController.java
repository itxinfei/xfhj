package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.pojo.dto.line.LineDeprovisionDTO;
import com.qidiangk.xfhj.aster.pojo.dto.line.LineNumberReleaseDTO;
import com.qidiangk.xfhj.aster.pojo.dto.line.LineNumberReserveDTO;
import com.qidiangk.xfhj.aster.pojo.dto.line.LineProvisionDTO;
import com.qidiangk.xfhj.aster.pojo.dto.line.LineProviderTestDTO;
import com.qidiangk.xfhj.aster.pojo.dto.line.LineUsageDTO;
import com.qidiangk.xfhj.aster.pojo.vo.line.LineProviderCatalogVO;
import com.qidiangk.xfhj.aster.service.line.LineProvider;
import com.qidiangk.xfhj.aster.service.line.LineProviderRegistry;
import com.qidiangk.xfhj.aster.service.line.LineSupport;
import com.qidiangk.xfhj.aster.service.line.LineTestMode;
import com.qidiangk.xfhj.aster.service.line.model.LineDeprovisionCommand;
import com.qidiangk.xfhj.aster.service.line.model.LineNumberCommand;
import com.qidiangk.xfhj.aster.service.line.model.LineNumberInfo;
import com.qidiangk.xfhj.aster.service.line.model.LineNumberResult;
import com.qidiangk.xfhj.aster.service.line.model.LineProvisionCommand;
import com.qidiangk.xfhj.aster.service.line.model.LineProvisionResult;
import com.qidiangk.xfhj.aster.service.line.model.LineProviderContext;
import com.qidiangk.xfhj.aster.service.line.model.LineProviderStatus;
import com.qidiangk.xfhj.aster.service.line.model.LineProviderTestCommand;
import com.qidiangk.xfhj.aster.service.line.model.LineProviderTestResult;
import com.qidiangk.xfhj.aster.service.line.model.LineUsageCommand;
import com.qidiangk.xfhj.aster.service.line.model.LineUsageResult;
import com.qidiangk.xfhj.aster.service.support.TenantScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.exception.JpowerError;
import com.qidiangk.xfhj.platform.exception.JpowerAssert;
import com.qidiangk.xfhj.platform.rsp.R;

import java.util.LinkedHashMap;
import java.util.List;

/**
 * 线路供应商接入。
 * <p>
 * 这一组接口只做线路供应层的能力发现、状态检查、测试、开通/回收预留，不改现有
 * {@code /trunk} 中继管理和外呼调度。没有真实线路时默认走 mock，不会产生真实副作用。
 *
 * @author 心飞
 */
@Tag(name = "线路供应商")
@Validated
@RestController
@RequestMapping("/line-provider")
@RequiredArgsConstructor
public class LineProviderController extends BaseController {

    private final LineProviderRegistry lineProviderRegistry;

    @Operation(summary = "供应商目录", description = "返回已装配的供应商、能力和当前激活项")
    @GetMapping("/catalog")
    public R<LineProviderCatalogVO> catalog() {
        LineProvider active = lineProviderRegistry.active();
        return R.data(LineProviderCatalogVO.builder()
                .activeProvider(active.descriptor().getCode())
                .testMode(active.descriptor().isTestMode())
                .providers(lineProviderRegistry.catalog())
                .build());
    }

    @Operation(summary = "供应商状态", description = "只返回安全诊断信息，不包含密码和密钥")
    @GetMapping("/status")
    public R<LineProviderStatus> status(
            @Parameter(description = "供应商标识，默认当前激活项")
            @RequestParam(value = "provider", required = false) String provider,
            @Parameter(description = "可选，指定某条中继")
            @RequestParam(value = "trunkId", required = false) Long trunkId) {
        LineProvider selected = resolve(provider);
        return R.data(selected.status(context(trunkId)));
    }

    @Operation(summary = "测试线路", description = "默认干跑；mock 返回模拟结果，SIP 中继只检查配置和端点，不发真实呼叫")
    @PostMapping("/test")
    public R<LineProviderTestResult> test(@Valid @RequestBody LineProviderTestDTO request) {
        LineProvider selected = resolve(request.getProvider());
        LineProviderTestCommand command = LineProviderTestCommand.builder()
                .provider(selected.descriptor().getCode())
                .tenantCode(TenantScope.current())
                .trunkId(request.getTrunkId())
                .phone(LineSupport.trimToNull(request.getPhone()))
                .did(LineSupport.trimToNull(request.getDid()))
                .mode(LineTestMode.normalize(request.getMode()))
                .dryRun(LineSupport.dryRun(request.getDryRun()))
                .build();
        return R.data(selected.test(command));
    }

    @Operation(summary = "开通线路（预留）", description = "默认干跑；mock 返回模拟引用，api 只校验配置，sip-trunk 走 /trunk")
    @PostMapping("/provision")
    public R<LineProvisionResult> provision(@Valid @RequestBody LineProvisionDTO request) {
        LineProvider selected = resolve(request.getProvider());
        LineProvisionCommand command = LineProvisionCommand.builder()
                .provider(selected.descriptor().getCode())
                .tenantCode(TenantScope.current())
                .trunkId(request.getTrunkId())
                .trunkName(LineSupport.trimToNull(request.getTrunkName()))
                .lineNumber(LineSupport.trimToNull(request.getLineNumber()))
                .connectType(LineSupport.trimToNull(request.getConnectType()))
                .host(LineSupport.trimToNull(request.getHost()))
                .port(request.getPort())
                .authUsername(LineSupport.trimToNull(request.getAuthUsername()))
                .authPassword(LineSupport.trimToNull(request.getAuthPassword()))
                .attributes(request.getAttributes() == null ? new LinkedHashMap<>() : request.getAttributes())
                .dryRun(LineSupport.dryRun(request.getDryRun()))
                .build();
        return R.data(selected.provision(command));
    }

    @Operation(summary = "回收线路（预留）", description = "默认干跑；真实回收必须先确认没有 DID、路由、外呼任务引用")
    @PostMapping("/deprovision")
    public R<LineProvisionResult> deprovision(@Valid @RequestBody LineDeprovisionDTO request) {
        LineProvider selected = resolve(request.getProvider());
        LineDeprovisionCommand command = LineDeprovisionCommand.builder()
                .provider(selected.descriptor().getCode())
                .tenantCode(TenantScope.current())
                .trunkId(request.getTrunkId())
                .providerRef(LineSupport.trimToNull(request.getProviderRef()))
                .dryRun(LineSupport.dryRun(request.getDryRun()))
                .build();
        return R.data(selected.deprovision(command));
    }

    @Operation(summary = "号码资源列表（预留）", description = "供应商侧可开/已占号码，不是本地 DID 绑定")
    @GetMapping("/numbers")
    public R<List<LineNumberInfo>> numbers(
            @Parameter(description = "供应商标识，默认当前激活项")
            @RequestParam(value = "provider", required = false) String provider) {
        LineProvider selected = resolve(provider);
        return R.data(selected.listNumbers(context(null)));
    }

    @Operation(summary = "预留号码（预留）", description = "默认干跑；mock 返回模拟号码，api 需配置齐全且 dryRun=true")
    @PostMapping("/numbers/reserve")
    public R<LineNumberResult> reserveNumber(@Valid @RequestBody LineNumberReserveDTO request) {
        LineProvider selected = resolve(request.getProvider());
        LineNumberCommand command = LineNumberCommand.builder()
                .provider(selected.descriptor().getCode())
                .tenantCode(TenantScope.current())
                .number(LineSupport.trimToNull(request.getNumber()))
                .region(LineSupport.trimToNull(request.getRegion()))
                .numberType(LineSupport.trimToNull(request.getNumberType()))
                .dryRun(LineSupport.dryRun(request.getDryRun()))
                .build();
        return R.data(selected.reserveNumber(command));
    }

    @Operation(summary = "释放号码（预留）", description = "默认干跑；真实释放前必须先解除本地 DID、路由、外呼任务引用")
    @PostMapping("/numbers/release")
    public R<LineNumberResult> releaseNumber(@Valid @RequestBody LineNumberReleaseDTO request) {
        LineProvider selected = resolve(request.getProvider());
        LineNumberCommand command = LineNumberCommand.builder()
                .provider(selected.descriptor().getCode())
                .tenantCode(TenantScope.current())
                .number(LineSupport.trimToNull(request.getNumber()))
                .providerRef(LineSupport.trimToNull(request.getProviderRef()))
                .dryRun(LineSupport.dryRun(request.getDryRun()))
                .build();
        return R.data(selected.releaseNumber(command));
    }

    @Operation(summary = "用量/话单汇总（预留）", description = "只读查询，不触发开通；默认干跑，mock 返回模拟数据")
    @PostMapping("/usage")
    public R<LineUsageResult> usage(@Valid @RequestBody LineUsageDTO request) {
        LineProvider selected = resolve(request.getProvider());
        LineUsageCommand command = LineUsageCommand.builder()
                .provider(selected.descriptor().getCode())
                .tenantCode(TenantScope.current())
                .trunkId(request.getTrunkId())
                .beginTime(request.getBeginTime())
                .endTime(request.getEndTime())
                .dryRun(LineSupport.dryRun(request.getDryRun()))
                .build();
        return R.data(selected.usage(command));
    }

    private LineProvider resolve(String provider) {
        LineProvider selected = lineProviderRegistry.find(provider).orElse(null);
        JpowerAssert.notNull(selected, JpowerError.Business, "未知线路供应商：" + provider);
        return selected;
    }

    private LineProviderContext context(Long trunkId) {
        return LineProviderContext.builder()
                .tenantCode(TenantScope.current())
                .trunkId(trunkId)
                .build();
    }
}
