package com.dji.open.pilot.plugin.sampleitem.virtualstick

import dji.open.pilot.client.manager.disconnectaction.RemoteDisconnectActionManager
import dji.sdk.keyvalue.key.DJIKey
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.v5.common.callback.CommonCallbacks
import dji.v5.et.create

/**
 * 断连保护注册能力抽象，生产实现委托 [RemoteDisconnectActionManager]，测试可注入 Fake。
 */
interface DisconnectActionRegistrar {
    fun register(callback: CommonCallbacks.CompletionCallback)
}

/**
 * 待注册断连动作的底层操作抽象，避免单测触发真实 Binder。
 */
interface DisconnectActionGateway {
    fun clearPendingActions()

    fun addSetValueAction(key: DJIKey<Boolean>, param: Boolean)

    fun registerDisconnectKeyActions(callback: CommonCallbacks.CompletionCallback)
}

/**
 * 注册"断连时关闭虚拟摇杆"的服务端动作。每次注册前先清理本插件待注册列表，
 * 避免 [RemoteDisconnectActionManager] 的 pendingActions 无界累积并夹带其他模块动作。
 * 仅在注册成功后调用方才允许 Enable。
 */
internal class RemoteDisconnectActionRegistrar(
    private val gateway: DisconnectActionGateway = ManagerDisconnectActionGateway
) : DisconnectActionRegistrar {

    override fun register(callback: CommonCallbacks.CompletionCallback) {
        gateway.clearPendingActions()
        gateway.addSetValueAction(FlightControllerKey.KeyVirtualStickEnabled.create(), false)
        gateway.registerDisconnectKeyActions(callback)
    }
}

private object ManagerDisconnectActionGateway : DisconnectActionGateway {

    private val manager
        get() = RemoteDisconnectActionManager.getInstance()

    override fun clearPendingActions() {
        manager.clearPendingActions()
    }

    override fun addSetValueAction(key: DJIKey<Boolean>, param: Boolean) {
        manager.addSetValueAction(key, param)
    }

    override fun registerDisconnectKeyActions(callback: CommonCallbacks.CompletionCallback) {
        manager.registerDisconnectKeyActions(callback)
    }
}
