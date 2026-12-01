package com.qidiangk.xfhj.aster.service.impl;

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.stereotype.Service;
import com.qidiangk.xfhj.aster.internal.agi.fastagi.support.AgiSupport;
import com.qidiangk.xfhj.platform.util.Fc;
import com.qidiangk.xfhj.aster.handler.nodes.NodeGranterFactory;
import com.qidiangk.xfhj.aster.handler.nodes.NodeState;
import com.qidiangk.xfhj.aster.pojo.UserIntent;
import com.qidiangk.xfhj.aster.service.IvrService;
import com.qidiangk.xfhj.aster.utils.StrNumber;

import java.util.List;

@Service
@RequiredArgsConstructor
public abstract class IvrServiceImpl implements IvrService {

    private final NodeGranterFactory nodeGranterFactory;
    @Lookup
    protected abstract NodeState createNodeState(List<? extends UserIntent.Node> nodes, NodeGranterFactory nodeGranterFactory);

    @Override
    public String executeNode(final AgiSupport support, List<? extends UserIntent.Node> nodes) {
        NodeState nodeState = createNodeState(nodes, nodeGranterFactory);
        return StrNumber.coverChinese(StrUtil.removeAny(StrUtil.cleanBlank(Fc.toStr(nodeState.proceed(support))), "*", "-","/","\\"), Boolean.TRUE);
    }

}
