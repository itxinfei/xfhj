package com.qidiangk.xfhj.aster.tripartite;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonValue;
import com.qidiangk.xfhj.aster.tripartite.ali.AliAsrClient;
import com.qidiangk.xfhj.aster.tripartite.ali.AliTtsClient;
import com.qidiangk.xfhj.aster.tripartite.dashscope.DashScopeAsrClient;
import com.qidiangk.xfhj.aster.tripartite.dashscope.DashScopeTtsClient;
import com.qidiangk.xfhj.aster.tripartite.dianxin.DianxinAsrClient;
import com.qidiangk.xfhj.aster.tripartite.dianxin.DianxinTtsClient;
import com.qidiangk.xfhj.common.enums.ArrayValuable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import com.qidiangk.xfhj.aster.internal.audio.AsrClient;
import com.qidiangk.xfhj.aster.internal.audio.TtsClient;

/**
 * 语音模型 enum
 *
 * @author mr.g
 */
@Getter
@AllArgsConstructor
@JsonFormat(shape = JsonFormat.Shape.OBJECT)
public enum VoiceModelEnum implements ArrayValuable<VoiceModelEnum> {


    ALI("ali", "阿里云服务", AliAsrClient.class, AliTtsClient.class),
    DIANXIN("dianxin", "电信服务", DianxinAsrClient.class, DianxinTtsClient.class),
    DASHSCOPE("dashscope", "通义千问", DashScopeAsrClient.class, DashScopeTtsClient.class);

    @JsonValue
    private String code;
    private String desc;
    private Class<? extends AsrClient> asrClientClass;
    private Class<? extends TtsClient> ttsClientClass;

    /**
     * @return 数组
     */
    @Override
    public VoiceModelEnum[] array() {
        return values();
    }
}
