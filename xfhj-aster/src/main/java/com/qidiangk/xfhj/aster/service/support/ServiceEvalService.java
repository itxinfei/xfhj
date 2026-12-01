package com.qidiangk.xfhj.aster.service.support;

import com.mybatisflex.core.tenant.TenantManager;
import com.qidiangk.xfhj.aster.dbs.dao.eval.ServiceEvalRecordDao;
import com.qidiangk.xfhj.aster.dbs.dao.eval.ServiceEvalSettingDao;
import com.qidiangk.xfhj.aster.dbs.entity.eval.ServiceEvalRecordDO;
import com.qidiangk.xfhj.aster.dbs.entity.eval.ServiceEvalSettingDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.agi.fastagi.support.AgiSupport;
import com.qidiangk.xfhj.platform.util.Fc;

/**
 * 通话结束后的服务评价。
 *
 * <p>位置很重要：必须挂在客户通道还活着、坐席已经挂断的那一刻（Dial/Queue 返回之后）。
 * 挂早了会把评价播到坐席耳朵里，挂晚了通道已断，客户什么也听不到。</p>
 *
 * <p>四条硬约束：</p>
 * <ul>
 *     <li>提示音未配置就直接跳过——没有提示音时客户不会按键，收键等于白等；</li>
 *     <li>任何异常都吞掉只打日志。这里已在通话末尾，抛异常会让整通电话的收尾逻辑断掉；</li>
 *     <li>客户已挂机立刻退出，不播不录不写库；</li>
 *     <li>原始键位必须落库。客户按 0 或 9 属于乱按，也照存，不然以后没法解释"为什么这条记录没有分值"。</li>
 * </ul>
 *
 * @author 心飞
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ServiceEvalService {

    /** 关闭评价 */
    public static final int MODE_OFF = 3;
    /** 五分制：1-5 直接对应分值 */
    public static final int MODE_FIVE = 1;
    /** 两键制：1 满意、2 不满意 */
    public static final int MODE_TWO = 2;

    private static final int DEFAULT_MODE = MODE_FIVE;
    private static final int DEFAULT_REPEAT = 1;
    private static final String DEFAULT_TENANT = "000000";
    private static final String MAX_DIGITS = "1";
    private static final int CHANNEL_KEY = 1;
    /** 2 分及以下算低分，两键制的不满意归一化后就是 1 分 */
    private static final int LOW_SCORE = 2;

    private final ServiceEvalSettingDao settingDao;
    private final ServiceEvalRecordDao recordDao;
    private final CallTicketService callTicketService;

    /**
     * 播评价提示并收一位键，结果落库。调用点必须在客户通道仍存活时。
     *
     * @param support   当前 AGI 上下文
     * @param extension 接听分机或队列名，仅作留痕，可为空
     */
    public void evaluate(AgiSupport support, String extension) {
        try {
            if (support.isHangup()) {
                return;
            }
            String tenantCode = currentTenant();
            ServiceEvalSettingDO setting = settingDao.getEnabled(tenantCode);
            if (setting == null) {
                log.debug("[评价] 租户 {} 未配置评价，跳过", tenantCode);
                return;
            }
            int mode = Fc.isNull(setting.getMode()) ? DEFAULT_MODE : setting.getMode();
            if (mode == MODE_OFF) {
                return;
            }
            if (Fc.isBlank(setting.getPromptFile())) {
                // 提示音没落地就不收键：客户不知道要按什么键，收上来的是噪声
                log.info("[评价] 租户 {} 已开启评价但没有配置提示音，跳过收键", tenantCode);
                return;
            }
            String rawKey = collectKey(support, setting);
            int score = toScore(mode, rawKey);
            boolean evaluated = score > 0;
            save(support, extension, mode, rawKey, evaluated ? score : null, evaluated, tenantCode);
            // 低分自动建单默认关：开了才会落单，避免每次都冒工单
            if (evaluated && score <= LOW_SCORE && autoTicketEnabled(setting)) {
                callTicketService.createFromEval(support.getUniqueId(), support.getPhone(), score);
            }
            log.info("[评价] 通话={} 分机={} 模式={} 原键={} 分值={} 已评价={}",
                    support.getUniqueId(), extension, mode, rawKey, score, evaluated);
        } catch (Exception e) {
            log.warn("[评价] 评价流程异常，已忽略, channel={}==>>{}", safeName(support), e.getMessage());
        }
    }

    /**
     * 收键。超时后按配置重播，仍无按键则返回 null（记未评价）。
     * 客户中途挂机立刻退出，不再重播。
     */
    private String collectKey(AgiSupport support, ServiceEvalSettingDO setting) {
        int repeat = Fc.isNull(setting.getRepeatTimes()) ? DEFAULT_REPEAT : Math.max(0, setting.getRepeatTimes());
        for (int i = 0; i <= repeat; i++) {
            if (support.isHangup()) {
                return null;
            }
            String key = support.received(setting.getPromptFile(), MAX_DIGITS);
            if (Fc.isNotBlank(key)) {
                return key.trim();
            }
        }
        return null;
    }

    /**
     * 把原始键归一化到 1-5。
     * 五分制按原值；两键制满意记 5、不满意记 1，保证两种模式的均分在同一个量纲上。
     */
    private int toScore(int mode, String rawKey) {
        if (Fc.isBlank(rawKey)) {
            return 0;
        }
        String key = rawKey.trim();
        if (mode == MODE_TWO) {
            return switch (key) {
                case "1" -> 5;
                case "2" -> 1;
                default -> 0;
            };
        }
        if (key.length() != 1 || !Character.isDigit(key.charAt(0))) {
            return 0;
        }
        int value = key.charAt(0) - '0';
        return value >= 1 && value <= 5 ? value : 0;
    }

    private void save(AgiSupport support, String extension, int mode, String rawKey,
                      Integer score, boolean evaluated, String tenantCode) {
        ServiceEvalRecordDO record = new ServiceEvalRecordDO();
        record.setCallId(support.getUniqueId());
        record.setPhone(support.getPhone());
        record.setExtension(extension);
        record.setMode(mode);
        record.setRawKey(rawKey);
        record.setScore(score);
        record.setEvaluated(evaluated);
        record.setChannelType(CHANNEL_KEY);
        record.setTenantCode(tenantCode);
        recordDao.save(record);
    }

    private boolean autoTicketEnabled(ServiceEvalSettingDO setting) {
        Integer flag = setting.getAutoTicketOnLow();
        return flag != null && flag == 1;
    }

    /**
     * 取 AGI 线程当前的租户编码。呼入流程在 {@code TenantBroker.runAs} 里执行，
     * 租户已绑定在 mybatis-flex 的租户上下文里；取不到就按默认租户记账，不让整条评价丢失。
     */
    private String currentTenant() {
        try {
            Object[] ids = TenantManager.getTenantIds();
            if (ids != null && ids.length > 0 && ids[0] != null && Fc.isNotBlank(ids[0].toString())) {
                return ids[0].toString();
            }
        } catch (Exception e) {
            log.debug("[评价] 读取租户上下文失败, 按默认租户处理: {}", e.getMessage());
        }
        return DEFAULT_TENANT;
    }

    private String safeName(AgiSupport support) {
        try {
            return support.getName();
        } catch (Exception e) {
            return "";
        }
    }
}
