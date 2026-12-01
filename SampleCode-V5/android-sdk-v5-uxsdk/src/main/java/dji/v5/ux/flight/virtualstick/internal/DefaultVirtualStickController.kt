package dji.v5.ux.flight.virtualstick.internal

import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.value.common.EmptyMsg
import dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthorityChangeReason
import dji.sdk.keyvalue.value.flightcontroller.VirtualStickFlightControlParam
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.et.action
import dji.v5.et.create
import dji.v5.manager.aircraft.virtualstick.VirtualStickManager
import dji.v5.manager.aircraft.virtualstick.VirtualStickState
import dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener
import dji.v5.manager.interfaces.IVirtualStickManager
import dji.v5.ux.flight.virtualstick.controller.VirtualStickController
import java.util.concurrent.CopyOnWriteArrayList

internal class DefaultVirtualStickController(
    private val gateway: VirtualStickGateway = VirtualStickManagerGateway
) : VirtualStickController {

    private val stateListeners = CopyOnWriteArrayList<VirtualStickStateListener>()
    private var isForwarderRegistered = false

    private val stateForwarder = object : VirtualStickStateListener {
        override fun onVirtualStickStateUpdate(stickState: VirtualStickState) {
            stateListeners.forEach { listener -> listener.onVirtualStickStateUpdate(stickState) }
        }

        override fun onChangeReasonUpdate(reason: FlightControlAuthorityChangeReason) {
            stateListeners.forEach { listener -> listener.onChangeReasonUpdate(reason) }
        }
    }

    override var speedLevel: Double
        get() = gateway.speedLevel
        set(value) {
            gateway.speedLevel = value
        }

    override fun enable(callback: CommonCallbacks.CompletionCallback) {
        gateway.enable(callback)
    }

    override fun disable(callback: CommonCallbacks.CompletionCallback) {
        gateway.disable(callback)
    }

    override fun setLeftPosition(horizontal: Int, vertical: Int) {
        gateway.setLeftPosition(horizontal, vertical)
    }

    override fun setRightPosition(horizontal: Int, vertical: Int) {
        gateway.setRightPosition(horizontal, vertical)
    }

    override fun sendAdvancedParam(param: VirtualStickFlightControlParam) {
        gateway.sendAdvancedParam(param)
    }

    override fun setAdvancedModeEnabled(isEnabled: Boolean) {
        gateway.setAdvancedModeEnabled(isEnabled)
    }

    override fun startTakeoff(callback: CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>) {
        gateway.startTakeoff(callback)
    }

    override fun startLanding(callback: CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>) {
        gateway.startLanding(callback)
    }

    override fun addStateListener(listener: VirtualStickStateListener) {
        if (!stateListeners.contains(listener)) {
            stateListeners.add(listener)
        }
        if (!isForwarderRegistered) {
            isForwarderRegistered = true
            gateway.addStateListener(stateForwarder)
        }
    }

    override fun removeStateListener(listener: VirtualStickStateListener) {
        stateListeners.remove(listener)
    }
}

internal interface VirtualStickGateway {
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
}

private object VirtualStickManagerGateway : VirtualStickGateway {

    private val manager: IVirtualStickManager
        get() = VirtualStickManager.getInstance()

    override var speedLevel: Double
        get() = manager.speedLevel
        set(value) {
            manager.speedLevel = value
        }

    override fun enable(callback: CommonCallbacks.CompletionCallback) {
        manager.enableVirtualStick(callback)
    }

    override fun disable(callback: CommonCallbacks.CompletionCallback) {
        manager.disableVirtualStick(callback)
    }

    override fun setLeftPosition(horizontal: Int, vertical: Int) {
        manager.leftStick.horizontalPosition = horizontal
        manager.leftStick.verticalPosition = vertical
    }

    override fun setRightPosition(horizontal: Int, vertical: Int) {
        manager.rightStick.horizontalPosition = horizontal
        manager.rightStick.verticalPosition = vertical
    }

    override fun sendAdvancedParam(param: VirtualStickFlightControlParam) {
        manager.sendVirtualStickAdvancedParam(param)
    }

    override fun setAdvancedModeEnabled(isEnabled: Boolean) {
        manager.setVirtualStickAdvancedModeEnabled(isEnabled)
    }

    override fun startTakeoff(callback: CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>) {
        FlightControllerKey.KeyStartTakeoff.create().action(
            { callback.onSuccess(it) },
            { error: IDJIError -> callback.onFailure(error) }
        )
    }

    override fun startLanding(callback: CommonCallbacks.CompletionCallbackWithParam<EmptyMsg>) {
        FlightControllerKey.KeyStartAutoLanding.create().action(
            { callback.onSuccess(it) },
            { error: IDJIError -> callback.onFailure(error) }
        )
    }

    override fun addStateListener(listener: VirtualStickStateListener) {
        manager.setVirtualStickStateListener(listener)
    }

    override fun removeStateListener(listener: VirtualStickStateListener) {
        manager.removeVirtualStickStateListener(listener)
    }
}
