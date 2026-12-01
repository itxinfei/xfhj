package com.qidiangk.xfhj.aster.listener;

import com.qidiangk.xfhj.aster.service.ICallControlService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.asteriskjava.manager.event.BridgeEvent;
import org.asteriskjava.manager.event.ConfbridgeJoinEvent;
import org.asteriskjava.manager.event.DialBeginEvent;
import org.asteriskjava.manager.event.DialEndEvent;
import org.asteriskjava.manager.event.HangupEvent;
import org.asteriskjava.manager.event.OriginateResponseEvent;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiEvent;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiListener;
import com.qidiangk.xfhj.aster.internal.ami.listener.EventAbstractListener;

/**
 * 呼叫控制 AMI 事件适配。
 * <p>
 * 只把事件翻译成业务语义交给 {@link ICallControlService}，不在监听器里碰数据库或做阻塞等待；
 * 失败事件不能让 AMI 线程抛异常，否则会影响同一连接上的其他事件分发。
 *
 * @author 心飞
 */
@Component
@Order(50)
@Slf4j
@AmiListener({OriginateResponseEvent.class, DialBeginEvent.class, DialEndEvent.class,
        BridgeEvent.class, HangupEvent.class, ConfbridgeJoinEvent.class})
@RequiredArgsConstructor
public class CallControlEventListener extends EventAbstractListener {

    private final ICallControlService callControlService;

    @AmiEvent(OriginateResponseEvent.class)
    public void onOriginateResponse(OriginateResponseEvent event) {
        try {
            callControlService.onOriginateResponse(event.getActionId(), event.isSuccess(), event.getChannel(),
                    event.getUniqueId(), event.getReason(), event.getData());
        } catch (Exception exception) {
            // 事件线程不能因为单条通话异常中断
            logIgnored(exception);
        }
    }

    @AmiEvent(DialBeginEvent.class)
    public void onDialBegin(DialBeginEvent event) {
        try {
            callControlService.onDialBegin(event.getLinkedId(), event.getDestChannel(),
                    event.getDestUniqueId(), event.getDialString());
        } catch (Exception exception) {
            logIgnored(exception);
        }
    }

    @AmiEvent(DialEndEvent.class)
    public void onDialEnd(DialEndEvent event) {
        try {
            callControlService.onDialEnd(event.getLinkedId(), event.getDestChannel(), event.getDialStatus(),
                    event.getAccountCode());
        } catch (Exception exception) {
            logIgnored(exception);
        }
    }

    @AmiEvent(BridgeEvent.class)
    public void onBridge(BridgeEvent event) {
        if (!event.isLink()) {
            return;
        }
        try {
            callControlService.onBridge(event.getUniqueId1(), event.getUniqueId2(),
                    event.getChannel1(), event.getChannel2());
        } catch (Exception exception) {
            logIgnored(exception);
        }
    }

    @AmiEvent(ConfbridgeJoinEvent.class)
    public void onConfbridgeJoin(ConfbridgeJoinEvent event) {
        try {
            callControlService.onConfbridgeJoin(event.getChannel(), event.getConference());
        } catch (Exception exception) {
            logIgnored(exception);
        }
    }

    @AmiEvent(HangupEvent.class)
    public void onHangup(HangupEvent event) {
        try {
            callControlService.onHangup(event.getLinkedId(), event.getUniqueId(), event.getChannel(),
                    event.getCause(), event.getCauseTxt());
        } catch (Exception exception) {
            logIgnored(exception);
        }
    }

    private void logIgnored(Exception exception) {
        // 监听器走 AMI 分发线程，单条事件失败只记录，不抛出
        log.warn("[CallControl] AMI 事件处理失败: {}", exception.getMessage());
    }
}
