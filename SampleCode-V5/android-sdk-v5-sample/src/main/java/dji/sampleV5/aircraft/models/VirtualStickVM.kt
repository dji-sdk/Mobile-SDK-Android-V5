package dji.sampleV5.aircraft.models

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import dji.sdk.keyvalue.value.flightcontroller.*
import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.aircraft.virtualstick.VirtualStickState
import dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener
import dji.v5.ux.flight.virtualstick.controller.RcStickForwarder
import dji.v5.ux.flight.virtualstick.controller.RcStickSource
import dji.v5.ux.flight.virtualstick.controller.VirtualStickController

/**
 * Class Description
 *
 * @author Hoker
 * @date 2021/6/18
 *
 * Copyright (c) 2021, DJI All Rights Reserved.
 */
class VirtualStickVM internal constructor(
    private val virtualStickController: VirtualStickController,
    rcStickSource: RcStickSource = RcStickSource.create()
) : DJIViewModel() {

    constructor() : this(VirtualStickController.create())

    private val rcStickForwarder = RcStickForwarder(rcStickSource, virtualStickController)

    val currentSpeedLevel = MutableLiveData(0.0)
    var useRcStick = MutableLiveData(false)
    val currentVirtualStickStateInfo = MutableLiveData(VirtualStickStateInfo())

    val virtualStickAdvancedParam = MutableLiveData(VirtualStickFlightControlParam()).apply {
        value?.rollPitchCoordinateSystem = FlightCoordinateSystem.BODY
        value?.verticalControlMode = VerticalControlMode.VELOCITY
        value?.yawControlMode = YawControlMode.ANGULAR_VELOCITY
        value?.rollPitchControlMode = RollPitchControlMode.ANGLE
    }

    // RC Stick Value
    var stickValue = MutableLiveData(RCStickValue(0, 0, 0, 0))

    private val virtualStickStateListener = object : VirtualStickStateListener {
        override fun onVirtualStickStateUpdate(stickState: VirtualStickState) {
            currentVirtualStickStateInfo.postValue(currentVirtualStickStateInfo.value?.apply {
                this.state = stickState
            })
        }

        override fun onChangeReasonUpdate(reason: FlightControlAuthorityChangeReason) {
            currentVirtualStickStateInfo.postValue(currentVirtualStickStateInfo.value?.apply {
                this.reason = reason
            })
        }
    }

    private val useRcStickObserver = Observer<Boolean> { isEnabled ->
        rcStickForwarder.isForwardingEnabled = isEnabled == true
    }

    init {
        currentSpeedLevel.value = virtualStickController.speedLevel
        virtualStickController.addStateListener(virtualStickStateListener)
        useRcStick.observeForever(useRcStickObserver)
    }

    fun enableVirtualStick(callback: CommonCallbacks.CompletionCallback) {
        virtualStickController.enable(callback)
    }

    fun disableVirtualStick(callback: CommonCallbacks.CompletionCallback) {
        virtualStickController.disable(callback)
    }

    fun setSpeedLevel(speedLevel: Double) {
        virtualStickController.speedLevel = speedLevel
        currentSpeedLevel.value = speedLevel
    }

    fun setLeftPosition(horizontal: Int, vertical: Int) {
        virtualStickController.setLeftPosition(horizontal, vertical)
    }

    fun setRightPosition(horizontal: Int, vertical: Int) {
        virtualStickController.setRightPosition(horizontal, vertical)
    }

    fun sendVirtualStickAdvancedParam(param: VirtualStickFlightControlParam) {
        virtualStickController.sendAdvancedParam(param)
    }

    fun disableVirtualStickAdvancedMode() {
        virtualStickController.setAdvancedModeEnabled(false)
    }

    fun enableVirtualStickAdvancedMode() {
        virtualStickController.setAdvancedModeEnabled(true)
    }

    fun listenRCStick() {
        rcStickForwarder.start { value ->
            stickValue.postValue(
                RCStickValue(
                    value.leftHorizontal,
                    value.leftVertical,
                    value.rightHorizontal,
                    value.rightVertical
                )
            )
        }
    }

    override fun onCleared() {
        useRcStick.removeObserver(useRcStickObserver)
        rcStickForwarder.stop()
        virtualStickController.removeStateListener(virtualStickStateListener)
    }

    data class VirtualStickStateInfo(
        var state: VirtualStickState = VirtualStickState(false, FlightControlAuthority.UNKNOWN, false),
        var reason: FlightControlAuthorityChangeReason = FlightControlAuthorityChangeReason.UNKNOWN
    )

    data class RCStickValue(
        var leftHorizontal: Int, var leftVertical:
        Int, var rightHorizontal: Int, var rightVertical: Int
    ) {
        override fun toString(): String {
            return "leftHorizontal=$leftHorizontal,leftVertical=$leftVertical,\n" +
                    "rightHorizontal=$rightHorizontal,rightVertical=$rightVertical"
        }
    }
}
