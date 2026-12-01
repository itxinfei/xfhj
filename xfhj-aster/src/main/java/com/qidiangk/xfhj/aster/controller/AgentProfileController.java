package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.agent.AgentProfileDO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.AgentProfileQueryVO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.ProfilePreviewDTO;
import com.qidiangk.xfhj.aster.pojo.vo.agent.ProfilePreviewVO;
import com.qidiangk.xfhj.aster.service.IAgentProfileService;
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
 * 用户画像模版：提示词里 ${用户画像.模版ID.名称} 的配置入口
 *
 * @author 心飞
 */
@Tag(name = "用户画像模版")
@Validated
@RestController
@RequestMapping("/agent-profile")
@RequiredArgsConstructor
public class AgentProfileController extends BaseController {

    private final IAgentProfileService agentProfileService;

    @Operation(summary = "画像模版分页", description = "支持标题模糊与启用状态筛选")
    @GetMapping("/page")
    public R<Pg<AgentProfileDO>> page(AgentProfileQueryVO query) {
        return R.data(agentProfileService.page(query));
    }

    @Operation(summary = "画像模版详情", description = "含模版正文与姓名占位符，供编辑回填")
    @GetMapping("/{id}")
    public R<AgentProfileDO> detail(@Parameter(description = "模版ID") @PathVariable("id") @NotNull Long id) {
        return R.data(agentProfileService.detail(id));
    }

    @Operation(summary = "新增画像模版")
    @PostMapping
    public R<Boolean> save(@Validated(Validation.Create.class) @RequestBody AgentProfileDO profile) {
        return R.status(agentProfileService.create(profile));
    }

    @Operation(summary = "编辑画像模版", description = "全字段覆盖，模版正文与姓名占位符可清空姓名")
    @PutMapping
    public R<Boolean> update(@Validated(Validation.Update.class) @RequestBody AgentProfileDO profile) {
        return R.status(agentProfileService.update(profile));
    }

    @Operation(summary = "删除画像模版")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "模版ID") @PathVariable("id") @NotNull Long id) {
        return R.status(agentProfileService.delete(id));
    }

    @Operation(summary = "启用/停用画像模版")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "模版ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(agentProfileService.changeEnabled(id, enabled));
    }

    @Operation(summary = "画像模版渲染预览", description = "用样例变量渲染正文，取不到的占位符按运行期口径显示「无」")
    @PostMapping("/{id}/preview")
    public R<ProfilePreviewVO> preview(@Parameter(description = "模版ID") @PathVariable("id") @NotNull Long id,
                                        @Validated @RequestBody(required = false) ProfilePreviewDTO dto) {
        return R.data(agentProfileService.preview(id, dto));
    }
}
