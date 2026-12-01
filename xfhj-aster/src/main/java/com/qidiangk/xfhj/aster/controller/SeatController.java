package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.constants.SeatStatusEnum;
import com.qidiangk.xfhj.aster.dbs.entity.seat.CallSeatDO;
import com.qidiangk.xfhj.aster.pojo.vo.seat.ExtensionCredentialVO;
import com.qidiangk.xfhj.aster.pojo.vo.seat.SeatQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.seat.SeatWorkbenchVO;
import com.qidiangk.xfhj.aster.pojo.vo.seat.SipClientProfileVO;
import com.qidiangk.xfhj.aster.service.ICallSeatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

/**
 * 人工坐席管理
 *
 * @author 心飞
 */
@Tag(name = "坐席管理")
@Validated
@RestController
@RequestMapping("/seat")
@RequiredArgsConstructor
public class SeatController extends BaseController {

    private final ICallSeatService callSeatService;

    @Operation(summary = "坐席分页")
    @GetMapping("/page")
    public R<Pg<CallSeatDO>> page(SeatQueryVO query) {
        return R.data(callSeatService.page(query));
    }

    @Operation(summary = "坐席详情")
    @GetMapping("/{id}")
    public R<CallSeatDO> detail(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callSeatService.getById(id));
    }

    @Operation(summary = "新增坐席")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody CallSeatDO seat) {
        return R.status(callSeatService.create(seat));
    }

    @Operation(summary = "编辑坐席")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallSeatDO seat) {
        return R.status(callSeatService.updateSeat(seat));
    }

    @Operation(summary = "解除坐席与系统用户的绑定", description = "实体更新会忽略 null，解绑只能走这个接口")
    @PostMapping("/{id}/unbind-user")
    public R<Boolean> unbindUser(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callSeatService.unbindUser(id));
    }

    @Operation(summary = "删除坐席", description = "同时回收该坐席分机在 Asterisk 的端点与认证")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callSeatService.delete(id));
    }

    @Operation(summary = "切换坐席状态")
    @PostMapping("/{id}/status")
    public R<Boolean> changeStatus(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id,
                                   @Parameter(description = "状态 0:离线 1:空闲 2:通话中 3:小休 4:话后处理")
                                   @RequestParam("status") @NotNull Integer status) {
        return R.status(callSeatService.changeStatus(id, SeatStatusEnum.valueOf(status)));
    }

    @Operation(summary = "坐席工作台看板", description = "坐席在岗状态、今日话务量、技能组队列人数，前端轮询")
    @GetMapping("/workbench/board")
    public R<SeatWorkbenchVO> board() {
        return R.data(callSeatService.board());
    }

    @Operation(summary = "坐席签入", description = "离线且已绑定分机才能签入，签入后置为空闲")
    @PostMapping("/workbench/{id}/check-in")
    public R<Boolean> checkIn(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callSeatService.checkIn(id));
    }

    @Operation(summary = "坐席签出", description = "通话中不允许签出，签出后置为离线")
    @PostMapping("/workbench/{id}/check-out")
    public R<Boolean> checkOut(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callSeatService.checkOut(id));
    }

    @Operation(summary = "恢复空闲", description = "小休或话后处理结束后回到空闲")
    @PostMapping("/workbench/{id}/resume")
    public R<Boolean> resume(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callSeatService.resume(id));
    }

    @Operation(summary = "绑定分机", description = "写入 ps_aors / ps_auths / ps_endpoints 后返回注册凭据")
    @PostMapping("/{id}/bind-extension")
    public R<ExtensionCredentialVO> bindExtension(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id,
                                                  @Parameter(description = "分机号，2-16 位数字")
                                                  @RequestParam("extension") @NotBlank String extension) {
        return R.data(callSeatService.bindExtension(id, extension));
    }

    @Operation(summary = "查询分机注册凭据")
    @GetMapping("/{id}/extension")
    public R<ExtensionCredentialVO> extensionCredential(
            @Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callSeatService.getExtensionCredential(id));
    }

    @PostMapping("/{id}/client-profile")
    public R<SipClientProfileVO> clientProfile(
            @Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callSeatService.getSipClientProfile(id));
    }

    @Operation(summary = "重置分机密码", description = "重建 ps_auths 记录并返回新密码，旧密码立即失效")
    @PostMapping("/{id}/reset-password")
    public R<ExtensionCredentialVO> resetPassword(@Parameter(description = "坐席ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callSeatService.resetExtensionPassword(id));
    }
}
