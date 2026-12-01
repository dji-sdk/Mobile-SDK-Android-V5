package com.dji.open.pilot.plugin.sampleitem.virtualstick

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.Event
import com.dji.open.pilot.plugin.common.MainViewModelServerConnectionStateSource
import com.dji.open.pilot.plugin.common.ServerConnectionStateSource
import com.dji.open.pilot.plugin.main.MainViewModel
import com.dji.open.pilot.plugin.sampleitem.simulator.ResourceSimulatorStatusLabels
import dji.open.pilot.client.manager.ServerState
import dji.sdk.keyvalue.value.common.EmptyMsg
import dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthorityChangeReason
import dji.sdk.keyvalue.value.flightcontroller.FlightCoordinateSystem
import dji.sdk.keyvalue.value.flightcontroller.RollPitchControlMode
import dji.sdk.keyvalue.value.flightcontroller.VerticalControlMode
import dji.sdk.keyvalue.value.flightcontroller.VirtualStickFlightControlParam
import dji.sdk.keyvalue.value.flightcontroller.YawControlMode
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.virtualstick.VirtualStickState
import dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener
import dji.v5.ux.flight.virtualstick.controller.RcStickForwarder
import dji.v5.ux.flight.virtualstick.controller.RcStickSource
import dji.v5.ux.flight.virtualstick.controller.VirtualStickController
import dji.v5.ux.flight.virtualstick.model.RcStickValue
import dji.v5.utils.common.LogUtils
import dji.v5.ux.training.simulatorcontrol.controller.SimulatorController

/**
 * 虚拟摇杆 Demo 页面状态与操作，复用 UXSDK VirtualStickController。
 *
 * 页面级 ViewModel：onStart 注册 RC 摇杆与 Simulator 监听，onStop 触发幂等安全停控，onCleared 兜底释放。
 * Enable 前必须先注册服务端断连保护，只有注册成功才允许启用。
 */
class VirtualStickDemoViewModel internal constructor(
    private val dependencies: VirtualStickDependencies
) : ViewModel(), VirtualStickSafetyTarget {

    private val controller: VirtualStickController = dependencies.controller
    private val rcStickForwarder = RcStickForwarder(dependencies.rcStickSource, controller)
    private val paramCodec: VirtualStickParamCodec = dependencies.paramCodec
    private val simulatorStatusPresenter: SimulatorStatusPresenter =
        dependencies.pageServices.simulatorStatusPresenter
    private val disconnectActionRegistrar: DisconnectActionRegistrar =
        dependencies.pageServices.disconnectActionRegistrar
    private val serverStateSource: ServerConnectionStateSource =
        dependencies.pageServices.serverConnectionStateSource

    private val statusFormatter = VirtualStickStatusFormatter(dependencies.statusLabels)
    private val safetyController = VirtualStickSafetyController(this)

    private val _statusText = MutableLiveData("")
    val statusText: LiveData<String> = _statusText

    private val _speedLevel = MutableLiveData(controller.speedLevel)
    val speedLevel: LiveData<Double> = _speedLevel

    private val _useRcStick = MutableLiveData(false)
    val useRcStick: LiveData<Boolean> = _useRcStick

    private val _isEnabled = MutableLiveData(false)
    val isEnabled: LiveData<Boolean> = _isEnabled

    private val _isConnected = MutableLiveData(false)
    val isConnected: LiveData<Boolean> = _isConnected

    val simulatorStatusText: LiveData<String> = simulatorStatusPresenter.statusText

    private var currentParam: VirtualStickFlightControlParam = createDefaultParam()

    private val _paramJson = MutableLiveData(paramCodec.toJson(currentParam))
    val paramJson: LiveData<String> = _paramJson

    private val _messageEvent = MutableLiveData<Event<Int>>()
    val messageEvent: LiveData<Event<Int>> = _messageEvent

    private val _stopCompletedEvent = MutableLiveData<Event<Boolean>>()
    val stopCompletedEvent: LiveData<Event<Boolean>> = _stopCompletedEvent

    override var isAdvancedModeEnabled = false
        private set

    override val isVirtualStickEnabled: Boolean
        get() = _isEnabled.value == true

    private var isStateListenerRegistered = false
    private var isRcListening = false
    private var isDisconnectActionRegistered = false
    private var lifecycleGeneration = 0
    private var rcStickValue = RcStickValue(0, 0, 0, 0)
    private var controlAuthorityOwner = ""
    private var changeReason = ""

    private val stateListener = object : VirtualStickStateListener {
        override fun onVirtualStickStateUpdate(stickState: VirtualStickState) {
            _isEnabled.postValue(stickState.isVirtualStickEnable)
            isAdvancedModeEnabled = stickState.isVirtualStickAdvancedModeEnabled
            controlAuthorityOwner = stickState.currentFlightControlAuthorityOwner?.toString().orEmpty()
            updateStatus()
        }

        override fun onChangeReasonUpdate(reason: FlightControlAuthorityChangeReason) {
            changeReason = reason.toString()
            updateStatus()
        }
    }

    private val serverStateObserver = Observer<ServerState> { state ->
        onServerStateChanged(state == ServerState.CONNECTED)
    }

    init {
        updateStatus()
        serverStateSource.serverState.observeForever(serverStateObserver)
    }

    fun onStart() {
        safetyController.reset()
        ensureStateListener()
        startRcListening()
        simulatorStatusPresenter.start()
    }

    fun onStop() {
        lifecycleGeneration++
        simulatorStatusPresenter.stop()
        safetyController.trigger()
    }

    fun triggerSafetyStop() {
        lifecycleGeneration++
        safetyController.trigger()
    }

    fun onServerStateChanged(isConnected: Boolean) {
        _isConnected.postValue(isConnected)
        if (!isConnected) {
            lifecycleGeneration++
            safetyController.trigger()
        }
        updateStatus()
    }

    fun enable() {
        if (_isConnected.value != true) {
            postMessage(R.string.module_virtual_stick_not_connected)
            return
        }
        safetyController.reset()
        val requestGeneration = lifecycleGeneration
        if (isDisconnectActionRegistered) {
            issueEnableRequest(requestGeneration)
            return
        }
        disconnectActionRegistrar.register(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                if (requestGeneration != lifecycleGeneration) {
                    return
                }
                isDisconnectActionRegistered = true
                issueEnableRequest(requestGeneration)
            }

            override fun onFailure(error: IDJIError) {
                postMessage(R.string.module_virtual_stick_disconnect_action_failed)
            }
        })
    }

    fun disable() {
        controller.disable(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                _isEnabled.postValue(false)
                postMessage(R.string.module_virtual_stick_disable_success)
            }

            override fun onFailure(error: IDJIError) {
                postMessage(R.string.module_virtual_stick_disable_failed)
            }
        })
    }

    fun setSpeedLevel(speedLevel: Double) {
        if (speedLevel < MIN_SPEED_LEVEL || speedLevel > MAX_SPEED_LEVEL) {
            postMessage(R.string.module_virtual_stick_speed_invalid)
            return
        }
        controller.speedLevel = speedLevel
        _speedLevel.value = speedLevel
        updateStatus()
    }

    fun setLeftPosition(horizontal: Int, vertical: Int) {
        if (_useRcStick.value == true) {
            return
        }
        controller.setLeftPosition(horizontal, vertical)
    }

    fun setRightPosition(horizontal: Int, vertical: Int) {
        if (_useRcStick.value == true) {
            return
        }
        controller.setRightPosition(horizontal, vertical)
    }

    fun updateAdvancedParam(json: String) {
        val param = paramCodec.fromJson(json)
        if (param == null) {
            postMessage(R.string.module_virtual_stick_param_invalid)
            return
        }
        currentParam = param
        _paramJson.postValue(paramCodec.toJson(param))
        updateStatus()
    }

    fun sendAdvancedParam() {
        controller.sendAdvancedParam(currentParam)
    }

    fun enableAdvancedMode() {
        setAdvancedModeEnabled(true)
    }

    fun disableAdvancedMode() {
        setAdvancedModeEnabled(false)
    }

    fun takeoff() {
        controller.startTakeoff(object : CommonCallbacks.CompletionCallbackWithParam<EmptyMsg> {
            override fun onSuccess(t: EmptyMsg?) {
                postMessage(R.string.module_virtual_stick_takeoff_success)
            }

            override fun onFailure(error: IDJIError) {
                postMessage(R.string.module_virtual_stick_takeoff_failed)
            }
        })
    }

    fun landing() {
        controller.startLanding(object : CommonCallbacks.CompletionCallbackWithParam<EmptyMsg> {
            override fun onSuccess(t: EmptyMsg?) {
                postMessage(R.string.module_virtual_stick_landing_success)
            }

            override fun onFailure(error: IDJIError) {
                postMessage(R.string.module_virtual_stick_landing_failed)
            }
        })
    }

    fun setUseRcStick(isEnabled: Boolean) {
        rcStickForwarder.isForwardingEnabled = isEnabled
        _useRcStick.postValue(isEnabled)
        updateStatus()
    }

    override fun stopRcForwarding() {
        stopRcListening()
        rcStickForwarder.isForwardingEnabled = false
        _useRcStick.postValue(false)
    }

    override fun zeroStickPositions() {
        controller.setLeftPosition(0, 0)
        controller.setRightPosition(0, 0)
    }

    override fun sendZeroAdvancedParam() {
        controller.sendAdvancedParam(createZeroParam(currentParam))
    }

    override fun setAdvancedModeEnabled(isEnabled: Boolean) {
        isAdvancedModeEnabled = isEnabled
        controller.setAdvancedModeEnabled(isEnabled)
    }

    override fun disableVirtualStick(callback: CommonCallbacks.CompletionCallback) {
        controller.disable(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                _isEnabled.postValue(false)
                _stopCompletedEvent.postValue(Event(true))
                callback.onSuccess()
            }

            override fun onFailure(error: IDJIError) {
                // 安全停控属于后台流程，失败只记录日志，不打扰用户；手动 disable 才提示。
                LogUtils.e(TAG, "safety stop disable failed: ${error.description()}")
                _stopCompletedEvent.postValue(Event(false))
                callback.onFailure(error)
            }
        })
    }

    override fun notifyStopCompleted() {
        _stopCompletedEvent.postValue(Event(true))
    }

    override fun removePageListener() {
        removeStateListener()
    }

    override fun onCleared() {
        super.onCleared()
        serverStateSource.serverState.removeObserver(serverStateObserver)
        simulatorStatusPresenter.stop()
        stopRcListening()
        removeStateListener()
    }

    private fun issueEnableRequest(requestGeneration: Int) {
        controller.enable(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                if (requestGeneration != lifecycleGeneration) {
                    return
                }
                ensureStateListener()
                startRcListening()
                _isEnabled.postValue(true)
                postMessage(R.string.module_virtual_stick_enable_success)
            }

            override fun onFailure(error: IDJIError) {
                postMessage(R.string.module_virtual_stick_enable_failed)
            }
        })
    }

    private fun startRcListening() {
        if (isRcListening) {
            return
        }
        isRcListening = true
        rcStickForwarder.start { value ->
            rcStickValue = value
            updateStatus()
        }
    }

    private fun stopRcListening() {
        if (!isRcListening) {
            return
        }
        isRcListening = false
        rcStickForwarder.stop()
    }

    private fun ensureStateListener() {
        if (isStateListenerRegistered) {
            return
        }
        isStateListenerRegistered = true
        controller.addStateListener(stateListener)
    }

    private fun removeStateListener() {
        if (!isStateListenerRegistered) {
            return
        }
        isStateListenerRegistered = false
        controller.removeStateListener(stateListener)
    }

    private fun updateStatus() {
        val snapshot = VirtualStickStatusSnapshot(
            speedLevel = _speedLevel.value ?: controller.speedLevel,
            useRcStick = _useRcStick.value == true,
            isVirtualStickEnabled = _isEnabled.value == true,
            controlAuthorityOwner = controlAuthorityOwner,
            changeReason = changeReason,
            rcStickValue = rcStickValue.toString(),
            isAdvancedModeEnabled = isAdvancedModeEnabled,
            advancedParamJson = _paramJson.value.orEmpty()
        )
        _statusText.postValue(statusFormatter.format(snapshot))
    }

    private fun postMessage(@StringRes messageRes: Int) {
        _messageEvent.postValue(Event(messageRes))
    }

    companion object {
        private const val TAG = "VirtualStickDemoVM"
        private const val MIN_SPEED_LEVEL = 0.1
        private const val MAX_SPEED_LEVEL = 1.0

        val SPEED_LEVELS = doubleArrayOf(0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1.0)

        fun createDefaultParam(): VirtualStickFlightControlParam =
            VirtualStickFlightControlParam().apply {
                rollPitchCoordinateSystem = FlightCoordinateSystem.BODY
                verticalControlMode = VerticalControlMode.VELOCITY
                yawControlMode = YawControlMode.ANGULAR_VELOCITY
                rollPitchControlMode = RollPitchControlMode.ANGLE
            }

        fun createZeroParam(template: VirtualStickFlightControlParam): VirtualStickFlightControlParam =
            VirtualStickFlightControlParam().apply {
                rollPitchCoordinateSystem = template.rollPitchCoordinateSystem
                verticalControlMode = template.verticalControlMode
                yawControlMode = template.yawControlMode
                rollPitchControlMode = template.rollPitchControlMode
                roll = 0.0
                pitch = 0.0
                yaw = 0.0
                verticalThrottle = 0.0
            }

        fun factory(context: Context, mainViewModel: MainViewModel): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val resources = context.applicationContext.resources
                    return VirtualStickDemoViewModel(
                        VirtualStickDependencies(
                            VirtualStickController.create(),
                            RcStickSource.create(),
                            JsonVirtualStickParamCodec,
                            ResourceVirtualStickStatusLabels(resources),
                            VirtualStickPageServices(
                                RemoteDisconnectActionRegistrar(),
                                MainViewModelServerConnectionStateSource(mainViewModel),
                                SimulatorStatusPresenter(
                                    SimulatorController.create(),
                                    ResourceSimulatorStatusLabels(resources)
                                )
                            )
                        )
                    ) as T
                }
            }
    }
}
