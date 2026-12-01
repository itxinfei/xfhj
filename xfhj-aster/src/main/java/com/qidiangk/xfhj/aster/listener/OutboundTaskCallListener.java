package com.qidiangk.xfhj.aster.listener;

import com.qidiangk.xfhj.aster.constants.CallHangStateEnum;
import com.qidiangk.xfhj.aster.dbs.dao.ivr.mapper.OutTaskCallMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.asteriskjava.manager.event.HangupEvent;
import org.asteriskjava.manager.event.OriginateFailureEvent;
import org.asteriskjava.manager.event.OriginateResponseEvent;
import org.asteriskjava.manager.event.OriginateSuccessEvent;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiEvent;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiListener;
import com.qidiangk.xfhj.aster.internal.ami.listener.EventAbstractListener;
import com.qidiangk.xfhj.platform.util.Fc;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 外呼任务 AMI 事件回写。
 * <p>
 * 调度器只负责把呼叫交出去，真正的拨打结果在这里落库：
 * <ul>
 *   <li>{@link OriginateResponseEvent} 成功时记录 linkedId 并把拨打次数加一；</li>
 *   <li>失败时把号码还原到占用前的状态，下一轮可以继续取；</li>
 *   <li>{@link HangupEvent} 按 Asterisk 挂机原因写入拨打结果。</li>
 * </ul>
 * 这里直接走 Mapper 的显式 SQL，不依赖租户上下文，避免 AMI 线程没有租户信息时更新不到数据。
 *
 * @author 心飞
 */
@Slf4j
@Order(40)
@Component
@AmiListener({OriginateResponseEvent.class, OriginateSuccessEvent.class, OriginateFailureEvent.class, HangupEvent.class})
@RequiredArgsConstructor
public class OutboundTaskCallListener extends EventAbstractListener {

    private static final String ACTION_ID_PREFIX = "xfhj-out-";

    private final OutTaskCallMapper outTaskCallMapper;

    @AmiEvent(OriginateResponseEvent.class)
    public void onOriginateResponse(OriginateResponseEvent event) {
        handleOriginate(event);
    }

    @AmiEvent(OriginateSuccessEvent.class)
    public void onOriginateSuccess(OriginateSuccessEvent event) {
        handleOriginate(event);
    }

    @AmiEvent(OriginateFailureEvent.class)
    public void onOriginateFailure(OriginateFailureEvent event) {
        handleOriginate(event);
    }

    @AmiEvent(HangupEvent.class)
    public void onHangup(HangupEvent event) {
        Long callId = findPlayingCall(event.getLinkedId());
        if (callId == null) {
            // Originate 记录的通道唯一 ID 在部分桥接/转接场景下与 linkedId 不一致，补一次 uniqueId 匹配
            callId = findPlayingCall(event.getUniqueId());
        }
        if (callId == null) {
            return;
        }
        CallHangStateEnum result = CallHangStateEnum.getBySourceAsteriskCause(event.getCause());
        if (outTaskCallMapper.finishCall(callId, result.getValue()) > 0) {
            log.info("[OutboundScheduler] 外呼结束, call={}, linkedId={}, uniqueId={}, cause={}, result={}",
                    callId, event.getLinkedId(), event.getUniqueId(), event.getCause(), result.getName());
        }
    }

    private Long findPlayingCall(String channelId) {
        if (Fc.isBlank(channelId)) {
            return null;
        }
        return outTaskCallMapper.selectPlayingIdByLinkedId(channelId);
    }

    private void handleOriginate(OriginateResponseEvent event) {
        String actionId = event.getActionId();
        if (actionId == null || !actionId.startsWith(ACTION_ID_PREFIX)) {
            return;
        }
        String[] parts = actionId.split("-");
        if (parts.length != 4) {
            log.warn("[OutboundScheduler] 无法识别的 Originate ActionID: {}", actionId);
            return;
        }
        Long callId;
        int previous;
        try {
            callId = Long.valueOf(parts[2]);
            previous = Integer.parseInt(parts[3]);
        } catch (NumberFormatException exception) {
            log.warn("[OutboundScheduler] 无法解析 Originate ActionID: {}", actionId);
            return;
        }
        if (!event.isSuccess()) {
            outTaskCallMapper.restorePlaying(callId, previous);
            log.warn("[OutboundScheduler] Originate 失败, call={}, reason={}, actionId={}",
                    callId, event.getReason(), actionId);
            return;
        }
        String uniqueId = event.getUniqueId();
        if (Fc.isBlank(uniqueId)) {
            // 没有通道唯一 ID 就无法在挂机时配对，宁可回滚状态让下一轮重试
            outTaskCallMapper.restorePlaying(callId, previous);
            log.warn("[OutboundScheduler] Originate 成功但缺少 UniqueId, 已回滚, call={}", callId);
            return;
        }
        if (outTaskCallMapper.markOriginated(callId, uniqueId, LocalDateTime.now(ZoneId.of("Asia/Shanghai"))) > 0) {
            log.info("[OutboundScheduler] Originate 成功, call={}, linkedId={}", callId, uniqueId);
        }
    }
}
