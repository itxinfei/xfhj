package com.qidiangk.xfhj.aster.handler.nodes.granter;

import cn.hutool.core.util.StrUtil;
import com.qidiangk.xfhj.aster.constants.CallMessageTypeEnum;
import com.qidiangk.xfhj.aster.constants.VariableNameEnum;
import com.qidiangk.xfhj.aster.handler.nodes.NodeContext;
import com.qidiangk.xfhj.aster.handler.nodes.NodeGranter;
import com.qidiangk.xfhj.aster.handler.nodes.NodeResult;
import com.qidiangk.xfhj.aster.pojo.UserIntent;
import com.qidiangk.xfhj.aster.service.IProcessService;
import com.qidiangk.xfhj.aster.service.support.ServiceEvalService;
import com.qidiangk.xfhj.aster.service.support.VoicePathResolver;
import com.qidiangk.xfhj.aster.utils.RecordUtil;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.aster.internal.utils.AgiContext;
import com.qidiangk.xfhj.platform.util.support.JpowerSpelExpressionParser;
import com.qidiangk.xfhj.platform.util.Fc;

/**
 * 转接
 */
@Slf4j
@Component(TransferGranter.GRANT_TYPE)
@RequiredArgsConstructor
public class TransferGranter implements NodeGranter<UserIntent.Node.TransferNode> {

    public static final String GRANT_TYPE = "transfer";

    private final SpelExpressionParser parser = new JpowerSpelExpressionParser();

    private final IProcessService processService;
    private final ServiceEvalService serviceEvalService;
    private final VoicePathResolver voicePathResolver;

    /**
     * QueueWithdrawCaller: 将呼叫者从队列中撤回至拨号计划。 <a href="https://docs.asterisk.org/Asterisk_22_Documentation/API_Documentation/AMI_Actions/QueueWithdrawCaller/">文档</a>
     */
    @Override
    public @NotNull NodeResult grant(NodeContext nodeContext, Object lastResult, UserIntent.Node.TransferNode node) {
        if (Fc.isNotBlank(node.getStartAnswer())){
            nodeContext.getSupport().playback(voicePathResolver.resolve(node.getStartAnswer()));
        }

        // 生成转人工以后的录音文件
        String monitorId = nodeContext.getSupport().mixMonitor(RecordUtil.getServerRecord());

        // 执行转接
        nodeContext.getSupport().exec("queue", node.getQueueName(), "cn", "", "", Fc.toStr(node.getRingTime()));
//            nodeContext.getSupport().getVariable("QUEUESTATUS")// 转接状态 如果接听了这个值是CONTINUE
        // 如果ABANDONED=TRUE,代表未接听电话
        boolean isSuccess = Fc.notEqualsValue(nodeContext.getSupport().getVariable("ABANDONED"), "TRUE");
        log.info("当前是否转接成功=={}", isSuccess);

        // 停止录音
        try {
            // 将录音文件保存到通道中，监听会保存到数据库
            nodeContext.getSupport().setVariable(VariableNameEnum.TRANSFER_RECORD_ID.getName(), monitorId);
            nodeContext.getSupport().stopMixMonitor(monitorId);
        } catch (Exception e) {
            log.error("转人工录音停止失败, channel={}", nodeContext.getSupport().getName(), e);
        }

        if (isSuccess) {
            // 记录电话转接了人工
            AgiContext.cache(nodeContext.getSupport().channel()).put(GRANT_TYPE, Boolean.TRUE);

            // 保存会话记录
            processService.saveMessage(nodeContext.getSupport().getUniqueId(), "转接人工：成功", monitorId, CallMessageTypeEnum.TRANSFER);

            // 转人工成功后播评价。注意顺序：这里的收键会发生在 through 下一节点之前，
            // 若流程后面还有播报，客户会先打分再听后面的内容，配置时把评价留在流程末尾。
            serviceEvalService.evaluate(nodeContext.getSupport(), node.getQueueName());

            return NodeResult.builder()
                    .result(Fc.isBlank(node.getThrough().getResult()) ? null : resultIfNull(parser.parseExpression(node.getThrough().getResult()).getValue(nodeContext.getContext())))
                    .nextId(node.getThrough().getNextNode())
                    .build();
        } else {
            // 保存会话记录
            processService.saveMessage(nodeContext.getSupport().getUniqueId(), "转接人工：失败", (String) null, CallMessageTypeEnum.TRANSFER);

            return NodeResult.builder()
                    .result(Fc.isBlank(node.getUnThrough().getResult()) ? null : resultIfNull(parser.parseExpression(node.getUnThrough().getResult()).getValue(nodeContext.getContext())))
                    .nextId(node.getUnThrough().getNextNode())
                    .build();
        }
    }

    private Object resultIfNull(Object result){
        if (result instanceof String){
            if (StrUtil.isBlank((String) result) || Fc.equalsValue(result, "null")){
                return null;
            }
        }
        return result;
    }

}
