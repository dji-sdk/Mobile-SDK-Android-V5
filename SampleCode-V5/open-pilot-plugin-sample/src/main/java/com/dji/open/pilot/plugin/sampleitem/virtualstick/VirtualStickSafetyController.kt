package com.dji.open.pilot.plugin.sampleitem.virtualstick

import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError

/**
 * 安全停控所需的最小能力集合，生产实现由 ViewModel 提供，测试可注入 Fake。
 */
interface VirtualStickSafetyTarget {

    fun stopRcForwarding()

    val isAdvancedModeEnabled: Boolean

    /**
     * 当前虚拟摇杆是否处于启用态。未启用时停控流程会跳过 disable，避免无谓的失败回调。
     */
    val isVirtualStickEnabled: Boolean

    fun zeroStickPositions()

    fun sendZeroAdvancedParam()

    fun setAdvancedModeEnabled(isEnabled: Boolean)

    fun disableVirtualStick(callback: CommonCallbacks.CompletionCallback)

    fun removePageListener()

    /**
     * 停控流程在未调用 disable 的情况下直接完成时回调，用于补发停控完成通知。
     */
    fun notifyStopCompleted()
}

/**
 * 幂等的虚拟摇杆安全停控流程。固定顺序：
 *
 * 停止 RC 转发 -> 双杆归零 -> 高级模式下发送一次零参数 -> 关闭高级模式 -> disable -> 移除本页 listener。
 *
 * 虚拟摇杆未启用时跳过 disable，直接判定停控完成。
 *
 * 返回、onStop、断连三来源可同时触发，只执行一次；disable 失败后允许再次触发重试。
 */
class VirtualStickSafetyController(private val target: VirtualStickSafetyTarget) {

    var isStopped: Boolean = false
        private set

    private var isStopping = false

    /**
     * 复位闩锁，使重新启用后的下一次退出仍会触发一次停控。
     */
    fun reset() {
        isStopping = false
        isStopped = false
    }

    fun trigger() {
        if (isStopping || isStopped) {
            return
        }
        isStopping = true
        target.stopRcForwarding()
        target.zeroStickPositions()
        if (target.isAdvancedModeEnabled) {
            target.sendZeroAdvancedParam()
        }
        target.setAdvancedModeEnabled(false)
        if (!target.isVirtualStickEnabled) {
            markStopped()
            target.notifyStopCompleted()
            return
        }
        target.disableVirtualStick(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                markStopped()
            }

            override fun onFailure(error: IDJIError) {
                isStopping = false
            }
        })
    }

    private fun markStopped() {
        target.removePageListener()
        isStopping = false
        isStopped = true
    }
}
