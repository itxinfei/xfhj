package com.qidiangk.xfhj.aster.listener;

import com.qidiangk.xfhj.aster.dbs.dao.queue.CallQueueEventDao;
import com.qidiangk.xfhj.aster.dbs.entity.queue.CallQueueEventDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.asteriskjava.manager.event.QueueCallerAbandonEvent;
import org.asteriskjava.manager.event.QueueCallerJoinEvent;
import org.asteriskjava.manager.event.QueueCallerLeaveEvent;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiEvent;
import com.qidiangk.xfhj.aster.internal.ami.annotation.AmiListener;
import com.qidiangk.xfhj.aster.internal.ami.listener.EventAbstractListener;
import com.qidiangk.xfhj.platform.util.Fc;

/**
 * 队列进出事件落库。
 *
 * <p>排队时长、放弃率、服务水平三个指标原来完全没有原始数据，全是估出来的。
 * 这里把 Asterisk 的三个队列事件原样记录，报表按 LinkedID 串起来就是真实的排队轨迹：
 * join 定入场时间、answer 定接通时间、abandon 定放弃时长。</p>
 *
 * <p>三个原则：</p>
 * <ul>
 *     <li>只落库，不做业务判断，判定逻辑留在服务和报表里；</li>
 *     <li>任何异常都吞掉并打日志——监听器跑在 AMI 线程上，抛异常会连累同一连接的其他事件；</li>
 *     <li>leave 只做流水，不参与放弃率统计，避免和 abandon 重复计数。</li>
 * </ul>
 *
 * @author 心飞
 */
@Component
@Order(60)
@Slf4j
@AmiListener({QueueCallerJoinEvent.class, QueueCallerAbandonEvent.class, QueueCallerLeaveEvent.class})
@RequiredArgsConstructor
public class QueueEventRecorder extends EventAbstractListener {

    private static final String EVENT_JOIN = "join";
    private static final String EVENT_ABANDON = "abandon";
    private static final String EVENT_LEAVE = "leave";

    private final CallQueueEventDao queueEventDao;

    @AmiEvent(QueueCallerJoinEvent.class)
    public void onJoin(QueueCallerJoinEvent event) {
        record(event.getQueue(), event.getLinkedId(), event.getCallerIdNum(), EVENT_JOIN, event.getPosition(), null);
    }

    @AmiEvent(QueueCallerAbandonEvent.class)
    public void onAbandon(QueueCallerAbandonEvent event) {
        record(event.getQueue(), event.getLinkedId(), event.getCallerIdNum(), EVENT_ABANDON,
                event.getPosition(), event.getHoldTime());
    }

    @AmiEvent(QueueCallerLeaveEvent.class)
    public void onLeave(QueueCallerLeaveEvent event) {
        record(event.getQueue(), event.getLinkedId(), event.getCallerIdNum(), EVENT_LEAVE, event.getPosition(), null);
    }

    private void record(String queue, String linkedId, String phone, String eventType,
                        Integer position, Integer waitSeconds) {
        if (Fc.isBlank(queue)) {
            return;
        }
        try {
            CallQueueEventDO entity = new CallQueueEventDO();
            entity.setCallId(linkedId);
            entity.setQueueName(queue);
            entity.setEventType(eventType);
            entity.setPhone(phone);
            entity.setPosition(position);
            entity.setWaitSeconds(waitSeconds);
            // setTenantCode 继承自 TenantEntity，链式返回值是父类，不能和上面的链写在一起
            entity.setTenantCode(parseTenantCode(queue));
            queueEventDao.save(entity);
        } catch (Exception e) {
            log.warn("队列事件落库失败 queue={} type={} linkedId={}: {}", queue, eventType, linkedId, e.getMessage());
        }
    }

    /**
     * 从物理队列名反解租户：PhysicalNameResolver 生成的是 {@code t{租户编码}_{逻辑名}}，
     * 默认租户不加前缀。反解失败按默认租户记账，不让一条事件丢掉。
     */
    private String parseTenantCode(String queue) {
        if (queue.length() > 2 && queue.charAt(0) == 't' && queue.indexOf('_') > 1) {
            String code = queue.substring(1, queue.indexOf('_'));
            if (code.length() == 6 && code.chars().allMatch(Character::isDigit)) {
                return code;
            }
        }
        return "000000";
    }
}
