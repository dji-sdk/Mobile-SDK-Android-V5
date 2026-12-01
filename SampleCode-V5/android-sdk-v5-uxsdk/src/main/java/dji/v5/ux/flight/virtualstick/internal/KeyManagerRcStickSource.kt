package dji.v5.ux.flight.virtualstick.internal

import dji.sdk.keyvalue.key.RemoteControllerKey
import dji.v5.et.create
import dji.v5.et.listen
import dji.v5.manager.KeyManager
import dji.v5.ux.flight.virtualstick.controller.RcStickSource
import dji.v5.ux.flight.virtualstick.model.RcStickValue
import dji.v5.ux.flight.virtualstick.model.RcStickValueListener

/**
 * RC 摇杆四通道。
 */
internal enum class RcStickChannel {
    LEFT_HORIZONTAL,
    LEFT_VERTICAL,
    RIGHT_HORIZONTAL,
    RIGHT_VERTICAL
}

/**
 * KeyManager 访问抽象，便于 JVM 单测注入 Fake 验证通道注册与精确释放。
 */
internal interface RcStickKeyGateway {

    fun listen(channel: RcStickChannel, holder: Any, onChange: (Int?) -> Unit)

    fun cancelListen(holder: Any)
}

private object DefaultRcStickKeyGateway : RcStickKeyGateway {

    override fun listen(channel: RcStickChannel, holder: Any, onChange: (Int?) -> Unit) {
        val key = when (channel) {
            RcStickChannel.LEFT_HORIZONTAL -> RemoteControllerKey.KeyStickLeftHorizontal
            RcStickChannel.LEFT_VERTICAL -> RemoteControllerKey.KeyStickLeftVertical
            RcStickChannel.RIGHT_HORIZONTAL -> RemoteControllerKey.KeyStickRightHorizontal
            RcStickChannel.RIGHT_VERTICAL -> RemoteControllerKey.KeyStickRightVertical
        }
        key.create().listen(holder, onChange = onChange)
    }

    override fun cancelListen(holder: Any) {
        KeyManager.getInstance().cancelListen(holder)
    }
}

/**
 * 基于 KeyManager 的 RC 摇杆数据源。start 注册四通道监听，stop 精确取消本对象监听。
 */
internal class KeyManagerRcStickSource(
    private val gateway: RcStickKeyGateway = DefaultRcStickKeyGateway
) : RcStickSource {

    private var leftHorizontal = 0
    private var leftVertical = 0
    private var rightHorizontal = 0
    private var rightVertical = 0

    override fun start(listener: RcStickValueListener) {
        listenChannel(RcStickChannel.LEFT_HORIZONTAL, listener) { leftHorizontal = it }
        listenChannel(RcStickChannel.LEFT_VERTICAL, listener) { leftVertical = it }
        listenChannel(RcStickChannel.RIGHT_HORIZONTAL, listener) { rightHorizontal = it }
        listenChannel(RcStickChannel.RIGHT_VERTICAL, listener) { rightVertical = it }
    }

    override fun stop() {
        gateway.cancelListen(this)
    }

    private fun listenChannel(
        channel: RcStickChannel,
        listener: RcStickValueListener,
        update: (Int) -> Unit
    ) {
        gateway.listen(channel, this) { newValue ->
            newValue?.let(update)
            listener.onValueChanged(snapshot())
        }
    }

    private fun snapshot(): RcStickValue =
        RcStickValue(leftHorizontal, leftVertical, rightHorizontal, rightVertical)
}
