package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.pojo.vo.monitor.RealtimeMonitorVO;
import com.qidiangk.xfhj.aster.service.ICallMonitorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.R;

/**
 * 主管实时监控。
 * <p>类名带 Call 前缀，避免与底座 {@code top.jpower.core...log.controller.monitor.MonitorController}
 * 的默认 Bean 名（monitorController）冲突。</p>
 *
 * @author 心飞
 */
@Tag(name = "实时监控")
@Validated
@RestController
@RequestMapping("/monitor")
@RequiredArgsConstructor
public class CallMonitorController extends BaseController {

    private final ICallMonitorService callMonitorService;

    @Operation(summary = "强制挂断 AI 会话", description = "按通道名找到进程内在途实时会话并立即挂断；会话不存在时返回 false")
    @PostMapping("/session/hangup")
    public R<Boolean> hangupSession(@Parameter(description = "Asterisk 通道名", required = true)
                                    @RequestParam("channel") String channel) {
        return R.status(callMonitorService.hangupSession(channel));
    }

    @Operation(summary = "实时快照", description = "坐席/队列状态 + 进程内 AI 实时会话；只读快照，前端 10-20 秒轮询")
    @GetMapping("/realtime")
    public R<RealtimeMonitorVO> realtime() {
        return R.data(callMonitorService.realtime());
    }
}
