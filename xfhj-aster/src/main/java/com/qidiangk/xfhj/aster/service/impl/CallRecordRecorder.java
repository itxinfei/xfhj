package com.qidiangk.xfhj.aster.service.impl;

import cn.hutool.core.date.DateUtil;
import com.qidiangk.xfhj.aster.constants.CallHangStateEnum;
import com.qidiangk.xfhj.aster.constants.CallStateEnum;
import com.qidiangk.xfhj.aster.constants.CallTypeEnum;
import com.qidiangk.xfhj.aster.constants.VariableNameEnum;
import com.qidiangk.xfhj.aster.dbs.dao.cdr.CallInfoDao;
import com.qidiangk.xfhj.aster.dbs.entity.asterisk.EndpointsDO;
import com.qidiangk.xfhj.aster.dbs.entity.cdr.CallInfoDO;
import com.qidiangk.xfhj.aster.utils.NumberRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.agi.fastagi.support.AgiSupport;
import com.qidiangk.xfhj.platform.util.Fc;

import java.util.Date;

/**
 * 通话记录骨架：接通时落一条占位记录，挂断时补齐收尾字段。
 * <p>
 * 只做 AI 实时通话这一条链路的最小可用记录，字段口径与 {@code call_info} 现有历史数据一致：
 * <ul>
 *   <li>{@code linked_id} 存 Asterisk uniqueid，详情/录音/质检都按它回查；</li>
 *   <li>{@code file_id} 先写 MixMonitor 的录音标识，录音回传后由
 *       {@link CallInfoServiceImpl#saveFile(Long, String)} 按该标识换成真实文件ID。</li>
 * </ul>
 * 落库失败只告警，绝不让通话因为写记录而中断。
 *
 * @author mr.g
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CallRecordRecorder {

    /** 机器人侧结束通话时写入的挂断方标识，与历史数据口径一致 */
    private static final String HANGUP_BY_ROBOT = "robot";
    /** 坐席侧结束通话时写入的挂断方标识 */
    private static final String HANGUP_BY_AGENT = "agent";

    private final CallInfoDao callInfoDao;

    /**
     * 通话接通：落占位记录。
     *
     * @param support AGI 通道
     * @param ivrId   智能体ID（undefined 时允许为空）
     * @return 占位记录；落库失败返回 null，后续 finish 直接跳过
     */
    public CallInfoDO begin(AgiSupport support, Long ivrId) {
        try {
            Date now = DateUtil.date();
            CallInfoDO call = new CallInfoDO()
                    .setType(CallTypeEnum.valueOf(Fc.toInt(support.getCallType(), CallTypeEnum.IN.getValue())))
                    .setPhone(support.getPhone())
                    .setIvrId(ivrId)
                    .setLinkedId(support.getUniqueId())
                    .setChannelName(channelName(support))
                    .setChannelLine(channelLine(support))
                    .setState(CallStateEnum.ANSWER)
                    .setIsTransfer(Boolean.FALSE)
                    .setCallTime(now)
                    .setAnswerTime(now)
                    .setFileId(recordId(support));
            callInfoDao.save(call);
            log.info("[Cdr] 通话开始落库==>>uniqueid={}, phone={}, agent={}, recordId={}",
                    support.getUniqueId(), call.getPhone(), ivrId, call.getFileId());
            return call;
        } catch (Exception e) {
            log.warn("[Cdr] 通话开始记录落库失败，本次通话不写记录==>>uniqueid={}, error={}",
                    uniqueIdQuietly(support), e.getMessage(), e);
            return null;
        }
    }

    /**
     * 通话结束：补挂断时间、挂断状态与挂断方。
     *
     * @param call    {@link #begin} 返回的占位记录，可为 null
     * @param transfer 是否转人工
     * @param extension 转人工时的最后一个坐席分机，未转接传 null
     */
    public void finish(CallInfoDO call, boolean transfer, String extension) {
        if (call == null) {
            return;
        }
        try {
            call.setHangupTime(DateUtil.date())
                    .setState(CallStateEnum.HANG)
                    .setHangupState(CallHangStateEnum.NORMALLY)
                    .setHangupUser(HANGUP_BY_ROBOT)
                    .setIsTransfer(transfer);
            if (transfer && Fc.isNotBlank(extension)) {
                call.setExtension(extension);
            }
            callInfoDao.updateById(call);
            log.info("[Cdr] 通话结束落库==>>uniqueid={}, transfer={}, hangupTime={}",
                    call.getLinkedId(), transfer, call.getHangupTime());
        } catch (Exception e) {
            log.warn("[Cdr] 通话结束记录更新失败==>>linkedId={}, error={}",
                    call.getLinkedId(), e.getMessage(), e);
        }
    }

    /**
     * 外呼：拨号前先落一条响铃态记录，挂机后由 {@link #finishOutbound} 补齐接听时间和挂断原因。
     *
     * <p>外呼链路（outbound-dialer → callout.agi）以前完全不落库，导致外呼的通话记录、
     * 质检、报表全部缺失，录音回传也因为没有关联记录而变成孤儿对象。这里补上骨架。</p>
     *
     * @param support    AGI 通道（坐席通道）
     * @param phone      被叫号码，取不到时传 null
     * @param extension  发起外呼的坐席分机
     * @param endpoint   线路，用来记 channel_line；线路不存在时传 null
     * @return 占位记录；落库失败返回 null
     */
    public CallInfoDO beginOutbound(AgiSupport support, String phone, String extension, EndpointsDO endpoint) {
        try {
            // 号码和分机只留可拨/可分机识别的字符，避免把 Local 通道那种 "xxx@context" 名字写进业务字段
            String cleanPhone = Fc.isBlank(phone) ? null : phone.replaceAll("[^0-9*#+]", "");
            String cleanExtension = !NumberRules.isExtension(extension) ? null : extension.trim();
            CallInfoDO call = new CallInfoDO()
                    .setType(CallTypeEnum.OUT)
                    .setPhone(Fc.isBlank(cleanPhone) ? null : cleanPhone)
                    .setExtension(cleanExtension)
                    .setLinkedId(safeUniqueId(support))
                    .setChannelName(channelName(support))
                    .setChannelLine(endpoint == null ? null : endpoint.getId())
                    .setState(CallStateEnum.RING)
                    .setIsTransfer(Boolean.FALSE)
                    .setCallTime(DateUtil.date())
                    .setFileId(recordId(support));
            callInfoDao.save(call);
            log.info("[Cdr] 外呼开始落库==>>uniqueid={}, phone={}, seat={}, recordId={}",
                    call.getLinkedId(), call.getPhone(), cleanExtension, call.getFileId());
            return call;
        } catch (Exception e) {
            log.warn("[Cdr] 外呼开始记录落库失败，本次外呼不写记录==>>phone={}, error={}", phone, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 外呼结束：补接听时间、挂断状态与挂断时间。
     *
     * <p>接通与否按 Asterisk 的 {@code DIALSTATUS} 与 CDR 变量判定：DIALSTATUS=ANSWER
     * 才算接通，接听时间优先取 {@code CDR(answer)}，取不到再用 {@code CDR(start)+CDR(duration)-CDR(billsec)} 反推。</p>
     */
    public void finishOutbound(CallInfoDO call, AgiSupport support, EndpointsDO endpoint) {
        if (call == null) {
            return;
        }
        try {
            String dialStatus = safeVariable(support, "DIALSTATUS");
            Date answerTime = resolveAnswerTime(support, dialStatus);
            call.setHangupTime(DateUtil.date())
                    .setState(CallStateEnum.HANG)
                    .setHangupUser(HANGUP_BY_AGENT);
            if (answerTime != null) {
                call.setAnswerTime(answerTime);
                call.setHangupState(CallHangStateEnum.NORMALLY);
            } else {
                call.setHangupState(unansweredState(dialStatus, endpoint));
            }
            callInfoDao.updateById(call);
            log.info("[Cdr] 外呼结束落库==>>uniqueid={}, dialStatus={}, answered={}",
                    call.getLinkedId(), dialStatus, answerTime != null);
        } catch (Exception e) {
            log.warn("[Cdr] 外呼结束记录更新失败==>>linkedId={}, error={}", call.getLinkedId(), e.getMessage(), e);
        }
    }

    /** 接通时间：优先 CDR(answer)，其次 start+duration-billsec 反推；DIALSTATUS 不是 ANSWER 一律当未接通 */
    private Date resolveAnswerTime(AgiSupport support, String dialStatus) {
        if (!"ANSWER".equalsIgnoreCase(dialStatus)) {
            return null;
        }
        try {
            String answer = safeVariable(support, "CDR(answer)");
            if (Fc.isNotBlank(answer)) {
                return DateUtil.parse(answer.trim());
            }
            int billsec = Fc.toInt(safeVariable(support, "CDR(billsec)"), 0);
            int duration = Fc.toInt(safeVariable(support, "CDR(duration)"), 0);
            String start = safeVariable(support, "CDR(start)");
            if (billsec > 0 && duration >= billsec && Fc.isNotBlank(start)) {
                return new Date(DateUtil.parse(start.trim()).getTime() + (long) (duration - billsec) * 1000L);
            }
        } catch (Exception e) {
            log.warn("[Cdr] 解析接听时间失败，按挂机时刻兜底==>>error={}", e.getMessage());
        }
        // 已接通但时间取不到：至少别把这条记成未接，否则呼损统计会虚高
        return DateUtil.date();
    }

    /** 未接通时的挂断原因：线路不存在优先，其次看 DIALSTATUS */
    private CallHangStateEnum unansweredState(String dialStatus, EndpointsDO endpoint) {
        if (endpoint == null) {
            return CallHangStateEnum.NOT_EXIST;
        }
        if (Fc.isBlank(dialStatus)) {
            return CallHangStateEnum.UN_ANSWER;
        }
        return switch (dialStatus.toUpperCase()) {
            case "BUSY" -> CallHangStateEnum.BUSY;
            case "NOANSWER" -> CallHangStateEnum.NO_ANSWER;
            case "CANCEL" -> CallHangStateEnum.REJECTED;
            case "CHANUNAVAIL", "CONGESTION" -> CallHangStateEnum.EMPTY;
            default -> CallHangStateEnum.UN_ANSWER;
        };
    }

    private String safeVariable(AgiSupport support, String name) {
        try {
            return support.getVariable(name);
        } catch (Exception e) {
            return null;
        }
    }

    private String safeUniqueId(AgiSupport support) {
        try {
            return support.getUniqueId();
        } catch (Exception e) {
            return null;
        }
    }

    /** 录音标识：AgiHandler 在挂记录时就写进通道变量，这里原样带进 file_id 占位 */
    private String recordId(AgiSupport support) {
        try {
            return support.getVariable(VariableNameEnum.RECORD_ID.getName());
        } catch (Exception e) {
            log.warn("[Cdr] 读取录音标识失败==>>{}", e.getMessage());
            return null;
        }
    }

    /** 中继线路：通道变量没有就留空，列表按空值展示「未知」 */
    private String channelLine(AgiSupport support) {
        try {
            return support.getVariable("CHANNEL_LINE");
        } catch (Exception e) {
            return null;
        }
    }

    private String channelName(AgiSupport support) {
        try {
            return support.channel() == null ? null : support.channel().getName();
        } catch (Exception e) {
            return null;
        }
    }

    private String uniqueIdQuietly(AgiSupport support) {
        try {
            return support.getUniqueId();
        } catch (Exception e) {
            return null;
        }
    }
}
