package dji.v5.ux.flight.virtualstick.controller

import dji.sdk.keyvalue.value.common.EmptyMsg
import dji.sdk.keyvalue.value.flightcontroller.VirtualStickFlightControlParam
import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener
import dji.v5.ux.flight.virtualstick.internal.DefaultVirtualStickController

/**
 * UXSDK entry point for the virtual stick feature. Implementations wrap
 * [dji.v5.manager.aircraft.virtualstick.VirtualStickManager] and the takeoff/landing keys.
 */
interface VirtualStickController {

    var speedLevel: Double

    fun enable(callback: CommonCallbacks.CompletionCallback)

    fun disable(callback: CommonCallbacks.CompletionCallback)

    fun setLeftPosition(horizontal: Int, vertical: Int)

    fun setRightPosition(horizontal: Int, vertical: Int)

    fun sendAdvancedParam(param: VirtualStickFlightControlParam)

    fun setAdvancedModeEnabled(isEnabled: Boolean)

    fun startTakeoff(callback: CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>)

    fun startLanding(callback: CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>)

    fun addStateListener(listener: VirtualStickStateListener)

    fun removeStateListener(listener: VirtualStickStateListener)

    companion object {
        @JvmStatic
        fun create(): VirtualStickController = DefaultVirtualStickController()
    }
}
