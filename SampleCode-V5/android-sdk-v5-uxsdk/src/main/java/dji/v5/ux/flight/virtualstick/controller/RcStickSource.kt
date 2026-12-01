package dji.v5.ux.flight.virtualstick.controller

import dji.v5.ux.flight.virtualstick.internal.KeyManagerRcStickSource
import dji.v5.ux.flight.virtualstick.model.RcStickValueListener

/**
 * RC 摇杆四通道数据源，生产实现基于 KeyManager，测试可注入 Fake。
 *
 * 实现负责在 [start] 注册四通道监听，在 [stop] 精确取消本对象持有的监听。
 */
interface RcStickSource {

    fun start(listener: RcStickValueListener)

    fun stop()

    companion object {
        @JvmStatic
        fun create(): RcStickSource = KeyManagerRcStickSource()
    }
}
