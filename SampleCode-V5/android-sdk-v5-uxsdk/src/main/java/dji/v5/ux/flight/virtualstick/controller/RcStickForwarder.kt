package dji.v5.ux.flight.virtualstick.controller

import dji.v5.ux.flight.virtualstick.model.RcStickValue
import dji.v5.ux.flight.virtualstick.model.RcStickValueListener

/**
 * RC 摇杆通用能力：订阅 [RcStickSource] 四通道、维护最新 [value] 快照，
 * 并在 [isForwardingEnabled] 为 true 时把最新快照转发到 [VirtualStickController] 的左右杆。
 *
 * 开启转发不会立即回放旧快照，只有后续通道变化才会下发，避免页面启用瞬间误动飞机。
 */
class RcStickForwarder(
    private val source: RcStickSource,
    private val controller: VirtualStickController
) {

    var isForwardingEnabled: Boolean = false

    var value: RcStickValue = RcStickValue(0, 0, 0, 0)
        private set

    private var isStarted = false
    private var listener: RcStickValueListener? = null

    fun start(listener: RcStickValueListener) {
        if (isStarted) {
            return
        }
        isStarted = true
        this.listener = listener
        source.start { newValue ->
            value = newValue
            if (isForwardingEnabled) {
                forward(newValue)
            }
            listener.onValueChanged(newValue)
        }
    }

    fun stop() {
        if (!isStarted) {
            return
        }
        isStarted = false
        listener = null
        source.stop()
    }

    private fun forward(value: RcStickValue) {
        controller.setLeftPosition(value.leftHorizontal, value.leftVertical)
        controller.setRightPosition(value.rightHorizontal, value.rightVertical)
    }
}
