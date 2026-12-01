package com.qidiangk.xfhj.maxkb.controller;

import com.qidiangk.xfhj.maxkb.pojo.vo.SelectVO;
import com.qidiangk.xfhj.maxkb.service.IRobotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.qidiangk.xfhj.platform.controller.BaseController;
import com.qidiangk.xfhj.platform.rsp.R;

import java.util.List;

/**
 * 智能体控制器
 *
 * @author mr.g
 */
@Tag(name = "智能体")
@RestController
@RequestMapping("/robot")
@RequiredArgsConstructor
public class RobotController extends BaseController {

    private final IRobotService agentService;

    @GetMapping("select")
    @Operation(summary = "下拉列表")
    public R<List<SelectVO>> select() {
        return R.data(agentService.select());
    }

}
