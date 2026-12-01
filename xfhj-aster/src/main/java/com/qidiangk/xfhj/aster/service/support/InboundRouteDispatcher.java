package com.qidiangk.xfhj.aster.service.support;

import com.qidiangk.xfhj.aster.constants.CallRouteTargetEnum;
import com.qidiangk.xfhj.aster.constants.FullBusyTypeEnum;
import com.qidiangk.xfhj.aster.constants.OverflowTypeEnum;
import com.qidiangk.xfhj.aster.dbs.dao.asterisk.QueuesDao;
import com.qidiangk.xfhj.aster.dbs.dao.ivr.CallRouteDao;
import com.qidiangk.xfhj.aster.dbs.dao.seat.CallSeatDao;
import com.qidiangk.xfhj.aster.dbs.dao.skill.CallSkillGroupDao;
import com.qidiangk.xfhj.aster.dbs.entity.route.CallRouteDO;
import com.qidiangk.xfhj.aster.dbs.entity.seat.CallSeatDO;
import com.qidiangk.xfhj.aster.dbs.entity.skill.CallSkillGroupDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.agi.fastagi.support.AgiSupport;
import com.qidiangk.xfhj.platform.dbs.support.Wrappers;
import com.qidiangk.xfhj.platform.util.Fc;

/**
 * 呼入号码路由分派。
 * <p>
 * Gate 1 落坐席、技能组、SIP、IVR 四类目标。IVR 目标把 {@code call_route.route_value}
 * 解析成 {@code ivr_call_route.id} 后交回 AgiHandler 执行流程；放音目标仍需要本地媒体路径，
 * 这里明确返回未就绪原因，不播放默认音、也不假装成功。
 *
 * @author 心飞
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InboundRouteDispatcher {

    private static final int DEFAULT_RING_SECONDS = 30;

    /**
     * 未接通状态集合：队列满、无坐席、排队超时、坐席全部掉线，都算"这通没接上"。
     * 判断用 QUEUESTATUS 而不是只看 ABANDONED，因为超时场景下 ABANDONED 有时不写入。
     */
    private static final java.util.Set<String> MISSED_QUEUE_STATUS = java.util.Set.of(
            "TIMEOUT", "FULL", "JOINEMPTY", "LEAVEEMPTY", "JOINUNAVAIL", "LEAVEUNAVAIL");

    private final CallSeatDao callSeatDao;
    private final CallSkillGroupDao callSkillGroupDao;
    private final QueuesDao queuesDao;
    private final CallRouteDao ivrRouteDao;
    private final PhysicalNameResolver physicalNameResolver;
    private final ServiceEvalService serviceEvalService;
    private final VoicePathResolver voicePathResolver;

    /**
     * @param handled 分派动作是否真正执行；未执行时由调用方挂断
     * @param action  dial / queue / none
     * @param target  分机、队列名或 SIP 地址
     * @param reason  稳定原因码，写入日志和通道变量
     */
    public record DispatchResult(boolean handled, String action, String target, String reason) {

        public static DispatchResult ok(String action, String target, String reason) {
            return new DispatchResult(true, action, target, reason);
        }

        public static DispatchResult fail(String action, String target, String reason) {
            return new DispatchResult(false, action, target, reason);
        }
    }

    public DispatchResult dispatch(AgiSupport support, CallRouteDO route) {
        if (route == null) {
            return DispatchResult.fail("none", null, "NO_ROUTE");
        }
        CallRouteTargetEnum target = route.getRouteType();
        if (target == null) {
            return DispatchResult.fail("none", null, "NO_TARGET_TYPE");
        }
        return switch (target) {
            case SEAT -> dialSeat(support, route);
            case SKILL_GROUP -> queue(support, route);
            case SIP -> dialSip(support, route);
            case VOICE -> DispatchResult.fail("none", route.getRouteValue(), "VOICE_NOT_READY");
            case IVR -> resolveIvr(route);
            case OUTBOUND -> DispatchResult.fail("none", route.getRouteValue(), "OUTBOUND_TARGET_ON_INBOUND");
        };
    }

    private DispatchResult resolveIvr(CallRouteDO route) {
        return resolveIvrTarget(route.getRouteValue());
    }

    /**
     * 把 IVR 目标值解析成 ivr_call_route.id。支持直接填数字 ID 或填 route_code。
     * 号码路由的 route_value 和技能组的 overflow_value 共用这一套解析，避免两处口径不一。
     * 只做解析和状态校验，真正执行流程由 AgiHandler 完成。
     */
    private DispatchResult resolveIvrTarget(String value) {
        if (Fc.isBlank(value)) {
            return DispatchResult.fail("ivr", null, "IVR_TARGET_INVALID");
        }
        com.qidiangk.xfhj.aster.dbs.entity.ivr.CallRouteDO ivrRoute = null;
        Long ivrId = parseId(value);
        if (ivrId != null) {
            ivrRoute = ivrRouteDao.getById(ivrId);
        } else {
            ivrRoute = ivrRouteDao.getOne(Wrappers.getQueryWrapper()
                    .eq(com.qidiangk.xfhj.aster.dbs.entity.ivr.CallRouteDO::getRouteCode, value.trim()));
        }
        if (ivrRoute == null) {
            return DispatchResult.fail("ivr", value, "IVR_ROUTE_NOT_FOUND");
        }
        if (!Boolean.TRUE.equals(ivrRoute.getStatus())) {
            return DispatchResult.fail("ivr", String.valueOf(ivrRoute.getId()), "IVR_ROUTE_DISABLED");
        }
        if (!Integer.valueOf(1).equals(ivrRoute.getProcess())) {
            return DispatchResult.fail("ivr", String.valueOf(ivrRoute.getId()), "IVR_ROUTE_NOT_INBOUND");
        }
        return DispatchResult.ok("ivr", String.valueOf(ivrRoute.getId()), "IVR_READY");
    }

    private DispatchResult dialSeat(AgiSupport support, CallRouteDO route) {
        Long seatId = parseId(route.getRouteValue());
        if (seatId == null) {
            return DispatchResult.fail("dial", route.getRouteValue(), "SEAT_TARGET_INVALID");
        }
        CallSeatDO seat = callSeatDao.getById(seatId);
        if (seat == null) {
            return DispatchResult.fail("dial", route.getRouteValue(), "SEAT_NOT_FOUND");
        }
        if (Boolean.FALSE.equals(seat.getEnabled())) {
            return DispatchResult.fail("dial", seat.getExtension(), "SEAT_DISABLED");
        }
        if (Fc.isBlank(seat.getExtension())) {
            return DispatchResult.fail("dial", null, "SEAT_NO_EXTENSION");
        }

        String endpointId = Fc.isBlank(seat.getEndpointId())
                ? physicalNameResolver.endpointId(seat.getExtension(), seat.getTenantCode())
                : seat.getEndpointId();

        String dialString = "PJSIP/" + endpointId + "," + DEFAULT_RING_SECONDS + ",t";
        int result = support.exec("dial", dialString);
        String dialStatusValue = support.getVariable("DIALSTATUS");
        String dialStatus = Fc.isBlank(dialStatusValue)
                ? "UNKNOWN" : dialStatusValue.trim().toUpperCase();
        log.info("呼入分派坐席：seatId={}, extension={}, endpoint={}, dialStatus={}, exec={}",
                seatId, seat.getExtension(), endpointId, dialStatus, result);
        if (result < 0) {
            return DispatchResult.fail("dial", endpointId, "DIAL_ERROR");
        }
        if ("ANSWER".equals(dialStatus)) {
            // 坐席接了电话，Dial 返回时客户通道已经回到 AGI 手里，正是播评价的时点
            serviceEvalService.evaluate(support, endpointId);
            return DispatchResult.ok("dial", endpointId, "DIAL_ANSWER");
        }
        return DispatchResult.fail("dial", endpointId, "DIAL_" + dialStatus);
    }

    private DispatchResult queue(AgiSupport support, CallRouteDO route) {
        Long groupId = parseId(route.getRouteValue());
        if (groupId == null) {
            return DispatchResult.fail("queue", route.getRouteValue(), "QUEUE_TARGET_INVALID");
        }
        CallSkillGroupDO group = callSkillGroupDao.getById(groupId);
        if (group == null) {
            return DispatchResult.fail("queue", route.getRouteValue(), "QUEUE_GROUP_NOT_FOUND");
        }
        if (Boolean.FALSE.equals(group.getEnabled())) {
            return DispatchResult.fail("queue", group.getQueueName(), "QUEUE_GROUP_DISABLED");
        }
        if (Fc.isBlank(group.getQueueName())) {
            return DispatchResult.fail("queue", null, "QUEUE_NAME_EMPTY");
        }
        String queueName = physicalNameResolver.queueName(group.getQueueName().trim(), group.getTenantCode());
        if (queuesDao.getById(queueName) == null) {
            return DispatchResult.fail("queue", queueName, "QUEUE_NOT_PROVISIONED");
        }

        // 转坐席提示音：进队列前播给客户听（"正在为您转接"这类），没配就不播，别硬塞默认音
        if (!Fc.isNull(group.getAgentVoice())) {
            try {
                support.playback(voicePathResolver.resolve(String.valueOf(group.getAgentVoice())));
            } catch (Exception e) {
                log.warn("转坐席提示音播放失败，直接进队列：queue={}, error={}", queueName, e.getMessage());
            }
        }

        // group.timeOut 是 queues.timeout（单个成员振铃秒数），不是 Queue() 的 caller 等待时长。
        // 这里把 Queue() 的 timeout 留空，排队等待使用 Asterisk 默认/队列配置，避免把 45 秒振铃误当 45 毫秒等待。
        int result = support.exec("queue", queueName, "cn");
        String queueStatus = Fc.isBlank(support.getVariable("QUEUESTATUS"))
                ? "UNKNOWN" : support.getVariable("QUEUESTATUS").trim().toUpperCase();
        String abandoned = support.getVariable("ABANDONED");
        log.info("呼入分派队列：groupId={}, queue={}, status={}, abandoned={}, exec={}",
                groupId, queueName, queueStatus, abandoned, result);

        if (result < 0) {
            return DispatchResult.fail("queue", queueName, "QUEUE_ERROR");
        }
        boolean missed = "TRUE".equalsIgnoreCase(abandoned) || MISSED_QUEUE_STATUS.contains(queueStatus);
        if (missed) {
            return handleMissed(support, group, queueName, queueStatus, abandoned);
        }
        // 走到这里说明客户被坐席接过（没放弃、没全忙、没空队列），队列返回后客户通道仍活着
        serviceEvalService.evaluate(support, queueName);
        return DispatchResult.ok("queue", queueName, "QUEUE_" + queueStatus);
    }

    /**
     * 队列没接上时的处理。技能组上的"全忙处理"决定走向：
     * <ul>
     *   <li>{@code QUEUE}(0，存量默认)：不做额外动作，交回上层按老行为挂机——存量 10 条技能组全配的 0，不能因为加功能改掉它们的表现；</li>
     *   <li>{@code OVERFLOW}(1)：按 {@code overflow_type} 转 IVR 或挂机；</li>
     *   <li>{@code HANGUP}(2)：直接挂机。</li>
     * </ul>
     * 客户自己挂断时通道已失，任何溢出都无从谈起，先判存活再谈策略。
     */
    private DispatchResult handleMissed(AgiSupport support, CallSkillGroupDO group,
                                        String queueName, String queueStatus, String abandoned) {
        if (support.isHangup()) {
            return DispatchResult.ok("queue", queueName, "QUEUE_CALLER_HANGUP");
        }
        String reason = "TRUE".equalsIgnoreCase(abandoned) ? "QUEUE_ABANDONED" : "QUEUE_" + queueStatus;
        FullBusyTypeEnum fullBusy = group.getFullBusyType() == null
                ? FullBusyTypeEnum.QUEUE : group.getFullBusyType();
        if (fullBusy != FullBusyTypeEnum.OVERFLOW) {
            return DispatchResult.fail("queue", queueName, reason);
        }
        OverflowTypeEnum overflow = group.getOverflowType() == null
                ? OverflowTypeEnum.HANGUP : group.getOverflowType();
        if (overflow != OverflowTypeEnum.IVR) {
            log.info("[溢出] 队列 {} 未接通（{}），按配置挂机", queueName, queueStatus);
            return DispatchResult.fail("queue", queueName, "OVERFLOW_HANGUP");
        }
        DispatchResult ivr = resolveIvrTarget(group.getOverflowValue());
        if (!ivr.handled()) {
            log.warn("[溢出] 队列 {} 想转 IVR，但溢出目标不可用：{}", queueName, ivr.reason());
            return DispatchResult.fail("queue", queueName, "OVERFLOW_IVR_" + ivr.reason());
        }
        log.info("[溢出] 队列 {} 未接通（{}），转 IVR 路由 {}", queueName, queueStatus, ivr.target());
        return DispatchResult.ok("ivr", ivr.target(), "OVERFLOW_IVR");
    }

    private DispatchResult dialSip(AgiSupport support, CallRouteDO route) {
        if (Fc.isBlank(route.getRouteValue())) {
            return DispatchResult.fail("dial", null, "SIP_TARGET_INVALID");
        }
        String value = route.getRouteValue().trim();
        String dialTarget = value.startsWith("PJSIP/") || value.startsWith("SIP/") ? value : "SIP/" + value;
        int result = support.exec("dial", dialTarget + "," + DEFAULT_RING_SECONDS + ",t");
        String dialStatusValue = support.getVariable("DIALSTATUS");
        String dialStatus = Fc.isBlank(dialStatusValue)
                ? "UNKNOWN" : dialStatusValue.trim().toUpperCase();
        log.info("呼入分派 SIP：target={}, dialStatus={}, exec={}", dialTarget, dialStatus, result);
        if (result < 0) {
            return DispatchResult.fail("dial", dialTarget, "SIP_DIAL_ERROR");
        }
        if ("ANSWER".equals(dialStatus)) {
            serviceEvalService.evaluate(support, dialTarget);
            return DispatchResult.ok("dial", dialTarget, "SIP_DIAL_ANSWER");
        }
        return DispatchResult.fail("dial", dialTarget, "SIP_DIAL_" + dialStatus);
    }

    private Long parseId(String value) {
        if (Fc.isBlank(value)) {
            return null;
        }
        try {
            long id = Long.parseLong(value.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
