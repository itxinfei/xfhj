package com.qidiangk.xfhj.aster.listener;

import com.mybatisflex.core.tenant.TenantManager;
import com.qidiangk.xfhj.aster.constants.SeatStatusEnum;
import com.qidiangk.xfhj.aster.dbs.dao.seat.CallSeatDao;
import com.qidiangk.xfhj.aster.dbs.entity.seat.CallSeatDO;
import com.qidiangk.xfhj.aster.service.support.SeatQueueAvailability;
import com.qidiangk.xfhj.aster.utils.AsteriskChannelName;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.asteriskjava.manager.ManagerConnection;
import org.asteriskjava.manager.ManagerConnectionState;
import org.asteriskjava.manager.action.CommandAction;
import org.asteriskjava.manager.event.BridgeEvent;
import org.asteriskjava.manager.event.HangupEvent;
import org.asteriskjava.manager.response.ManagerResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiEvent;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiListener;
import com.qidiangk.xfhj.platform.dbs.support.Wrappers;
import com.qidiangk.xfhj.platform.util.Fc;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 坐席通话状态同步（BUSY / AFTER_CALL）。
 *
 * <p>解决的问题：坐席状态原来只有 离线 / 空闲 / 小休 三态，通话中后台仍显示"空闲"，
 * 看板和班长看到的在岗人数是假的，后续按状态挑人的派单也没法做——一个正在通话的坐席
 * 会被当成可接单。</p>
 *
 * <p>处理策略：
 * <ul>
 *     <li>每 {@code call.seat.channel-scan-ms} 毫秒读一次 {@code core show channels concise}，
 *         坐席端点有通道处于 Up 即置"通话中"；Up 消失后置"话后处理"；</li>
 *     <li>话后处理超过 {@code call.seat.acw-seconds} 秒自动回空闲（默认 30 秒，配 0 表示不自动回收，靠坐席手动恢复）；</li>
 *     <li>没签入的坐席（离线）不参与，避免把散打的话机状态写进系统；</li>
 *     <li>{@code Bridge} / {@code Hangup} 事件的处理方法保留，事件能到就实时置态，到不了由上面的扫描兜底。</li>
 * </ul>
 * 会议（ConfBridge）里的坐席通道同样是 Up，会被记为通话中。</p>
 *
 * @author 心飞
 */
@Slf4j
@Order(45)
@Component
@RequiredArgsConstructor
@AmiListener({BridgeEvent.class, HangupEvent.class})
public class SeatStatusSyncListener {

    private final CallSeatDao callSeatDao;
    private final SeatQueueAvailability seatQueueAvailability;
    private final ObjectProvider<ManagerConnection> managerConnectionProvider;
    /**
     * 自己拉线程扫描，不依赖 Spring 的 @Scheduled：
     * 定时任务开关挂在 aster 的启动类上，boot 入口不一定加载到，靠它容易静默不跑。
     */
    private final ScheduledExecutorService scanner = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "seat-status-scan");
        thread.setDaemon(true);
        return thread;
    });

    @PostConstruct
    public void startSeatStatusScan() {
        scanner.scheduleWithFixedDelay(this::scanRound, 3000L, scanMillis, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void stopSeatStatusScan() {
        scanner.shutdownNow();
    }

    /** 一轮扫描：刷新通话中/话后处理，再回收超时的话后处理 */
    private void scanRound() {
        try {
            syncByChannels();
        } catch (Exception exception) {
            log.warn("[SeatStatus] 通道扫描失败: {}", exception.getMessage());
        }
        try {
            releaseAfterCall();
        } catch (Exception exception) {
            log.warn("[SeatStatus] 话后处理回收失败: {}", exception.getMessage());
        }
    }

    /**
     * 话后处理开始时刻，key 为坐席 ID。
     * 只在进程内维护：重启后没人知道话后处理是从什么时候开始的，启动对账统一回收。
     */
    private final Map<Long, Long> afterCallSince = new ConcurrentHashMap<>();

    /** 话后处理时长，0 表示不自动回收 */
    @Value("${call.seat.acw-seconds:30}")
    private int acwSeconds;

    /** 通道扫描间隔，毫秒；太小会刷 AMI，太大会让状态更新迟钝 */
    @Value("${call.seat.channel-scan-ms:4000}")
    private long scanMillis;

    @AmiEvent(BridgeEvent.class)
    public void onBridge(BridgeEvent event) {
        if (!event.isLink()) {
            return;
        }
        try {
            markBusy(endpointOf(event.getChannel1()), event.getChannel1());
            markBusy(endpointOf(event.getChannel2()), event.getChannel2());
        } catch (Exception exception) {
            // AMI 分发线程不能因为状态同步失败中断
            log.warn("[SeatStatus] 桥接事件同步坐席状态失败: {}", exception.getMessage());
        }
    }

    @AmiEvent(HangupEvent.class)
    public void onHangup(HangupEvent event) {
        try {
            markAfterCall(endpointOf(event.getChannel()), event.getChannel());
        } catch (Exception exception) {
            log.warn("[SeatStatus] 挂断事件同步坐席状态失败: {}", exception.getMessage());
        }
    }

    /**
     * 以 Asterisk 实际通道为准刷新坐席状态，每 {@code call.seat.channel-scan-ms} 毫秒一轮。
     *
     * <p>为什么不只靠 AMI 事件：Asterisk 12 起桥接改走 BridgeEnter/BridgeLeave，asterisk-java
     * 的兼容层要靠 {@code core show bridges} 补元数据，补不到就直接把事件丢掉（日志里反复出现
     * "Cant find bridge for id"）。实测真实通话已桥接完成，{@code Bridge} 与 {@code Hangup}
     * 两个监听方法一条都没进，状态一次没变。所以这里改成读通道快照：
     * 有 {@code PJSIP/<endpoint>} 处于 Up 即通话中，Up 消失即通话结束。</p>
     *
     * <p>判断口径的代价：坐席摘机但还没拨通也算"通话中"，对看板和队列派单来说"占用中"
     * 这个结论是对的，所以接受。</p>
     */
    private void syncByChannels() {
        ManagerConnection connection = managerConnectionProvider.getIfAvailable();
        if (connection == null || connection.getState() != ManagerConnectionState.CONNECTED) {
            return;
        }
        String snapshot;
        try {
            ManagerResponse response = connection.sendAction(new CommandAction("core show channels concise"), 5000L);
            // CLI 输出在 output 字段，getResponse() 只有 "Success" 状态字
            snapshot = response == null ? null : response.getOutput();
            if (Fc.isBlank(snapshot) && response != null) {
                snapshot = response.getResponse();
            }
        } catch (Exception exception) {
            // AMI 偶发超时不影响下一轮，按 debug 打，避免刷日志
            log.debug("[SeatStatus] 读取通道快照失败: {}", exception.getMessage());
            return;
        }
        Set<String> talking = talkingEndpoints(snapshot);
        for (String endpoint : talking) {
            markBusy(endpoint, "PJSIP/" + endpoint);
        }
        markAfterCallByChannels(talking);
    }

    /**
     * 从 {@code core show channels concise} 输出里挑出处于 Up 的 PJSIP 端点。
     *
     * <p>实测行格式是 {@code Channel!Context!Extension!Number!State!Application!Data!...}，
     * 例如 {@code PJSIP/88888888-00000011!s@inbound-dialer!s!1!Up!Wait!15}，
     * State 在第 5 列（下标 4），不是第 4 列。</p>
     *
     * <p>包级可见：解析口径最容易写错（列位置、前缀、大小写），单独由单元测试钉住。</p>
     */
    Set<String> talkingEndpoints(String snapshot) {
        Set<String> endpoints = new HashSet<>();
        if (Fc.isBlank(snapshot)) {
            return endpoints;
        }
        for (String line : snapshot.split("\n")) {
            String[] parts = line.trim().split("!");
            if (parts.length < 5 || !parts[0].startsWith("PJSIP/")) {
                continue;
            }
            if (!"Up".equalsIgnoreCase(parts[4].trim())) {
                continue;
            }
            String endpoint = endpointOf(parts[0]);
            if (Fc.isNotBlank(endpoint)) {
                endpoints.add(endpoint);
            }
        }
        return endpoints;
    }

    /** 库里的"通话中"坐席在通道快照里已经找不到通道，说明通话结束 */
    private void markAfterCallByChannels(Set<String> talking) {
        List<CallSeatDO> seats = TenantManager.withoutTenantCondition(() -> callSeatDao.list(
                Wrappers.getQueryWrapper().eq(CallSeatDO::getStatus, SeatStatusEnum.BUSY.getValue())));
        if (seats == null || seats.isEmpty()) {
            return;
        }
        for (CallSeatDO seat : seats) {
            if (Fc.isNotBlank(seat.getEndpointId()) && talking.contains(seat.getEndpointId())) {
                continue;
            }
            seat.setStatus(SeatStatusEnum.AFTER_CALL);
            TenantManager.withoutTenantCondition(() -> callSeatDao.updateById(seat));
            afterCallSince.put(seat.getId(), System.currentTimeMillis());
            // 话后处理期间暂停队列派单，否则客户会在坐席刚挂机时被立刻派进来
            seatQueueAvailability.sync(seat);
            log.info("[SeatStatus] 坐席 {}（分机 {}）进入话后处理==>>通道已消失", seat.getSeatNo(), seat.getExtension());
        }
    }

    /** 话后处理超时自动回空闲，避免坐席挂机后一直停在话后处理接不了新电话 */
    public void releaseAfterCall() {
        if (acwSeconds <= 0) {
            return;
        }
        long deadline = System.currentTimeMillis() - acwSeconds * 1000L;
        afterCallSince.forEach((seatId, since) -> {
            if (since > deadline) {
                return;
            }
            try {
                CallSeatDO seat = TenantManager.withoutTenantCondition(() -> callSeatDao.getById(seatId));
                if (seat != null && seat.getStatus() == SeatStatusEnum.AFTER_CALL) {
                    seat.setStatus(SeatStatusEnum.IDLE);
                    TenantManager.withoutTenantCondition(() -> callSeatDao.updateById(seat));
                    // 话后处理结束，重新接队列来电
                    seatQueueAvailability.sync(seat);
                    log.info("[SeatStatus] 坐席 {}（分机 {}）话后处理超时，自动恢复空闲", seat.getSeatNo(), seat.getExtension());
                }
                afterCallSince.remove(seatId);
            } catch (Exception exception) {
                // 单条回收失败留到下一轮，不清标记
                log.warn("[SeatStatus] 回收坐席 {} 话后处理失败: {}", seatId, exception.getMessage());
            }
        });
    }

    /**
     * 启动对账：库里停在"话后处理"的坐席直接回空闲。
     * 重启后没有任何"正在话后处理"的上下文，不回的话这些坐席会永远卡住。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void resetAfterCallOnStartup() {
        try {
            List<CallSeatDO> seats = TenantManager.withoutTenantCondition(() -> callSeatDao.list(
                    Wrappers.getQueryWrapper().eq(CallSeatDO::getStatus, SeatStatusEnum.AFTER_CALL.getValue())));
            if (seats == null || seats.isEmpty()) {
                return;
            }
            for (CallSeatDO seat : seats) {
                seat.setStatus(SeatStatusEnum.IDLE);
                TenantManager.withoutTenantCondition(() -> callSeatDao.updateById(seat));
                seatQueueAvailability.sync(seat);
            }
            log.warn("[SeatStatus] 启动对账：{} 个坐席从话后处理恢复空闲", seats.size());
        } catch (Exception exception) {
            log.error("[SeatStatus] 启动回收话后处理状态失败", exception);
        }
    }

    /**
     * 通道名转端点名：{@code PJSIP/1001-0000000a → 1001}，
     * 非默认租户的端点带前缀（{@code t000001_1001}）也能原样解析出来。
     *
     * <p>包级可见，便于单元测试覆盖通道名截取规则；实现统一委托 {@link AsteriskChannelName}。</p>
     */
    String endpointOf(String channel) {
        // 端点名可能自带连字符（sim-carrier），必须按最后一个 '-' 截，否则会被截成 sim
        return AsteriskChannelName.endpointOf(channel);
    }

    private void markBusy(String endpoint, String channel) {
        if (Fc.isBlank(endpoint)) {
            return;
        }
        List<CallSeatDO> seats = seatsOf(endpoint);
        for (CallSeatDO seat : seats) {
            // 离线说明没签入，话机在打也不代表在岗；已经通话中的不重复写
            if (seat.getStatus() == SeatStatusEnum.OFFLINE || seat.getStatus() == SeatStatusEnum.BUSY) {
                continue;
            }
            seat.setStatus(SeatStatusEnum.BUSY);
            TenantManager.withoutTenantCondition(() -> callSeatDao.updateById(seat));
            afterCallSince.remove(seat.getId());
            log.info("[SeatStatus] 坐席 {}（分机 {}）通话中==>>channel={}", seat.getSeatNo(), seat.getExtension(), channel);
        }
    }

    private void markAfterCall(String endpoint, String channel) {
        if (Fc.isBlank(endpoint)) {
            return;
        }
        List<CallSeatDO> seats = seatsOf(endpoint);
        for (CallSeatDO seat : seats) {
            if (seat.getStatus() != SeatStatusEnum.BUSY) {
                continue;
            }
            seat.setStatus(SeatStatusEnum.AFTER_CALL);
            TenantManager.withoutTenantCondition(() -> callSeatDao.updateById(seat));
            afterCallSince.put(seat.getId(), System.currentTimeMillis());
            // 话后处理期间暂停队列派单，否则客户会在坐席刚挂机时被立刻派进来
            seatQueueAvailability.sync(seat);
            log.info("[SeatStatus] 坐席 {}（分机 {}）进入话后处理==>>channel={}", seat.getSeatNo(), seat.getExtension(), channel);
        }
    }

    private List<CallSeatDO> seatsOf(String endpoint) {
        List<CallSeatDO> seats = TenantManager.withoutTenantCondition(() -> callSeatDao.list(
                Wrappers.getQueryWrapper().eq(CallSeatDO::getEndpointId, endpoint)));
        return seats == null ? List.of() : seats;
    }
}
