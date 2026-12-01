package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.dbs.entity.media.CallVoiceFileDO;
import com.qidiangk.xfhj.aster.pojo.vo.media.VoiceDispatchVO;
import com.qidiangk.xfhj.aster.pojo.vo.media.VoiceFileQueryVO;
import com.qidiangk.xfhj.aster.service.ICallVoiceFileService;
import com.qidiangk.xfhj.resource.api.feign.FileClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;

import java.util.List;

/**
 * 语音文件管理
 *
 * @author 心飞
 */
@Tag(name = "语音文件管理")
@Validated
@RestController
@RequestMapping("/voice")
@RequiredArgsConstructor
public class VoiceFileController extends BaseController {

    private final ICallVoiceFileService callVoiceFileService;
    private final FileClient fileClient;

    @Operation(summary = "语音文件分页")
    @GetMapping("/page")
    public R<Pg<CallVoiceFileDO>> page(VoiceFileQueryVO query) {
        return R.data(callVoiceFileService.page(query));
    }

    @Operation(summary = "启用中的语音文件列表", description = "可按用途过滤，供排队音/转坐席音/IVR 放音选择")
    @GetMapping("/list")
    public R<List<CallVoiceFileDO>> list(@Parameter(description = "用途 0:通用 1:排队音 2:转坐席音 3:IVR 放音，缺省取全部")
                                         @RequestParam(value = "purpose", required = false) Integer purpose) {
        return R.data(callVoiceFileService.listEnabled(purpose));
    }

    @Operation(summary = "语音下发清单", description = "PBX 侧拉取脚本用：返回启用语音的外链与落地路径，逐条失败不中断整个清单")
    @GetMapping("/dispatch")
    public R<List<VoiceDispatchVO>> dispatch() {
        List<CallVoiceFileDO> files = callVoiceFileService.listEnabled(null);
        List<VoiceDispatchVO> result = new java.util.ArrayList<>();
        for (CallVoiceFileDO file : files) {
            VoiceDispatchVO item = new VoiceDispatchVO();
            item.setVoiceId(file.getId());
            item.setName(file.getName());
            item.setPurpose(file.getPurpose() == null ? null : file.getPurpose().getValue());
            item.setFormat(file.getFormat());
            item.setFileId(file.getFileId());
            String ext = file.getFormat() == null ? "" : file.getFormat().trim().toLowerCase();
            // Asterisk 播放时不带扩展名，用 fileId 当文件名，避免中文名在不同系统上编码不一致
            item.setTargetPath("/data/voice/" + file.getFileId() + (ext.isEmpty() ? "" : "." + ext));
            try {
                R<String> url = fileClient.fileUrl(file.getFileId());
                if (url.isStatus()) {
                    item.setUrl(url.getData());
                } else {
                    item.setError("取外链失败：" + url.getMessage());
                }
            } catch (Exception e) {
                // 资源服务没起来时不能让整份清单 500——PBX 侧按 error 项跳过即可
                item.setError("取外链异常：" + e.getMessage());
            }
            result.add(item);
        }
        return R.data(result);
    }

    @Operation(summary = "语音文件详情")
    @GetMapping("/{id}")
    public R<CallVoiceFileDO> detail(@Parameter(description = "语音文件ID") @PathVariable("id") @NotNull Long id) {
        return R.data(callVoiceFileService.getById(id));
    }

    @Operation(summary = "新增语音文件")
    @PostMapping
    public R<Boolean> save(@Valid @RequestBody CallVoiceFileDO voiceFile) {
        return R.status(callVoiceFileService.create(voiceFile));
    }

    @Operation(summary = "编辑语音文件")
    @PutMapping
    public R<Boolean> update(@Valid @RequestBody CallVoiceFileDO voiceFile) {
        return R.status(callVoiceFileService.updateVoiceFile(voiceFile));
    }

    @Operation(summary = "删除语音文件")
    @DeleteMapping("/{id}")
    public R<Boolean> remove(@Parameter(description = "语音文件ID") @PathVariable("id") @NotNull Long id) {
        return R.status(callVoiceFileService.delete(id));
    }

    @Operation(summary = "启用/停用语音文件")
    @PostMapping("/{id}/enabled")
    public R<Boolean> changeEnabled(@Parameter(description = "语音文件ID") @PathVariable("id") @NotNull Long id,
                                    @Parameter(description = "是否启用") @RequestParam("enabled") @NotNull Boolean enabled) {
        return R.status(callVoiceFileService.changeEnabled(id, enabled));
    }
}
