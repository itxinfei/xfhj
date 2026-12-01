package com.qidiangk.xfhj.aster.service;

import com.qidiangk.xfhj.aster.internal.agi.fastagi.support.AgiSupport;
import com.qidiangk.xfhj.aster.pojo.UserIntent;

import java.util.List;

public interface IvrService {
    String executeNode(final AgiSupport support, List<? extends UserIntent.Node> nodes);
}
