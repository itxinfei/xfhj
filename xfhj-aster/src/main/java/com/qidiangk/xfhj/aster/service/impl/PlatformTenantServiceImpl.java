package com.qidiangk.xfhj.aster.service.impl;

import cn.hutool.crypto.digest.DigestUtil;
import com.qidiangk.xfhj.aster.dbs.dao.platform.PlatformTenantDao;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformAuditQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformAuditVO;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformTenantQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformTenantVO;
import com.qidiangk.xfhj.aster.service.IPlatformTenantService;
import com.qidiangk.xfhj.aster.service.support.TenantScope;
import com.qidiangk.xfhj.common.constants.CacheNames;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.qidiangk.xfhj.platform.auth.dto.UserInfo;
import com.qidiangk.xfhj.platform.auth.utils.JwtUtil;
import com.qidiangk.xfhj.platform.auth.utils.ShieldUtil;
import com.qidiangk.xfhj.platform.dbs.tenant.TenantConstant;
import com.qidiangk.xfhj.platform.dbs.tenant.TenantContextHolder;
import com.qidiangk.xfhj.platform.exception.JpowerError;
import com.qidiangk.xfhj.platform.exception.JpowerAssert;
import com.qidiangk.xfhj.platform.redis.cache.CacheUtil;
import com.qidiangk.xfhj.platform.redis.cache.RedisService;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.util.Fc;

import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static com.qidiangk.xfhj.platform.auth.utils.constant.RoleConstant.ROOT_ID;

/**
 * 平台租户服务。
 *
 * <p>平台接口只允许平台根角色调用；跨租户读取通过显式 SQL，进入租户必须签发短期作用域令牌，
 * 不能靠改请求头或请求体切租户。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformTenantServiceImpl implements IPlatformTenantService {

    private static final Pattern TENANT_CODE = Pattern.compile("[0-9]{6}");
    private static final int DEFAULT_ENTER_MINUTES = 30;
    private static final int MIN_ENTER_MINUTES = 5;
    private static final int MAX_ENTER_MINUTES = 120;

    private final PlatformTenantDao platformTenantDao;
    private final RedisService redisService;

    @Override
    public Pg<PlatformTenantVO> page(PlatformTenantQueryVO query) {
        requirePlatform();
        return platformTenantDao.page(query);
    }

    @Override
    public PlatformTenantVO detail(String tenantCode) {
        requirePlatform();
        validateCode(tenantCode);
        PlatformTenantVO tenant = platformTenantDao.getByCode(tenantCode);
        JpowerAssert.notNull(tenant, JpowerError.NotFind, "租户不存在");
        return tenant;
    }

    @Override
    public PlatformTenantVO current() {
        String tenantCode = TenantScope.current();
        PlatformTenantVO tenant = platformTenantDao.getByCode(tenantCode);
        JpowerAssert.notNull(tenant, JpowerError.NotFind, "当前租户不存在");
        tenant.setPlatform(ShieldUtil.isRoot());
        tenant.setSource("TOKEN");
        return tenant;
    }

    @Override
    public boolean changeStatus(String tenantCode, boolean enabled, String reason) {
        requirePlatform();
        validateCode(tenantCode);
        PlatformTenantVO tenant = platformTenantDao.getByCode(tenantCode);
        JpowerAssert.notNull(tenant, JpowerError.NotFind, "租户不存在");
        if (!enabled) {
            JpowerAssert.notTrue(Objects.equals(TenantConstant.DEFAULT_TENANT_CODE, tenantCode),
                    JpowerError.Business, "平台默认租户不能停用");
        }
        JpowerAssert.isTrue(platformTenantDao.updateStatus(tenantCode, enabled,
                ShieldUtil.getUserIdThrow()) > 0, JpowerError.Business, "租户状态未变化");
        CacheUtil.clear(CacheNames.TENANT_KEY);
        // 停用期间登录会缓存空权限，重新启用时必须清掉，否则新登录仍是 403
        CacheUtil.clear(CacheNames.FUNCTION_KEY);
        CacheUtil.clear(CacheNames.DATASCOPE_KEY);
        audit(enabled ? "ENABLE_TENANT" : "DISABLE_TENANT",
                tenantCode, reason, "enabled=" + enabled, null, null);
        log.info("平台租户状态变更：tenant={}, enabled={}, operator={}", tenantCode, enabled, ShieldUtil.getLoginId());
        return true;
    }

    @Override
    public boolean updateQuota(String tenantCode, Integer accountNumber, Date expireTime, String reason) {
        requirePlatform();
        validateCode(tenantCode);
        PlatformTenantVO tenant = platformTenantDao.getByCode(tenantCode);
        JpowerAssert.notNull(tenant, JpowerError.NotFind, "租户不存在");
        if (accountNumber != null) {
            JpowerAssert.isTrue(accountNumber >= -1, JpowerError.Arg, "账号额度不能小于 -1");
        }
        Integer targetAccounts = accountNumber == null ? tenant.getAccountNumber() : accountNumber;
        Date targetExpire = expireTime == null ? tenant.getExpireTime() : expireTime;
        JpowerAssert.isTrue(platformTenantDao.updateQuota(tenantCode, accountNumber, expireTime,
                ShieldUtil.getUserIdThrow()) > 0, JpowerError.Business, "租户配额未变化");
        CacheUtil.clear(CacheNames.TENANT_KEY);
        audit("UPDATE_QUOTA", tenantCode, reason,
                "accountNumber=" + targetAccounts + ", expireTime=" + targetExpire, null, null);
        log.info("平台租户配额变更：tenant={}, accountNumber={}, expireTime={}, operator={}",
                tenantCode, targetAccounts, targetExpire, ShieldUtil.getLoginId());
        return true;
    }

    @Override
    public EnterResult enter(String tenantCode, String reason, Integer minutes) {
        requirePlatform();
        validateCode(tenantCode);
        JpowerAssert.notEmpty(reason, JpowerError.Arg, "进入租户必须填写原因");
        PlatformTenantVO tenant = platformTenantDao.getByCode(tenantCode);
        JpowerAssert.notNull(tenant, JpowerError.NotFind, "租户不存在");
        JpowerAssert.isTrue(tenant.getEnabled() != null && tenant.getEnabled() == 1,
                JpowerError.Business, "租户已停用，不能进入");

        UserInfo user = ShieldUtil.getUser();
        JpowerAssert.notNull(user, JpowerError.Auth, "当前登录用户不存在");
        JpowerAssert.notNull(user.getUserId(), JpowerError.Auth, "当前登录用户缺少用户ID");

        int ttlMinutes = minutes == null ? DEFAULT_ENTER_MINUTES : minutes;
        JpowerAssert.isTrue(ttlMinutes >= MIN_ENTER_MINUTES && ttlMinutes <= MAX_ENTER_MINUTES,
                JpowerError.Arg, "作用域令牌有效期只能在 5 到 120 分钟之间");
        long ttlSeconds = ttlMinutes * 60L;

        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("id", user.getUserId());
        claims.put("loginId", user.getLoginId());
        claims.put("userName", user.getUserName());
        claims.put("nickName", user.getNickName());
        claims.put("tenantCode", tenantCode);
        // 去掉根角色，保证进入租户后走正常租户插件，而不是平台全局跳过。
        claims.put("roleIds", Collections.emptyList());
        claims.put("userType", user.getUserType());
        claims.put("orgId", user.getOrgId());
        claims.put("clientCode", user.getClientCode());
        claims.put("telephone", user.getTelephone());
        claims.put("email", user.getEmail());
        claims.put("activationStatus", Boolean.TRUE);

        String token = JwtUtil.createJwt(claims, ttlSeconds);
        redisService.valueOps().set(CacheNames.TOKEN_URL_KEY + token,
                List.of("/**"), ttlSeconds, TimeUnit.SECONDS);
        redisService.valueOps().set(CacheNames.TOKEN_DATA_SCOPE_KEY + token,
                Collections.emptyMap(), ttlSeconds, TimeUnit.SECONDS);
        redisService.valueOps().set(CacheNames.TOKEN_USER_KEY + user.getUserId() + ":" + token,
                Map.of("client", Fc.toStr(user.getClientCode(), "web"),
                        "ip", currentIp(),
                        "date", new Date(),
                        "tenantScope", tenantCode),
                ttlSeconds, TimeUnit.SECONDS);

        Date expireAt = new Date(System.currentTimeMillis() + ttlSeconds * 1000);
        audit("ENTER_TENANT", tenantCode, reason,
                "scopeMinutes=" + ttlMinutes + ", targetEnabled=" + tenant.getEnabled(),
                DigestUtil.sha256Hex(token).substring(0, 16), expireAt);
        log.info("平台进入租户：target={}, operator={}, minutes={}", tenantCode, user.getLoginId(), ttlMinutes);
        return new EnterResult(token, "jpower", ttlSeconds, tenantCode,
                user.getLoginId(), reason, expireAt);
    }

    @Override
    public Pg<PlatformAuditVO> auditPage(PlatformAuditQueryVO query) {
        requirePlatform();
        return platformTenantDao.pageAudit(query);
    }

    private void requirePlatform() {
        JpowerAssert.isTrue(ShieldUtil.isRoot(), JpowerError.Auth, "仅平台管理员可操作租户后台");
    }

    private void validateCode(String tenantCode) {
        JpowerAssert.isTrue(Fc.isNotBlank(tenantCode) && TENANT_CODE.matcher(tenantCode.trim()).matches(),
                JpowerError.Arg, "租户编码必须是 6 位数字");
    }

    private void audit(String action, String targetTenant, String reason, String detail,
                       String tokenFingerprint, Date expireTime) {
        String sourceTenant = Fc.toStr(TenantContextHolder.getTenantCode(), TenantConstant.DEFAULT_TENANT_CODE);
        PlatformAuditVO audit = new PlatformAuditVO();
        audit.setId(Fc.randomSnowFlakeId());
        audit.setOperatorId(ShieldUtil.getUserIdThrow());
        audit.setOperatorLogin(Fc.toStr(ShieldUtil.getLoginId(), "unknown"));
        audit.setSourceTenant(sourceTenant);
        audit.setTargetTenant(targetTenant);
        audit.setAction(action);
        audit.setReason(truncate(reason, 255));
        audit.setDetail(truncate(detail, 500));
        audit.setTokenFingerprint(tokenFingerprint);
        audit.setExpireTime(expireTime);
        platformTenantDao.insertAudit(audit);
    }

    private String currentIp() {
        try {
            return Fc.toStr(com.qidiangk.xfhj.platform.util.WebUtil.getIp(), "127.0.0.1");
        } catch (Exception ignored) {
            return "127.0.0.1";
        }
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
