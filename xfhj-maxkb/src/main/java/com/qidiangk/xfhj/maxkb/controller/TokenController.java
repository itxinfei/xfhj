package com.qidiangk.xfhj.maxkb.controller;

import cn.hutool.core.util.StrUtil;
import com.qidiangk.xfhj.maxkb.config.property.MaxKBProperty;
import com.qidiangk.xfhj.maxkb.service.ITokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.R;
import com.qidiangk.xfhj.platform.util.ChainMap;

import java.util.Map;

/**
 * @author mr.g
 */
@Tag(name = "Token")
@RestController
@RequestMapping("/token")
@RequiredArgsConstructor
public class TokenController extends BaseController {

    private final ITokenService tokenService;
    private final MaxKBProperty maxKBProperty;

    @GetMapping
    @Operation(summary = "获取Token")
    public R<Map<String, String>> token() {
        return R.data(ChainMap.<String, String>create()
                .put("baseUrl", StrUtil.removeAllSuffix(StrUtil.blankToDefault(maxKBProperty.getExternalBaseUrl(), maxKBProperty.getBaseUrl()), "/"))
                .put("token", tokenService.getToken(true))
                .build());
    }

}
