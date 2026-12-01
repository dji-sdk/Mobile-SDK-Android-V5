package dji.sampleV5.aircraft.models

import androidx.lifecycle.MutableLiveData
import dji.sampleV5.aircraft.data.QuickTestConfig
import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.aircraft.simulator.InitializationSettings
import dji.v5.manager.aircraft.simulator.SimulatorStatusListener
import dji.v5.ux.training.simulatorcontrol.controller.SimulatorController
import dji.v5.ux.training.simulatorcontrol.model.SimulatorInput
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusField
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusFormatter
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusLabels
import dji.v5.utils.common.LogUtils

/**
 * @author feel.feng
 * @time 2022/01/26 10:56 上午
 * @description:
 */
class SimulatorVM internal constructor(
    private val simulatorController: SimulatorController
) : DJIViewModel() {

    constructor() : this(SimulatorController.create())

    val simulatorStateSb = MutableLiveData(StringBuffer())
    val quickInfo = QuickTestConfig.simulatorAreaList

    private val statusFormatter = SimulatorStatusFormatter(ENGLISH_STATUS_LABELS)

    private val simulatorStateListener = SimulatorStatusListener { state ->
        simulatorStateSb.value?.apply {
            setLength(0)
            append(statusFormatter.format(state))
        }
        simulatorStateSb.postValue(simulatorStateSb.value)
    }

    init {
        addSimulatorListener()
    }

    override fun onCleared() {
        removeSimulatorListener()
    }

    fun enableSimulator(initializationSettings: InitializationSettings, callback: CommonCallbacks.CompletionCallback) {
        val location = initializationSettings.location
        val simulatorInput = try {
            SimulatorInput(location.latitude, location.longitude, initializationSettings.satelliteCount)
        } catch (exception: IllegalArgumentException) {
            LogUtils.e(logTag, "Invalid simulator initialization settings", exception)
            callback.onFailure(SimulatorInputError)
            return
        }
        simulatorController.start(simulatorInput, callback)
    }

    fun disableSimulator(callback: CommonCallbacks.CompletionCallback) {
        simulatorController.stop(callback)
    }

    private fun addSimulatorListener() {
        simulatorController.addStateListener(simulatorStateListener)
    }

    private fun removeSimulatorListener() {
        simulatorController.removeStateListener(simulatorStateListener)
    }

    fun isSimulatorOn(): Boolean {
        return simulatorController.isEnabled()
    }

    companion object {
        private val ENGLISH_STATUS_LABELS = SimulatorStatusLabels { field ->
            when (field) {
                SimulatorStatusField.MOTOR_ON -> "Motor On"
                SimulatorStatusField.IN_THE_AIR -> "In the Air"
                SimulatorStatusField.ROLL -> "Roll"
                SimulatorStatusField.PITCH -> "Pitch"
                SimulatorStatusField.YAW -> "Yaw"
                SimulatorStatusField.POSITION_X -> "PositionX"
                SimulatorStatusField.POSITION_Y -> "PositionY"
                SimulatorStatusField.POSITION_Z -> "PositionZ"
                SimulatorStatusField.LATITUDE -> "Latitude"
                SimulatorStatusField.LONGITUDE -> "Longitude"
            }
        }
    }
}
