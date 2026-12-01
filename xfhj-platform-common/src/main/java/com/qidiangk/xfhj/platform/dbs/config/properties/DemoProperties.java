package com.qidiangk.xfhj.platform.dbs.config.properties;


import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 演示环境配置
 *
 * @author mr.g
 */
@Data
@ConfigurationProperties(prefix = "jpower.demo")
public class DemoProperties {

    /** 是否开启 **/
    private boolean enable = false;

    /** 不拦截的接口 **/
    private List<String> skipUrl = new ArrayList<>();

    /**
     * 非 Web 请求场景（定时任务、后台线程、MQ 消费等）是否放行数据修改。
     * <br/>
     * true：仅拦截来自 Web 接口的修改，非 Web 场景正常执行；
     * <br/>
     * false：非 Web 场景同样拦截。
     **/
    private boolean allowNonWeb = true;
}
