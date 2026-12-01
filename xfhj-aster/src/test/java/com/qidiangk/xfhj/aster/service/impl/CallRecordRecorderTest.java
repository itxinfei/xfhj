package com.qidiangk.xfhj.aster.service.impl;

import cn.hutool.core.date.DateUtil;
import com.qidiangk.xfhj.aster.constants.CallHangStateEnum;
import com.qidiangk.xfhj.aster.constants.CallStateEnum;
import com.qidiangk.xfhj.aster.constants.CallTypeEnum;
import com.qidiangk.xfhj.aster.constants.VariableNameEnum;
import com.qidiangk.xfhj.aster.dbs.dao.cdr.CallInfoDao;
import com.qidiangk.xfhj.aster.dbs.entity.asterisk.EndpointsDO;
import com.qidiangk.xfhj.aster.dbs.entity.cdr.CallInfoDO;
import org.asteriskjava.fastagi.AgiChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.qidiangk.xfhj.aster.internal.agi.fastagi.support.AgiSupport;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 外呼通话记录：拨号先落响铃态，挂机补接通时间与挂断原因。
 *
 * <p>这条链路以前完全不落库，所以两个方法里的每个字段口径都由测试钉住，
 * 免得后面有人"顺手优化"把 {@code Local/xxx@context} 这种通道名写回业务字段。</p>
 */
@ExtendWith(MockitoExtension.class)
class CallRecordRecorderTest {

    @Mock
    private CallInfoDao callInfoDao;

    private CallRecordRecorder recorder;

    @BeforeEach
    void setUp() {
        recorder = new CallRecordRecorder(callInfoDao);
    }

    @Test
    void channelNameIsNotWrittenIntoPhoneOrExtension() {
        AgiSupport support = agi("1701234567.0001", "Local/19999999999@from-internal-00000001;1",
                Map.of(VariableNameEnum.RECORD_ID.getName(), "rec-19999999999"));

        CallInfoDO call = recorder.beginOutbound(support, "19999999999@from-internal", "19999999999@from-internal", null);

        assertNotNull(call);
        assertEquals("19999999999", call.getPhone());
        // 分机必须 2-16 位纯数字，通道名里带 @ 的一律作废，不能写进扩展字段
        assertNull(call.getExtension());
        assertEquals("Local/19999999999@from-internal-00000001;1", call.getChannelName());
        assertNull(call.getChannelLine());
        verify(callInfoDao).save(call);
    }

    @Test
    void validExtensionIsKeptAsIs() {
        AgiSupport support = agi("1701234567.0002", "PJSIP/3002-00000001", Map.of());

        CallInfoDO call = recorder.beginOutbound(support, "13800138000", "3002", null);

        assertNotNull(call);
        assertEquals("3002", call.getExtension());
        assertEquals("13800138000", call.getPhone());
    }

    @Test
    void phoneKeepsOnlyDialableChars() {
        AgiSupport support = agi("1701234567.0003", "PJSIP/3002-00000001", Map.of());

        CallInfoDO call = recorder.beginOutbound(support, "+86 138-0013-8000", "3002", null);

        assertNotNull(call);
        assertEquals("+8613800138000", call.getPhone());
    }

    @Test
    void blankPhoneBecomesNull() {
        AgiSupport support = agi("1701234567.0004", "PJSIP/3002-00000001", Map.of());

        CallInfoDO call = recorder.beginOutbound(support, "   ", "3002", null);

        assertNotNull(call);
        assertNull(call.getPhone());
    }

    @Test
    void skeletonCarriesRingStateAndLineId() {
        AgiSupport support = agi("1701234567.0005", "PJSIP/3002-00000001",
                Map.of(VariableNameEnum.RECORD_ID.getName(), "rec-abc"));

        EndpointsDO line = EndpointsDO.builder().id("88888888").build();
        CallInfoDO call = recorder.beginOutbound(support, "13800138000", "3002", line);

        assertNotNull(call);
        assertEquals(CallTypeEnum.OUT, call.getType());
        assertEquals(CallStateEnum.RING, call.getState());
        assertEquals(Boolean.FALSE, call.getIsTransfer());
        assertEquals("1701234567.0005", call.getLinkedId());
        assertEquals("rec-abc", call.getFileId());
        assertEquals("88888888", call.getChannelLine());
        assertNotNull(call.getCallTime());
    }

    /** 落库失败只告警：外呼不能因为写不了 CDR 就被打断 */
    @Test
    void saveFailureReturnsNullInsteadOfThrowing() {
        AgiSupport support = agi("1701234567.0006", "PJSIP/3002-00000001", Map.of());
        when(callInfoDao.save(any())).thenThrow(new IllegalStateException("db down"));

        assertNull(recorder.beginOutbound(support, "13800138000", "3002", null));
    }

    @Test
    void answeredCallGetsAnswerTimeAndNormalHangup() {
        String answer = "2026-11-27 19:24:48";
        AgiSupport support = variables(Map.of("DIALSTATUS", "ANSWER", "CDR(answer)", answer));
        CallInfoDO call = inProgress();

        recorder.finishOutbound(call, support, line("88888888"));

        assertEquals(CallStateEnum.HANG, call.getState());
        assertEquals(CallHangStateEnum.NORMALLY, call.getHangupState());
        assertEquals("agent", call.getHangupUser());
        assertEquals(DateUtil.parse(answer), call.getAnswerTime());
        assertNotNull(call.getHangupTime());
        verify(callInfoDao).updateById(call);
    }

    /** CDR(answer) 取不到时用 start + (duration - billsec) 反推，把振铃那段时间从通话时长里减掉 */
    @Test
    void answerTimeFallsBackToStartPlusRingDuration() {
        String start = "2026-11-27 19:24:48";
        AgiSupport support = variables(Map.of(
                "DIALSTATUS", "ANSWER",
                "CDR(start)", start,
                "CDR(duration)", "30",
                "CDR(billsec)", "8"));
        CallInfoDO call = inProgress();

        recorder.finishOutbound(call, support, line("88888888"));

        Date expected = new Date(DateUtil.parse(start).getTime() + 22L * 1000L);
        assertEquals(expected, call.getAnswerTime());
        assertEquals(CallHangStateEnum.NORMALLY, call.getHangupState());
    }

    /** 已接通但时间一个都拿不到时，宁可记成挂机时刻也不能记成未接，否则呼损统计虚高 */
    @Test
    void answeredWithoutAnyTimeIsStillNotUnanswered() {
        AgiSupport support = variables(Map.of("DIALSTATUS", "ANSWER"));
        CallInfoDO call = inProgress();

        recorder.finishOutbound(call, support, line("88888888"));

        assertNotNull(call.getAnswerTime());
        assertEquals(CallHangStateEnum.NORMALLY, call.getHangupState());
    }

    static Stream<Arguments> unansweredMatrix() {
        return Stream.of(
                Arguments.of("BUSY", CallHangStateEnum.BUSY),
                Arguments.of("busy", CallHangStateEnum.BUSY),
                Arguments.of("NOANSWER", CallHangStateEnum.NO_ANSWER),
                Arguments.of("CANCEL", CallHangStateEnum.REJECTED),
                Arguments.of("CHANUNAVAIL", CallHangStateEnum.EMPTY),
                Arguments.of("CONGESTION", CallHangStateEnum.EMPTY),
                Arguments.of("", CallHangStateEnum.UN_ANSWER),
                Arguments.of("UNKNOWN", CallHangStateEnum.UN_ANSWER)
        );
    }

    @ParameterizedTest(name = "DIALSTATUS={0} → {1}")
    @MethodSource("unansweredMatrix")
    void dialStatusMapsToHangupState(String dialStatus, CallHangStateEnum expected) {
        AgiSupport support = variables(Map.of("DIALSTATUS", dialStatus));
        CallInfoDO call = inProgress();

        recorder.finishOutbound(call, support, line("88888888"));

        assertNull(call.getAnswerTime());
        assertEquals(expected, call.getHangupState());
        assertEquals(CallStateEnum.HANG, call.getState());
    }

    /** 线路对象都拿不到，说明这通外呼压根没线路可用，优先级高于 DIALSTATUS */
    @Test
    void missingLineWinsOverDialStatus() {
        AgiSupport support = variables(Map.of("DIALSTATUS", "BUSY"));
        CallInfoDO call = inProgress();

        recorder.finishOutbound(call, support, null);

        assertEquals(CallHangStateEnum.NOT_EXIST, call.getHangupState());
        assertNull(call.getAnswerTime());
    }

    @Test
    void nullCallIsNoop() {
        recorder.finishOutbound(null, mock(AgiSupport.class), line("88888888"));
        verifyNoInteractions(callInfoDao);
    }

    @Test
    void updateFailureDoesNotPropagate() {
        AgiSupport support = variables(Map.of("DIALSTATUS", "ANSWER"));
        CallInfoDO call = inProgress();
        when(callInfoDao.updateById(any())).thenThrow(new IllegalStateException("db down"));

        assertDoesNotThrow(() -> recorder.finishOutbound(call, support, line("88888888")));
        // 字段在 updateById 之前就写好了，落库失败也不该把这条记成未接
        assertNotNull(call.getAnswerTime());
        assertEquals(CallHangStateEnum.NORMALLY, call.getHangupState());
    }

    private static CallInfoDO inProgress() {
        return new CallInfoDO()
                .setType(CallTypeEnum.OUT)
                .setPhone("13800138000")
                .setExtension("3002")
                .setLinkedId("1701234567.0001")
                .setState(CallStateEnum.RING);
    }

    private static EndpointsDO line(String id) {
        return EndpointsDO.builder().id(id).build();
    }

    /** 拨号前：通道、uniqueid、录音标识都从 AGI 通道读 */
    private static AgiSupport agi(String uniqueId, String channelName, Map<String, String> variables) {
        AgiSupport support = mock(AgiSupport.class);
        AgiChannel channel = mock(AgiChannel.class);
        when(channel.getName()).thenReturn(channelName);
        when(support.channel()).thenReturn(channel);
        when(support.getUniqueId()).thenReturn(uniqueId);
        when(support.getVariable(any())).thenAnswer(invocation -> variables.get((String) invocation.getArgument(0)));
        return support;
    }

    /** 挂机后：只读 CDR 变量 */
    private static AgiSupport variables(Map<String, String> variables) {
        AgiSupport support = mock(AgiSupport.class);
        Map<String, String> copy = new HashMap<>(variables);
        when(support.getVariable(any())).thenAnswer(invocation -> copy.get((String) invocation.getArgument(0)));
        return support;
    }
}
