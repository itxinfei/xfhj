package com.qidiangk.xfhj.aster.service.support;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mybatisflex.core.tenant.TenantManager;
import com.qidiangk.xfhj.aster.constants.CallRouteProcessEnum;
import com.qidiangk.xfhj.aster.constants.OutCallStatusEnum;
import com.qidiangk.xfhj.aster.constants.TaskStatusEnum;
import com.qidiangk.xfhj.aster.constants.VariableNameEnum;
import com.qidiangk.xfhj.aster.dbs.dao.asterisk.EndpointsDao;
import com.qidiangk.xfhj.aster.dbs.dao.ivr.CallRouteDao;
import com.qidiangk.xfhj.aster.dbs.dao.ivr.OutTaskCallDao;
import com.qidiangk.xfhj.aster.dbs.dao.ivr.OutTaskDao;
import com.qidiangk.xfhj.aster.dbs.dao.trunk.CallTrunkDao;
import com.qidiangk.xfhj.aster.dbs.entity.asterisk.EndpointsDO;
import com.qidiangk.xfhj.aster.dbs.entity.ivr.CallRouteDO;
import com.qidiangk.xfhj.aster.dbs.entity.ivr.OutTaskCallDO;
import com.qidiangk.xfhj.aster.dbs.entity.ivr.OutTaskDO;
import com.qidiangk.xfhj.aster.dbs.entity.trunk.CallTrunkDO;
import com.qidiangk.xfhj.aster.constants.TrunkEndpoint;
import com.qidiangk.xfhj.aster.service.IProcessService;
import com.qidiangk.xfhj.aster.service.line.OutboundDialPlan;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.asteriskjava.manager.ManagerConnection;
import org.asteriskjava.manager.ManagerConnectionState;
import org.asteriskjava.manager.action.OriginateAction;
import org.asteriskjava.manager.response.ManagerResponse;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.properties.AsteriskProperties;
import com.qidiangk.xfhj.platform.dbs.tenant.TenantBroker;
import com.qidiangk.xfhj.platform.util.Fc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 外呼任务调度器。
 * <p>
 * 只做三件事：把到点的定时任务拉起、按并发数占用号码、通过 AMI {@code Originate} 把呼叫交给
 * Asterisk 的 {@code outbound-dialer -> robot -> call.agi?type=2} 链路。号码结果由
 * {@code OutboundTaskCallListener} 根据 AMI 事件回写。
 * <p>
 * 真正的拨号串默认是 {@code PJSIP/<号码>@<trunk_业务ID>}，由 {@link OutboundDialPlan} 生成；
 * 与底座 {@code OutAgiHandler} 的中继端点命名一致。CDR 中
 * {@code src=号码 / dst=robot / channel=PJSIP/<线路端点>} 的记录证明该链路可用。
 *
 * @author 心飞
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "xfhj.outbound", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OutboundTaskScheduler {

    private static final String ACTION_ID_PREFIX = "xfhj-out-";
    private static final String PARAMS_KEY_PREFIX = "call:variable:";
    private static final String PACE_KEY_PREFIX = "xfhj:outbound:pace:";
    private static final String LOCK_KEY_PREFIX = "xfhj:outbound:task:";
    private static final long WARN_INTERVAL_MS = 60_000L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final OutTaskDao outTaskDao;
    private final OutTaskCallDao outTaskCallDao;
    private final CallRouteDao callRouteDao;
    private final CallTrunkDao callTrunkDao;
    private final EndpointsDao endpointsDao;
    private final IProcessService processService;
    private final OutboundDialPlan outboundDialPlan;
    private final RedissonClient redissonClient;
    private final ObjectProvider<ManagerConnection> managerConnectionProvider;
    private final AsteriskProperties asteriskProperties;
    private final ObjectMapper objectMapper;

    private final Map<String, Long> lastWarn = new ConcurrentHashMap<>();

    /**
     * 「拨打中」超过多少分钟仍未回写，按异常结束释放并发位。默认 60 分钟，避免误伤正常长通话。
     */
    @Value("${xfhj.outbound.stale-minutes:60}")
    private long staleMinutes;

    /**
     * 所有号码处理完（没有待拨、拨打中、待重呼）后是否自动结束任务。
     */
    @Value("${xfhj.outbound.auto-finish:true}")
    private boolean autoFinish;

    /**
     * 占用回收是全局更新，不必每 5 秒扫一次，默认 60 秒一次。
     */
    private static final long STALE_SCAN_INTERVAL_MS = 60_000L;
    private long lastStaleScanAt;

    /**
     * 定时轮询。间隔默认 5 秒，首次延迟 20 秒，等 AMI 和数据库连接就绪。
     */
    @Scheduled(fixedDelayString = "${xfhj.outbound.fixed-delay-ms:5000}",
            initialDelayString = "${xfhj.outbound.initial-delay-ms:20000}")
    public void poll() {
        try {
            recoverStaleCalls();
        } catch (Exception exception) {
            log.error("[OutboundScheduler] 回收异常占用失败", exception);
        }
        ManagerConnection connection = managerConnectionProvider.getIfAvailable();
        if (connection == null || connection.getState() != ManagerConnectionState.CONNECTED) {
            warn("ami", "AMI 未连接，外呼调度暂停");
            return;
        }
        try {
            activateTimedTasks();
        } catch (Exception exception) {
            log.error("[OutboundScheduler] 定时任务启动扫描失败", exception);
        }
        try {
            dispatchActiveTasks();
        } catch (Exception exception) {
            log.error("[OutboundScheduler] 外呼任务扫描失败", exception);
        }
    }

    /**
     * 回收长时间停留在「拨打中」的记录。AMI 断开时也执行，避免重启后旧占用一直卡着。
     */
    private void recoverStaleCalls() {
        if (staleMinutes <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastStaleScanAt < STALE_SCAN_INTERVAL_MS) {
            return;
        }
        lastStaleScanAt = now;
        LocalDateTime threshold = LocalDateTime.now(ZONE).minusMinutes(staleMinutes);
        int recovered = outTaskCallDao.recoverStalePlaying(threshold);
        if (recovered > 0) {
            log.warn("[OutboundScheduler] 回收异常占用, count={}, threshold={}", recovered, threshold);
        }
    }

    /**
     * 把开始日期已到、从未启动过、当前落在时间窗内的定时任务置为进行中。
     */
    private void activateTimedTasks() {
        LocalDateTime now = LocalDateTime.now(ZONE);
        var candidates = TenantManager.withoutTenantCondition(() -> outTaskDao.listTimedCandidates(now.toLocalDate()));
        for (OutTaskDO task : candidates) {
            if (!OutboundScheduleMatcher.canActivate(task, now)) {
                continue;
            }
            AtomicBoolean ready = new AtomicBoolean(false);
            TenantBroker.runAs(tenant(task), tenantCode -> ready.set(runtimeReady(task)));
            if (!ready.get()) {
                continue;
            }
            boolean callable = TenantManager.withoutTenantCondition(
                    () -> outTaskCallDao.nextCallable(task, now) != null);
            if (!callable) {
                continue;
            }
            if (outTaskDao.activateTimed(task.getId()) > 0) {
                log.info("[OutboundScheduler] 定时任务已启动, task={}, startDate={}",
                        task.getId(), task.getStartDate());
            }
        }
    }

    private void dispatchActiveTasks() {
        var tasks = TenantManager.withoutTenantCondition(outTaskDao::listDispatchable);
        for (OutTaskDO task : tasks) {
            try {
                TenantBroker.runAs(tenant(task), tenantCode -> dispatchTask(task));
            } catch (Exception exception) {
                log.error("[OutboundScheduler] 任务调度异常, task={}", task.getId(), exception);
            }
        }
    }

    private void dispatchTask(OutTaskDO task) {
        if (task.getStatus() != TaskStatusEnum.ENABLE) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(ZONE);
        if (!OutboundScheduleMatcher.isDispatchable(task, now)) {
            return;
        }
        if (!runtimeReady(task)) {
            return;
        }
        RLock lock = redissonClient.getLock(LOCK_KEY_PREFIX + task.getId());
        boolean locked = false;
        try {
            locked = lock.tryLock(0, 60, TimeUnit.SECONDS);
            if (!locked) {
                return;
            }
            int robotNum = Math.max(1, Fc.toInt(task.getRobotNum(), 1));
            int playing = outTaskCallDao.countPlaying(task.getId());
            int slots = robotNum - playing;
            if (slots <= 0) {
                return;
            }
            for (int i = 0; i < slots; i++) {
                if (!acquirePace(task)) {
                    break;
                }
                OutTaskCallDO call = outTaskCallDao.nextCallable(task, LocalDateTime.now(ZONE));
                if (call == null) {
                    break;
                }
                int previous = Fc.toInt(call.getStatus(), OutCallStatusEnum.UN_PLAYING.getValue());
                if (!outTaskCallDao.markPlaying(call.getId())) {
                    continue;
                }
                String paramsId = UUID.randomUUID().toString().replace("-", "");
                Map<String, Object> params;
                try {
                    params = parseParams(call.getCallParams());
                    putParams(paramsId, params);
                    sendOriginate(task, call, paramsId, previous);
                } catch (Exception exception) {
                    deleteParams(paramsId);
                    outTaskCallDao.restoreStatus(call.getId(), previous);
                    log.error("[OutboundScheduler] 外呼发起失败, task={}, call={}, phone={}",
                            task.getId(), call.getId(), call.getPhone(), exception);
                    break;
                }
            }
            // 号码全部处理完（含重呼候选）后收尾，避免任务永远停在“进行中”
            if (autoFinish && !outTaskCallDao.hasPendingWork(task)) {
                if (outTaskDao.finishRunning(task.getId()) > 0) {
                    log.info("[OutboundScheduler] 任务已自动结束, task={}", task.getId());
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            log.error("[OutboundScheduler] 任务调度失败, task={}", task.getId(), exception);
        } finally {
            if (locked && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 同一任务两次外呼之间的最小间隔。用 Redis 记录，多实例部署时也生效。
     */
    private boolean acquirePace(OutTaskDO task) {
        int restSeconds = Fc.toInt(task.getRestSeconds(), 0);
        if (restSeconds <= 0) {
            return true;
        }
        RBucket<Long> bucket = redissonClient.getBucket(PACE_KEY_PREFIX + task.getId());
        long now = System.currentTimeMillis();
        Long last = bucket.get();
        if (last != null && now - last < restSeconds * 1000L) {
            return false;
        }
        bucket.set(now, restSeconds, TimeUnit.SECONDS);
        return true;
    }

    private Map<String, Object> parseParams(String json) {
        if (Fc.isBlank(json)) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception exception) {
            throw new IllegalArgumentException("号码携带的外呼参数不是合法 JSON", exception);
        }
    }

    private void putParams(String paramsId, Map<String, Object> params) {
        RBucket<Map<String, Object>> bucket = redissonClient.getBucket(PARAMS_KEY_PREFIX + paramsId);
        // getAndDelete 在 AGI 启动时消费；10 分钟足够覆盖拨号、振铃和接听，失败后也会主动删除
        bucket.set(params, 10, TimeUnit.MINUTES);
    }

    private void deleteParams(String paramsId) {
        try {
            redissonClient.getBucket(PARAMS_KEY_PREFIX + paramsId).delete();
        } catch (Exception exception) {
            log.warn("[OutboundScheduler] 清理外呼参数失败, key={}", paramsId, exception);
        }
    }

    /**
     * 发起呼叫。这里不设置 Application，而是把呼叫交给 {@code outbound-dialer} 的 {@code robot} 扩展，
     * 由 dialplan 执行 {@code call.agi?type=2}，与 SmartCall 现有 CDR 链路保持一致。
     */
    private void sendOriginate(OutTaskDO task, OutTaskCallDO call, String paramsId, int previous) throws Exception {
        EndpointsDO endpoint = endpointsDao.getById(task.getLineId());
        if (endpoint == null) {
            throw new IllegalStateException("外呼线路端点不存在: " + task.getLineId());
        }
        String dialPhone = Fc.toStr(endpoint.getPrefix(), "") + call.getPhone();
        if (processService.isPhoneZero(call.getPhone(), endpoint)) {
            dialPhone = "0" + dialPhone;
        }
        int waitSeconds = Math.max(1, Fc.toInt(endpoint.getWaitAnswerSeconds(), 60));

        String contextOut = asteriskProperties.getContext() == null
                ? "outbound-dialer" : Fc.toStr(asteriskProperties.getContext().getOut(), "outbound-dialer");
        String exten = asteriskProperties.getContext() == null
                ? "robot" : Fc.toStr(asteriskProperties.getContext().getExten(), "robot");

        OriginateAction action = new OriginateAction();
        action.setActionId(ACTION_ID_PREFIX + call.getId() + "-" + previous);
        action.setChannel(outboundDialPlan.buildChannel(task.getLineId(), dialPhone));
        action.setContext(contextOut);
        action.setExten(exten);
        action.setPriority(1);
        // 主叫显示线路号码，不是客户号码。线路端点没配 callerid 时保持为空，
        // 交给运营商的 From 策略，绝不把被叫手机号当成主叫送出去。
        action.setCallerId(Fc.isBlank(endpoint.getCallerid()) ? null : endpoint.getCallerid().trim());
        action.setTimeout((long) waitSeconds * 1000L);
        action.setAsync(Boolean.TRUE);
        action.setAccount(ACTION_ID_PREFIX + call.getId());

        Map<String, String> variables = new HashMap<>();
        variables.put(VariableNameEnum.ROUTE_ID.getName(), String.valueOf(task.getAgentRouteId()));
        variables.put(VariableNameEnum.PARAMS.getName(), paramsId);
        variables.put(VariableNameEnum.LINE_ID.getName(), task.getLineId());
        variables.put("xfhjTaskId", String.valueOf(task.getId()));
        variables.put("xfhjTaskCallId", String.valueOf(call.getId()));
        action.setVariables(variables);

        ManagerConnection connection = managerConnectionProvider.getIfAvailable();
        if (connection == null) {
            throw new IllegalStateException("AMI 连接未就绪");
        }
        ManagerResponse response = connection.sendAction(action);
        if (response != null && !"Success".equalsIgnoreCase(response.getResponse())) {
            throw new IllegalStateException("Originate 被 Asterisk 拒绝: " + response.getMessage());
        }
        log.info("[OutboundScheduler] Originate 已下发, task={}, call={}, phone={}, line={}, actionId={}",
                task.getId(), call.getId(), call.getPhone(), task.getLineId(), action.getActionId());
    }

    /**
     * 线路、模板、Asterisk realtime 端点是否仍然可用。运行中允许停用线路，因此每轮都重新校验。
     */
    private boolean runtimeReady(OutTaskDO task) {
        CallRouteDO route = callRouteDao.getById(task.getAgentRouteId());
        if (route == null
                || route.getProcess() == null
                || route.getProcess() != CallRouteProcessEnum.OUTEND.getValue()
                || !Boolean.TRUE.equals(route.getStatus())) {
            warn("route-" + task.getId(), "呼出模板不可用, task=" + task.getId());
            return false;
        }
        Long trunkId = trunkId(task.getLineId());
        if (trunkId == null) {
            warn("line-" + task.getId(), "外呼线路标识不正确, task=" + task.getId() + ", line=" + task.getLineId());
            return false;
        }
        CallTrunkDO trunk = callTrunkDao.getById(trunkId);
        if (trunk == null || !Boolean.TRUE.equals(trunk.getEnabled())
                || trunk.getTrunkType() == null || !trunk.getTrunkType().canOutbound()) {
            warn("trunk-" + task.getId(), "外呼线路不可用, task=" + task.getId());
            return false;
        }
        EndpointsDO endpoint = endpointsDao.getById(task.getLineId());
        if (endpoint == null) {
            warn("endpoint-" + task.getId(), "中继端点未下发, task=" + task.getId() + ", endpoint=" + task.getLineId());
            return false;
        }
        return true;
    }

    private Long trunkId(String lineId) {
        return TrunkEndpoint.parse(lineId);
    }

    private String tenant(OutTaskDO task) {
        return Fc.isBlank(task.getTenantCode()) ? "000000" : task.getTenantCode();
    }

    private void warn(String key, String message) {
        long now = System.currentTimeMillis();
        Long last = lastWarn.get(key);
        if (last == null || now - last >= WARN_INTERVAL_MS) {
            lastWarn.put(key, now);
            log.warn("[OutboundScheduler] {}", message);
        }
    }
}
