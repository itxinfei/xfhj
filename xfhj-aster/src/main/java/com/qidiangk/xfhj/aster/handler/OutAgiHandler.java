package com.qidiangk.xfhj.aster.handler;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import com.qidiangk.xfhj.aster.constants.VariableNameEnum;
import com.qidiangk.xfhj.aster.dbs.dao.asterisk.EndpointsDao;
import com.qidiangk.xfhj.aster.dbs.entity.asterisk.EndpointsDO;
import com.qidiangk.xfhj.aster.dbs.entity.cdr.CallInfoDO;
import com.qidiangk.xfhj.aster.handler.service.AgiSupportImpl;
import com.qidiangk.xfhj.aster.service.IProcessService;
import com.qidiangk.xfhj.aster.service.impl.CallRecordRecorder;
import com.qidiangk.xfhj.aster.utils.AsteriskChannelName;
import com.qidiangk.xfhj.aster.utils.RecordUtil;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.asteriskjava.fastagi.AgiException;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.agi.annotation.Agi;
import com.qidiangk.xfhj.aster.internal.agi.fastagi.AgiAbstractScript;
import com.qidiangk.xfhj.aster.internal.agi.fastagi.support.AgiSupport;
import com.qidiangk.xfhj.aster.internal.properties.AsteriskMediaProperties;
import com.qidiangk.xfhj.aster.internal.utils.AgiContext;
import com.qidiangk.xfhj.platform.deploy.property.JpowerProperties;
import com.qidiangk.xfhj.platform.util.Fc;

import static com.qidiangk.xfhj.aster.constants.ConstantUtil.ONLINE_AGENT;
import static com.qidiangk.xfhj.aster.constants.VariableNameEnum.LINE_ID;

/**
 * 分级外呼处理
 *
 * @author mr.g
 */
@Slf4j
@Agi(value = "callout.agi", support = AgiSupportImpl.class)
@Component
@RequiredArgsConstructor
public class OutAgiHandler extends AgiAbstractScript {

    private final IProcessService processService;
    private final RedissonClient redissonClient;
    private final EndpointsDao endpointsDao;
    private final JpowerProperties jpowerProperties;
    private final AsteriskMediaProperties mediaProperties;
    private final CallRecordRecorder callRecordRecorder;

    @Override
    public void hangup(AgiSupport agiSupport) {
    }

    @Override
    @SneakyThrows(AgiException.class)
    public void service(AgiSupport agiSupport) {

        AgiContext.cache(agiSupport.channel()).put("timestart", DateUtil.date());

        // 开始录音
        String mixMonitorId = agiSupport.mixMonitor(RecordUtil.getServerRecord());
        agiSupport.setVariable(VariableNameEnum.RECORD_ID.getName(), mixMonitorId);

        // 获取到线路ID
        String lineId = agiSupport.getVariable(LINE_ID.getName());
        EndpointsDO endpointsDO = Fc.isBlank(lineId) ? getLine(agiSupport) : endpointsDao.getById(lineId);

        // 外呼通话记录：拨号前落一条响铃态，挂机后补齐接听时间与挂断原因；
        // 以前外呼完全不落库，通话记录/质检/报表都查不到，录音回传也没地方关联
        String seatExtension = AsteriskChannelName.endpointOf(agiSupport.channel().getName());
        CallInfoDO callRecord = callRecordRecorder.beginOutbound(agiSupport, agiSupport.getPhone(), seatExtension, endpointsDO);
        try {
            if (endpointsDO != null) {

                String phone = StrUtil.concat(true, endpointsDO.getPrefix(), agiSupport.getPhone());
                if (processService.isPhoneZero(agiSupport.getPhone(), endpointsDO)) {
                    phone = "0" + phone;
                }

                // 外呼号码设置
                log.info("外呼号码=={}, 处理后的号码: {}, 外呼显示号码=={}", agiSupport.getPhone(), phone, endpointsDO.getCallerid());

                // 实现外呼
                agiSupport.channel().dial("PJSIP/" + phone + "@" + endpointsDO.getId(), Fc.toInt(endpointsDO.getWaitAnswerSeconds(), 60), "g");
            } else {
                log.error("未找到线路ID: {}", lineId);
            }
        } finally {
            callRecordRecorder.finishOutbound(callRecord, agiSupport, endpointsDO);
        }
    }

    /**
     * 获取线路人工外呼时候的线路
     *
     * @param agiSupport
     * @return
     */
    private EndpointsDO getLine(AgiSupport agiSupport) {
        String attend = AsteriskChannelName.endpointOf(agiSupport.channel().getName());
        String lineId = Fc.toStr(redissonClient.getMap(ONLINE_AGENT).get(attend));
        if (Fc.isBlank(lineId)) {
            log.info("未获取到当前坐席的选中线路=={}, {}", attend, lineId);
            lineId = processService.getLimit1Line();
            if (Fc.isBlank(lineId)) {
                log.error("未创建线路，请先创建线路...{}", attend);
                return null;
            }
        }
        return endpointsDao.getById(lineId);
    }
}
