package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.quality.QualityInspectDO;
import com.qidiangk.xfhj.aster.dbs.entity.quality.QualitySettingDO;
import com.qidiangk.xfhj.aster.pojo.vo.quality.QualityInspectQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.quality.QualitySummaryVO;
import com.qidiangk.xfhj.aster.service.ICallQualityService;
import com.qidiangk.xfhj.common.validated.group.Validation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

/**
 * 录音质检：对通话录音按固定五项打分并留痕
 *
 * @author 心飞
 */
@Tag(name = "录音质检")
@Validated
@RestController
@RequestMapping("/quality")
@RequiredArgsConstructor
public class CallQualityController extends BaseController {

    private final ICallQualityService callQualityService;

    @Operation(summary = "质检分页", description = "支持按通话ID、分机号、等级、质检人筛选")
    @GetMapping("/page")
    public R<Pg<QualityInspectDO>> page(QualityInspectQueryVO query) {
        return R.data(callQualityService.page(query));
    }

    @Operation(summary = "质检汇总", description = "按质检时间区间统计总量、等级分布、五项均分与质检人工作量；时间格式 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss")
    @GetMapping("/summary")
    public R<QualitySummaryVO> summary(
            @Parameter(description = "开始时间") @RequestParam(value = "beginTime", required = false) String beginTime,
            @Parameter(description = "结束时间") @RequestParam(value = "endTime", required = false) String endTime) {
        return R.data(callQualityService.summary(beginTime, endTime));
    }

    @Operation(summary = "质检详情")
    @GetMapping("/{id}")
    public R<QualityInspectDO> detail(@Parameter(description = "质检记录ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callQualityService.detail(id));
    }

    @Operation(summary = "新建质检", description = "通话必须存在；5 项各 0-20 分，totalScore 与 level 由服务端计算；一条通话只能有一条有效质检")
    @PostMapping
    public R<Boolean> save(@Validated(Validation.Create.class) @RequestBody QualityInspectDO inspect) {
        return R.status(callQualityService.create(inspect));
    }

    @Operation(summary = "编辑质检")
    @PutMapping
    public R<Boolean> update(@Validated(Validation.Update.class) @RequestBody QualityInspectDO inspect) {
        return R.status(callQualityService.update(inspect));
    }

    @Operation(summary = "删除质检")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "质检记录ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callQualityService.delete(id));
    }

    @Operation(summary = "质检设置", description = "读当前租户的自动质检设置：开关、质检模型、文本来源、署名、时长门槛、评分要求")
    @GetMapping("/setting")
    public R<QualitySettingDO> setting() {
        return R.data(callQualityService.getSetting());
    }

    @Operation(summary = "保存质检设置", description = "换质检模型、开关自动质检、改评分要求都走这里，不用改代码")
    @PutMapping("/setting")
    public R<Boolean> saveSetting(@RequestBody QualitySettingDO setting) {
        return R.status(callQualityService.saveSetting(setting));
    }

    @Operation(summary = "AI 质检", description = "对指定通话按当前设置里的模型自动打分；已有质检记录时不覆盖，返回提示")
    @PostMapping("/auto/{callId}")
    public R<QualityInspectDO> autoInspect(@Parameter(description = "通话记录ID") @PathVariable("callId") @NotNull Long callId) {
        return R.data(callQualityService.autoInspect(callId));
    }
}
