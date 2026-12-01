package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.cdr.CallInfoDO;
import com.qidiangk.xfhj.aster.dbs.entity.cdr.CallInfoDetailDO;
import com.qidiangk.xfhj.aster.dbs.entity.cdr.CallTransferInfoDO;
import com.qidiangk.xfhj.aster.pojo.vo.cdr.CdrDetailVO;
import com.qidiangk.xfhj.aster.pojo.vo.cdr.CdrDimensionStatVO;
import com.qidiangk.xfhj.aster.pojo.vo.cdr.CdrQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.cdr.CdrRecordingVO;
import com.qidiangk.xfhj.aster.pojo.vo.cdr.CdrStatsVO;
import com.qidiangk.xfhj.aster.service.ICallCdrService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 通话记录与录音查询
 *
 * @author 心飞
 */
@Tag(name = "通话记录")
@Validated
@RestController
@RequestMapping("/cdr")
@RequiredArgsConstructor
public class CdrController extends BaseController {

    private final ICallCdrService callCdrService;

    @Operation(summary = "通话记录分页", description = "只读查询，数据由 Asterisk 呼叫链路写入。时间支持 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss")
    @GetMapping("/page")
    public R<Pg<CallInfoDO>> page(CdrQueryVO query) {
        return R.data(callCdrService.page(query));
    }

    @Operation(summary = "通话概览统计", description = "按天统计通话量、接通率、AI 完成率与平均时长；不传日期取今天")
    @GetMapping("/stats")
    public R<CdrStatsVO> stats(@Parameter(description = "统计日期 yyyy-MM-dd")
                               @RequestParam(value = "date", required = false) String date) {
        return R.data(callCdrService.stats(date));
    }

    @Operation(summary = "坐席/线路维度报表",
            description = "dimension=seat 按最后处理分机聚合，dimension=line 按中继线路聚合；筛选条件与 /cdr/page 一致，最多返回 200 个维度行")
    @GetMapping("/report")
    public R<List<CdrDimensionStatVO>> report(
            @Parameter(description = "维度 seat 或 line") @RequestParam(value = "dimension", defaultValue = "seat") String dimension,
            CdrQueryVO query) {
        return R.data(callCdrService.report(dimension, query));
    }

    @Operation(summary = "导出通话记录", description = "按当前筛选条件导出 CSV（UTF-8 BOM），单次最多 2 万行")
    @GetMapping("/export")
    public void export(CdrQueryVO query, HttpServletResponse response) throws IOException {
        byte[] data = callCdrService.exportCsv(query);
        String fileName = "通话记录_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmm")) + ".csv";
        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20"));
        response.setContentLength(data.length);
        response.getOutputStream().write(data);
        response.flushBuffer();
    }

    @Operation(summary = "通话记录详情", description = "包含对话明细与转接链路")
    @GetMapping("/{id}")
    public R<CdrDetailVO> detail(@Parameter(description = "通话记录ID")
                                 @PathVariable("id") @NotNull Long id) {
        return R.data(callCdrService.detail(id));
    }

    @Operation(summary = "对话明细", description = "type 0 用户、1 客服、2 转接客服")
    @GetMapping("/{id}/messages")
    public R<List<CallInfoDetailDO>> messages(@Parameter(description = "通话记录ID")
                                              @PathVariable("id") @NotNull Long id) {
        return R.data(callCdrService.messages(id));
    }

    @Operation(summary = "转接链路", description = "按开始时间正序")
    @GetMapping("/{id}/transfers")
    public R<List<CallTransferInfoDO>> transfers(@Parameter(description = "通话记录ID")
                                                 @PathVariable("id") @NotNull Long id) {
        return R.data(callCdrService.transfers(id));
    }

    @Operation(summary = "录音标识", description = "数字 fileId 返回文件服务相对地址，Asterisk 本地路径只返回原值")
    @GetMapping("/{id}/recording")
    public R<CdrRecordingVO> recording(@Parameter(description = "通话记录ID")
                                       @PathVariable("id") @NotNull Long id) {
        return R.data(callCdrService.recording(id));
    }
}
