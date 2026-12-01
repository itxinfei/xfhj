package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.pojo.dto.CallControlOriginateDTO;
import com.qidiangk.xfhj.aster.pojo.dto.CallControlTransferDTO;
import com.qidiangk.xfhj.aster.pojo.dto.CallControlConsultDTO;
import com.qidiangk.xfhj.aster.pojo.vo.call.CallControlCallVO;
import com.qidiangk.xfhj.aster.pojo.vo.call.CallControlEventPageVO;
import com.qidiangk.xfhj.aster.service.ICallControlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.R;

import java.io.IOException;
import java.util.List;

/**
 * 呼叫控制。
 * <p>
 * 供业务系统/CRM 点击外呼：先振铃坐席，坐席接听后自动拨叫目标并桥接。
 *
 * @author 心飞
 */
@Tag(name = "呼叫控制")
@Validated
@RestController
@RequestMapping("/call-control")
@RequiredArgsConstructor
public class CallControlController extends BaseController {

    private final ICallControlService callControlService;

    @Operation(summary = "点击外呼", description = "先振铃坐席终端，坐席接听后拨叫 target；返回 callId 用于挂断和事件关联")
    @PostMapping("/originate")
    public R<CallControlCallVO> originate(@Valid @RequestBody CallControlOriginateDTO request) {
        return R.data(callControlService.originate(request));
    }

    @Operation(summary = "挂断", description = "按 callId 挂断坐席与被叫两路；服务端会话丢失时可用 channel 直接挂断")
    @PostMapping("/{callId}/hangup")
    public R<CallControlCallVO> hangup(@Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId,
                                       @Parameter(description = "可选，直接指定 Asterisk 通道名")
                                       @RequestParam(value = "channel", required = false) String channel) {
        return R.data(callControlService.hangup(callId, channel));
    }

    @Operation(summary = "盲转", description = "把被叫腿重定向到 target，并挂断坐席腿；仅已接通的通话可转接")
    @PostMapping("/{callId}/transfer")
    public R<CallControlCallVO> transfer(
            @Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId,
            @Valid @RequestBody CallControlTransferDTO request) {
        return R.data(callControlService.transfer(callId, request));
    }

    @Operation(summary = "咨询转", description = "客户听保持音乐，坐席先与被咨询方通话；完成或取消由后续接口决定")
    @PostMapping("/{callId}/consult")
    public R<CallControlCallVO> consult(
            @Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId,
            @Valid @RequestBody CallControlConsultDTO request) {
        return R.data(callControlService.consult(callId, request));
    }

    @Operation(summary = "完成咨询转", description = "客户转入临时会议，坐席退出，客户与被咨询方继续通话")
    @PostMapping("/{callId}/consult/complete")
    public R<CallControlCallVO> completeConsult(
            @Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId) {
        return R.data(callControlService.completeConsult(callId));
    }

    @Operation(summary = "取消咨询", description = "挂断被咨询方，坐席与客户恢复原来的两方通话")
    @PostMapping("/{callId}/consult/cancel")
    public R<CallControlCallVO> cancelConsult(
            @Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId) {
        return R.data(callControlService.cancelConsult(callId));
    }

    @Operation(summary = "三方会议", description = "客户、坐席、第三方进入同一个临时会议")
    @PostMapping("/{callId}/conference")
    public R<CallControlCallVO> conference(
            @Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId,
            @Valid @RequestBody CallControlConsultDTO request) {
        return R.data(callControlService.conference(callId, request));
    }

    @Operation(summary = "结束会议", description = "挂断第三方，把坐席与客户恢复成普通两方通话")
    @PostMapping("/{callId}/conference/end")
    public R<CallControlCallVO> endConference(
            @Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId) {
        return R.data(callControlService.endConference(callId));
    }

    @Operation(summary = "通话事件 SSE", description = "长连接推送 AMI 通话事件；浏览器用 Authorization: jpower <token> 订阅")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void stream(HttpServletRequest request, HttpServletResponse response) throws IOException {
        callControlService.stream(request, response);
    }

    @Operation(summary = "保持", description = "客户听等待音乐、坐席静默，两条腿同时重定向；来电与点击外呼都可用")
    @PostMapping("/{callId}/hold")
    public R<CallControlCallVO> hold(@Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId) {
        return R.data(callControlService.hold(callId));
    }

    @Operation(summary = "恢复", description = "退出保持并重新桥接；必须先 hold")
    @PostMapping("/{callId}/unhold")
    public R<CallControlCallVO> unhold(@Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId) {
        return R.data(callControlService.unhold(callId));
    }

    @Operation(summary = "监听", description = "监听 listen / 耳语 whisper / 强插 barge；先振铃主管终端，接听后进入")
    @PostMapping("/{callId}/monitor")
    public R<CallControlCallVO> monitor(
            @Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId,
            @Parameter(description = "模式 listen/whisper/barge") @RequestParam(value = "mode", defaultValue = "listen") String mode,
            @Parameter(description = "主管坐席ID") @RequestParam("supervisorSeat") @NotNull Long supervisorSeat) {
        return R.data(callControlService.monitor(callId, mode, supervisorSeat));
    }

    @Operation(summary = "坐席在途通话", description = "呼入通话没有 Originate 会话，按坐席从 Asterisk 通道反查；seatId 为空时返回全部活动会话")
    @GetMapping("/live")
    public R<List<CallControlCallVO>> live(
            @Parameter(description = "坐席ID，可不传") @RequestParam(value = "seatId", required = false) Long seatId) {
        return R.data(callControlService.live(seatId));
    }

    @Operation(summary = "活动通话", description = "默认只返回未结束会话；includeEnded=true 返回保留的最近会话")
    @GetMapping("/calls")
    public R<List<CallControlCallVO>> calls(
            @Parameter(description = "是否包含已结束会话")
            @RequestParam(value = "includeEnded", defaultValue = "false") boolean includeEnded) {
        return R.data(callControlService.calls(includeEnded));
    }

    @Operation(summary = "通话详情")
    @GetMapping("/calls/{callId}")
    public R<CallControlCallVO> call(@Parameter(description = "呼叫ID") @PathVariable("callId") @NotNull String callId) {
        return R.data(callControlService.call(callId));
    }

    @Operation(summary = "AMI 事件增量", description = "客户端按 afterId 轮询；首次传 0，返回 lastId 作为下一次 afterId")
    @GetMapping("/events")
    public R<CallControlEventPageVO> events(
            @Parameter(description = "上次返回的 lastId")
            @RequestParam(value = "afterId", defaultValue = "0") long afterId,
            @Parameter(description = "本页最多返回条数，1-200")
            @RequestParam(value = "limit", defaultValue = "50") int limit) {
        return R.data(callControlService.events(afterId, limit));
    }
}

