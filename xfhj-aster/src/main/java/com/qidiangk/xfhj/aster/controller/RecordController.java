package com.qidiangk.xfhj.aster.controller;

import com.qidiangk.xfhj.aster.service.ICallInfoService;
import com.qidiangk.xfhj.resource.api.feign.FileClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.R;
import com.qidiangk.xfhj.platform.util.Fc;

import java.util.Arrays;
import java.util.regex.Pattern;

@Slf4j
@Tag(name = "录音接口")
@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/record")
public class RecordController extends BaseController {

    /**
     * recordId 是 Asterisk MixMonitor 的 id，实际形如 {@code 6b08463d051a3438ef6a6266}。
     * 这里只做粗校验，挡住空值、超长和带特殊字符的异常请求，不做严格格式绑定，
     * 避免不同 Asterisk 版本 uniqueid 形态变化时误杀真实录音。
     */
    private static final Pattern RECORD_ID_PATTERN = Pattern.compile("^[0-9a-zA-Z._-]{8,64}$");

    private final FileClient fileClient;
    private final ICallInfoService callInfoService;

    /** 允许调用录音回传的来源 IP，逗号分隔；空值表示不限制（部署漏配时保证录音链路不被堵死） */
    @Value("${asterisk.record.allow-ips:}")
    private String allowIps;

    @SneakyThrows
    @Operation(summary = "录音回传", description = "Asterisk 录音结束后通过 curl 推送完整录音，上传外部存储并回写文件ID；同一录音ID重复上传不会重复落存储")
    @PostMapping(value = "upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Void> upload(@Parameter(description = "录音ID") @RequestParam(value = "recordId", required = true) String recordId,
                          @Parameter(description = "录音文件") @RequestPart("file") MultipartFile file,
                          HttpServletRequest request) {
        String rid = Fc.isBlank(recordId) ? "" : recordId.trim();
        String remote = request.getRemoteAddr();
        log.info("[Record] 收到上传请求==>>remote={}, recordId={}, allowIps={}", remote, rid, allowIps);
        if (!sourceAllowed(remote)) {
            log.warn("[Record] 来源不允许，拒绝上传==>>remote={}, recordId={}", remote, rid);
            return R.fail("来源不允许");
        }
        if (!RECORD_ID_PATTERN.matcher(rid).matches()) {
            log.warn("[Record] 录音ID格式不对，拒绝上传==>>recordId={}", recordId);
            return R.fail("录音ID格式不对");
        }
        if (file == null || file.isEmpty()) {
            log.warn("[Record] 录音文件为空，拒绝上传==>>recordId={}", rid);
            return R.fail("录音文件为空");
        }

        // 幂等：Asterisk 传输超时重试、补传脚本重跑都会拿同一个 recordId 再传一次。
        // 对象已经落过存储就不再写第二份，只重试一次回写，避免堆孤儿文件。
        Long uploaded = callInfoService.getUploadedFileId(rid);
        if (uploaded != null) {
            log.info("[Record] 重复上传，跳过落存储，仅重试回写==>>recordId={}, fileId={}", rid, uploaded);
            callInfoService.saveFile(uploaded, rid);
            return R.ok();
        }

        R<Long> r = fileClient.uploadByte(file.getBytes(), file.getOriginalFilename());
        if (!r.isStatus()) {
            return R.fail(r.getMessage());
        }
        callInfoService.saveFile(r.getData(), rid);
        return R.ok();
    }

    /**
     * 来源 IP 是否在白名单里。接口没有令牌，来源限制是唯一的门。
     */
    private boolean sourceAllowed(String remote) {
        if (Fc.isBlank(allowIps)) {
            return true;
        }
        return Arrays.stream(allowIps.split(","))
                .map(String::trim)
                .filter(Fc::isNotBlank)
                .anyMatch(ip -> ip.equals(remote));
    }

}
