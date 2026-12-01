package com.qidiangk.xfhj.aster.service.impl;

import com.qidiangk.xfhj.aster.dbs.dao.platform.PlatformTenantDao;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformAuditVO;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformTenantQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.platform.PlatformTenantVO;
import com.qidiangk.xfhj.aster.service.IPlatformTenantService;
import com.qidiangk.xfhj.common.constants.CacheNames;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ValueOperations;
import com.qidiangk.xfhj.platform.auth.dto.UserInfo;
import com.qidiangk.xfhj.platform.auth.utils.JwtUtil;
import com.qidiangk.xfhj.platform.auth.utils.ShieldUtil;
import com.qidiangk.xfhj.platform.dbs.tenant.TenantConstant;
import com.qidiangk.xfhj.platform.exception.JpowerException;
import com.qidiangk.xfhj.platform.redis.cache.RedisService;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 平台租户服务：平台权限、默认租户保护、跨租户作用域令牌。
 *
 * <p>进入租户会签发一个把根角色剥掉的短期令牌，这是平台账号唯一能切到业务租户的通道。
 * 一旦 {@code roleIds} 没清干净或 TTL 失去约束，平台根权限就会跟着令牌进业务租户。</p>
 */
@ExtendWith(MockitoExtension.class)
class PlatformTenantServiceImplTest {

    private static final String DEFAULT_TENANT = TenantConstant.DEFAULT_TENANT_CODE;

    @Mock
    private PlatformTenantDao platformTenantDao;
    @Mock
    private RedisService redisService;

    private PlatformTenantServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PlatformTenantServiceImpl(platformTenantDao, redisService);
    }

    @Test
    void platformApisRejectNonRootUser() {
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(false);

            JpowerException exception = assertThrows(JpowerException.class,
                    () -> service.page(new PlatformTenantQueryVO()));

            assertEquals("权限异常:仅平台管理员可操作租户后台", exception.getMessage());
        }
    }

    @Test
    void detailRejectsMalformedCode() {
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(true);

            JpowerException exception = assertThrows(JpowerException.class, () -> service.detail("12345"));

            assertEquals("参数错误:租户编码必须是 6 位数字", exception.getMessage());
            verify(platformTenantDao, never()).getByCode(any());
        }
    }

    @Test
    void detailReportsMissingTenant() {
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(true);
            when(platformTenantDao.getByCode("000001")).thenReturn(null);

            JpowerException exception = assertThrows(JpowerException.class, () -> service.detail("000001"));

            assertEquals("未找到:租户不存在", exception.getMessage());
        }
    }

    /** 默认租户停用会让整个平台登录不了，必须硬拦 */
    @Test
    void changeStatusRefusesToDisableDefaultTenant() {
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(true);
            when(platformTenantDao.getByCode(DEFAULT_TENANT)).thenReturn(tenant(DEFAULT_TENANT, 1));

            JpowerException exception = assertThrows(JpowerException.class,
                    () -> service.changeStatus(DEFAULT_TENANT, false, "测试"));

            assertEquals("平台默认租户不能停用", exception.getMessage());
            verify(platformTenantDao, never()).updateStatus(any(), eq(false), any());
        }
    }

    /*
     * changeStatus / updateQuota 的成功路径会调 CacheUtil.clear，而 CacheUtil 的静态块要从
     * Spring 容器取 CacheManager，单测环境类初始化就失败（Mockito 也无法 instrument 它）。
     * 这两条成功路径只能在集成环境验证，这里只覆盖它们抛错前的约束分支。
     */

    @Test
    void updateQuotaRejectsAccountNumberBelowMinusOne() {
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(true);
            when(platformTenantDao.getByCode("000001")).thenReturn(tenant("000001", 1));

            JpowerException exception = assertThrows(JpowerException.class,
                    () -> service.updateQuota("000001", -2, null, "调整"));

            assertEquals("参数错误:账号额度不能小于 -1", exception.getMessage());
            verify(platformTenantDao, never()).updateQuota(any(), any(), any(), any());
        }
    }

    @Test
    void enterRequiresReason() {
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(true);

            // 空白串在 hasLength 口径下算有长度，只有空串才会被拦下；拦截发生在查库之前
            JpowerException exception = assertThrows(JpowerException.class,
                    () -> service.enter("000001", "", 30));

            assertEquals("参数错误:进入租户必须填写原因", exception.getMessage());
        }
    }

    @Test
    void enterRejectsDisabledTenant() {
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(true);
            when(platformTenantDao.getByCode("000001")).thenReturn(tenant("000001", 0));

            JpowerException exception = assertThrows(JpowerException.class,
                    () -> service.enter("000001", "排查", 30));

            assertEquals("租户已停用，不能进入", exception.getMessage());
        }
    }

    @Test
    void enterRejectsOutOfRangeMinutes() {
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(true);
            shield.when(ShieldUtil::getUser).thenReturn(user());
            when(platformTenantDao.getByCode("000001")).thenReturn(tenant("000001", 1));

            JpowerException exception = assertThrows(JpowerException.class,
                    () -> service.enter("000001", "排查", 1));

            assertEquals("参数错误:作用域令牌有效期只能在 5 到 120 分钟之间", exception.getMessage());
        }
    }

    /**
     * 作用域令牌的三条硬口径：根角色被剥离、TTL 受控、租户范围写进会话缓存。
     * 少了任何一条，平台账号都能拿着令牌在业务租户里继续行使根权限。
     */
    @Test
    void enterStripsRootRoleAndWritesScopedSession() {
        ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
        try (MockedStatic<ShieldUtil> shield = Mockito.mockStatic(ShieldUtil.class);
             MockedStatic<JwtUtil> jwt = Mockito.mockStatic(JwtUtil.class)) {
            shield.when(ShieldUtil::isRoot).thenReturn(true);
            shield.when(ShieldUtil::getUser).thenReturn(user());
            shield.when(ShieldUtil::getUserIdThrow).thenReturn(10L);
            shield.when(ShieldUtil::getLoginId).thenReturn("admin");
            jwt.when(() -> JwtUtil.createJwt(any(Map.class), anyLong())).thenReturn("scoped-token");
            when(redisService.valueOps()).thenReturn(valueOps);
            when(platformTenantDao.getByCode("000001")).thenReturn(tenant("000001", 1));

            IPlatformTenantService.EnterResult result = service.enter("000001", "排查", 30);

            assertEquals("scoped-token", result.accessToken());
            assertEquals(30 * 60L, result.expiresIn());
            assertEquals("000001", result.tenantCode());
            assertEquals("admin", result.operator());

            ArgumentCaptor<Map<String, Object>> claims = ArgumentCaptor.forClass(Map.class);
            jwt.verify(() -> JwtUtil.createJwt(claims.capture(), eq(30 * 60L)));
            assertEquals("000001", claims.getValue().get("tenantCode"));
            assertEquals(Collections.emptyList(), claims.getValue().get("roleIds"));

            verify(valueOps).set(eq(CacheNames.TOKEN_URL_KEY + "scoped-token"), eq(List.of("/**")),
                    eq(30 * 60L), eq(TimeUnit.SECONDS));
            verify(valueOps).set(eq(CacheNames.TOKEN_USER_KEY + "10:scoped-token"),
                    argThat(session -> "000001".equals(((Map<?, ?>) session).get("tenantScope"))),
                    eq(30 * 60L), eq(TimeUnit.SECONDS));

            // 进入租户必须留审计，且审计里只落令牌指纹不落明文令牌
            ArgumentCaptor<PlatformAuditVO> audit = ArgumentCaptor.forClass(PlatformAuditVO.class);
            verify(platformTenantDao).insertAudit(audit.capture());
            assertEquals("ENTER_TENANT", audit.getValue().getAction());
            assertEquals("000001", audit.getValue().getTargetTenant());
            assertEquals(16, audit.getValue().getTokenFingerprint().length());
        }
    }

    // ---------------- helpers ----------------

    private static PlatformTenantVO tenant(String code, int enabled) {
        PlatformTenantVO tenant = new PlatformTenantVO();
        tenant.setTenantCode(code);
        tenant.setEnabled(enabled);
        return tenant;
    }

    private static UserInfo user() {
        UserInfo user = new UserInfo();
        user.setUserId(10L);
        user.setLoginId("admin");
        user.setUserName("平台管理员");
        user.setNickName("平台管理员");
        user.setClientCode("web");
        return user;
    }
}
