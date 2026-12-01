package com.dji.open.pilot.plugin.sampleitem.virtualstick

import com.dji.open.pilot.plugin.common.ServerConnectionStateSource
import dji.v5.ux.flight.virtualstick.controller.RcStickSource
import dji.v5.ux.flight.virtualstick.controller.VirtualStickController

/**
 * 页面级服务集合：断连保护注册、服务端连接状态、Simulator 状态展示。
 */
class VirtualStickPageServices(
    val disconnectActionRegistrar: DisconnectActionRegistrar,
    val serverConnectionStateSource: ServerConnectionStateSource,
    val simulatorStatusPresenter: SimulatorStatusPresenter
)

/**
 * 虚拟摇杆 Demo 页面的依赖集合，便于测试注入 Fake。
 */
class VirtualStickDependencies(
    val controller: VirtualStickController,
    val rcStickSource: RcStickSource,
    val paramCodec: VirtualStickParamCodec,
    val statusLabels: VirtualStickStatusLabels,
    val pageServices: VirtualStickPageServices
)
