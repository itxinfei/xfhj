package com.qidiangk.xfhj.aster.listener;

import com.mybatisflex.core.tenant.TenantManager;
import com.qidiangk.xfhj.aster.constants.SeatStatusEnum;
import com.qidiangk.xfhj.aster.dbs.dao.asterisk.ContactsDao;
import com.qidiangk.xfhj.aster.dbs.dao.seat.CallSeatDao;
import com.qidiangk.xfhj.aster.dbs.entity.asterisk.ContactsDO;
import com.qidiangk.xfhj.aster.dbs.entity.seat.CallSeatDO;
import com.qidiangk.xfhj.aster.service.support.SeatQueueAvailability;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.asteriskjava.manager.event.ContactStatusEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiEvent;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiListener;
import com.qidiangk.xfhj.platform.dbs.support.Wrappers;
import com.qidiangk.xfhj.platform.util.Fc;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 坐席分机注册状态同步。
 *
 * <p>解决的问题：坐席状态（{@code call_seat.status}）是"人签到没签到"，分机注册是"话机在线不在线"，
 * 两者原本互不相干。设备掉线后坐席会一直停在空闲/小休，形成"僵尸在线"，
 * 队列仍往一个打不通的分机派单。</p>
 *
 * <p>处理策略：
 * <ul>
 *     <li>订阅 AMI {@code ContactStatus} 事件，话机注销（Removed）时把对应坐席置离线；</li>
 *     <li>启动时做一次对账，清掉上次进程留下的僵尸在线；</li>
 *     <li>通话中（BUSY）一律不动，避免把人正在打的电话挂掉；</li>
 *     <li>没有分机（手机坐席、网页坐席）的坐席不参与，避免误伤。</li>
 * </ul>
 * 开关 {@code call.seat.unregister-auto-offline}，默认开启，要人工管控时置 false。</p>
 *
 * @author 心飞
 */
@Slf4j
@Order(40)
@Component
@RequiredArgsConstructor
@AmiListener({ContactStatusEvent.class})
public class SeatRegistrationListener {

    /** 话机注销：Asterisk pjsip 的 ContactStatus 事件在注册过期/客户端主动注销时发 Removed */
    private static final String STATUS_REMOVED = ContactStatusEvent.STATUS_REMOVED;
    /** 话机不可达：OPTIONS 探测失败，可能只是瞬时抖动，只记日志不置离线 */
    private static final String STATUS_UNREACHABLE = ContactStatusEvent.STATUS_UNREACHABLE;

    private final CallSeatDao callSeatDao;
    private final ContactsDao contactsDao;
    private final SeatQueueAvailability seatQueueAvailability;

    @Value("${call.seat.unregister-auto-offline:true}")
    private boolean autoOffline;

    @AmiEvent(ContactStatusEvent.class)
    public void onContactStatus(ContactStatusEvent event) {
        if (Fc.isBlank(event.getEndpointName())) {
            return;
        }
        log.info("[SeatRegistration] ContactStatus endpoint={}, status={}, uri={}, userAgent={}",
                event.getEndpointName(), event.getContactStatus(), event.getUri(), event.getUserAgent());
        if (!autoOffline) {
            return;
        }
        if (STATUS_REMOVED.equalsIgnoreCase(event.getContactStatus())) {
            offline(event.getEndpointName(), "话机已注销（Removed）");
        } else if (STATUS_UNREACHABLE.equalsIgnoreCase(event.getContactStatus())) {
            log.warn("[SeatRegistration] 分机 {} 暂不可达（Unreachable），等待下一次注册刷新，不置离线",
                    event.getEndpointName());
        }
    }

    /**
     * 启动对账：库里是"在线"但 ps_contacts 里没有有效注册的坐席，一律置离线。
     * 这一条专门清理进程重启、端手动退出后残留的僵尸在线。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void reconcileOnStartup() {
        if (!autoOffline) {
            log.info("[SeatRegistration] 自动离线开关关闭，跳过启动对账");
            return;
        }
        try {
            List<CallSeatDO> onlineSeats = TenantManager.withoutTenantCondition(() -> callSeatDao.list(
                    Wrappers.getQueryWrapper().ne(CallSeatDO::getStatus, SeatStatusEnum.OFFLINE.getValue())));
            if (onlineSeats == null || onlineSeats.isEmpty()) {
                return;
            }
            long nowSeconds = System.currentTimeMillis() / 1000;
            Map<String, ContactsDO> alive = contactsDao.list(Wrappers.getQueryWrapper()
                            .gt(ContactsDO::getExpirationTime, nowSeconds))
                    .stream()
                    .filter(contact -> Fc.isNotBlank(contact.getEndpoint()))
                    .collect(Collectors.toMap(ContactsDO::getEndpoint, contact -> contact, (a, b) -> a));

            int cleared = 0;
            for (CallSeatDO seat : onlineSeats) {
                if (seat.getStatus() == SeatStatusEnum.BUSY) {
                    continue;
                }
                // 没有绑定分机的坐席（手机坐席/网页坐席）没有注册概念，跳过
                if (Fc.isBlank(seat.getEndpointId())) {
                    continue;
                }
                if (alive.containsKey(seat.getEndpointId())) {
                    continue;
                }
                seat.setStatus(SeatStatusEnum.OFFLINE);
                TenantManager.withoutTenantCondition(() -> callSeatDao.updateById(seat));
                // 置离线同时退出队列派单，不然队列还会往一个打不通的分机振铃
                seatQueueAvailability.sync(seat);
                cleared++;
                log.warn("[SeatRegistration] 启动对账：坐席 {}（分机 {}）无有效注册，已置离线",
                        seat.getSeatNo(), seat.getExtension());
            }
            if (cleared > 0) {
                log.warn("[SeatRegistration] 启动对账完成，共置离线 {} 个坐席", cleared);
            }
        } catch (Exception exception) {
            // 对账失败不能阻断启动，只记录
            log.error("[SeatRegistration] 启动对账失败", exception);
        }
    }

    private void offline(String endpointId, String reason) {
        try {
            List<CallSeatDO> seats = TenantManager.withoutTenantCondition(() -> callSeatDao.list(
                    Wrappers.getQueryWrapper().eq(CallSeatDO::getEndpointId, endpointId)));
            if (seats == null || seats.isEmpty()) {
                return;
            }
            for (CallSeatDO seat : seats) {
                if (seat.getStatus() == null || seat.getStatus() == SeatStatusEnum.OFFLINE) {
                    continue;
                }
                if (seat.getStatus() == SeatStatusEnum.BUSY) {
                    log.warn("[SeatRegistration] 坐席 {} 正在通话，注册丢失不强制置离线", seat.getSeatNo());
                    continue;
                }
                seat.setStatus(SeatStatusEnum.OFFLINE);
                TenantManager.withoutTenantCondition(() -> callSeatDao.updateById(seat));
                seatQueueAvailability.sync(seat);
                log.warn("[SeatRegistration] 坐席 {}（分机 {}）自动置离线：{}",
                        seat.getSeatNo(), seat.getExtension(), reason);
            }
        } catch (Exception exception) {
            log.error("[SeatRegistration] 处理 {} 注销事件失败", endpointId, exception);
        }
    }
}
