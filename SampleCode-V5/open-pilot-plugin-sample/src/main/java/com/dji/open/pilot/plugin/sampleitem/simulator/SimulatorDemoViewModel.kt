package com.dji.open.pilot.plugin.sampleitem.simulator

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.Event
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.simulator.SimulatorState
import dji.v5.manager.aircraft.simulator.SimulatorStatusListener
import dji.v5.manager.areacode.AreaCodeManager
import dji.v5.ux.training.simulatorcontrol.controller.SimulatorController
import dji.v5.ux.training.simulatorcontrol.model.SimulatorInput
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusFormatter
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusLabels

/**
 * 国家码更新能力抽象，生产实现委托 AreaCodeManager，测试可注入 Fake。
 */
fun interface AreaCodeUpdater {
    fun update(areaCode: String): Boolean
}

/**
 * 快捷地区演示数据，坐标与顺序对齐原 Sample QuickTestConfig。
 */
data class SimulatorDemoArea(
    @StringRes val nameRes: Int,
    val latitude: Double,
    val longitude: Double,
    val areaCode: String
)

/**
 * 模拟器 Demo 页面状态与操作，迁移自 android-sdk-v5-sample 的 SimulatorVM/SimulatorFragment。
 */
class SimulatorDemoViewModel internal constructor(
    private val simulatorController: SimulatorController,
    private val areaCodeUpdater: AreaCodeUpdater,
    statusLabels: SimulatorStatusLabels
) : ViewModel() {

    private val statusFormatter = SimulatorStatusFormatter(statusLabels)

    private val _statusText = MutableLiveData(DEFAULT_STATUS_TEXT)
    val statusText: LiveData<String> = _statusText

    private val _isEnabled = MutableLiveData(simulatorController.isEnabled())
    val isEnabled: LiveData<Boolean> = _isEnabled

    private val _messageEvent = MutableLiveData<Event<Int>>()
    val messageEvent: LiveData<Event<Int>> = _messageEvent

    private val _quickAreaEvent = MutableLiveData<Event<SimulatorDemoArea>>()
    val quickAreaEvent: LiveData<Event<SimulatorDemoArea>> = _quickAreaEvent

    private var isListening = false

    private val stateListener = SimulatorStatusListener { state -> publishStatus(state) }

    fun onStart() {
        _isEnabled.value = simulatorController.isEnabled()
        if (isListening) {
            return
        }
        isListening = true
        simulatorController.addStateListener(stateListener)
    }

    fun onStop() {
        if (!isListening) {
            return
        }
        isListening = false
        simulatorController.removeStateListener(stateListener)
    }

    fun enableSimulator(latitudeText: String, longitudeText: String, satelliteCountText: String) {
        val latitude = latitudeText.trim().toDoubleOrNull()
        if (latitude == null || latitude !in MIN_LATITUDE..MAX_LATITUDE) {
            postMessage(R.string.module_simulator_latitude_invalid)
            return
        }
        val longitude = longitudeText.trim().toDoubleOrNull()
        if (longitude == null || longitude !in MIN_LONGITUDE..MAX_LONGITUDE) {
            postMessage(R.string.module_simulator_longitude_invalid)
            return
        }
        val satelliteCount = satelliteCountText.trim().toIntOrNull()
        if (satelliteCount == null || satelliteCount !in MIN_SATELLITE_COUNT..MAX_SATELLITE_COUNT) {
            postMessage(R.string.module_simulator_gps_invalid)
            return
        }
        startSimulator(latitude, longitude, satelliteCount)
    }

    private fun startSimulator(latitude: Double, longitude: Double, satelliteCount: Int) {
        simulatorController.start(
            SimulatorInput(latitude, longitude, satelliteCount),
            object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    _isEnabled.postValue(true)
                    postMessage(R.string.module_simulator_start_success)
                }

                override fun onFailure(error: IDJIError) {
                    postMessage(R.string.module_simulator_start_failed)
                }
            }
        )
    }

    fun disableSimulator() {
        simulatorController.stop(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                _isEnabled.postValue(false)
                postMessage(R.string.module_simulator_stop_success)
            }

            override fun onFailure(error: IDJIError) {
                postMessage(R.string.module_simulator_stop_failed)
            }
        })
    }

    fun updateAreaCode(areaCode: String) {
        val isSuccess = areaCodeUpdater.update(areaCode.trim())
        postMessage(
            if (isSuccess) {
                R.string.module_simulator_area_code_success
            } else {
                R.string.module_simulator_area_code_failed
            }
        )
    }

    fun selectQuickArea(area: SimulatorDemoArea, satelliteCountText: String) {
        _quickAreaEvent.value = Event(area)
        val satelliteCount = satelliteCountText.trim().toIntOrNull()
        if (satelliteCount == null || satelliteCount !in MIN_SATELLITE_COUNT..MAX_SATELLITE_COUNT) {
            postMessage(R.string.module_simulator_gps_invalid)
            return
        }
        if (simulatorController.isEnabled()) {
            simulatorController.stop(object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    startSimulator(area.latitude, area.longitude, satelliteCount)
                }

                override fun onFailure(error: IDJIError) {
                    startSimulator(area.latitude, area.longitude, satelliteCount)
                }
            })
        } else {
            startSimulator(area.latitude, area.longitude, satelliteCount)
        }
        updateAreaCode(area.areaCode)
    }

    override fun onCleared() {
        super.onCleared()
        onStop()
    }

    private fun publishStatus(state: SimulatorState) {
        _statusText.postValue(statusFormatter.format(state))
    }

    private fun postMessage(@StringRes messageRes: Int) {
        _messageEvent.postValue(Event(messageRes))
    }

    companion object {
        const val DEFAULT_LATITUDE = "22.5797650"
        const val DEFAULT_LONGITUDE = "113.941171"
        const val DEFAULT_SATELLITE_COUNT = "15"
        const val DEFAULT_AREA_CODE = "CN"

        private const val DEFAULT_STATUS_TEXT = ""
        private const val MIN_LATITUDE = -90.0
        private const val MAX_LATITUDE = 90.0
        private const val MIN_LONGITUDE = -180.0
        private const val MAX_LONGITUDE = 180.0
        private const val MIN_SATELLITE_COUNT = 0
        private const val MAX_SATELLITE_COUNT = 20

        private val DEFAULT_AREA_CODE_UPDATER = AreaCodeUpdater { areaCode ->
            AreaCodeManager.getInstance().updateAreaCode(areaCode) == null
        }

        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SimulatorDemoViewModel(
                        SimulatorController.create(),
                        DEFAULT_AREA_CODE_UPDATER,
                        ResourceSimulatorStatusLabels(context.applicationContext.resources)
                    ) as T
            }

        val quickAreas = listOf(
            SimulatorDemoArea(R.string.module_simulator_area_china, 22.5797650, 113.9411710, "CN"),
            SimulatorDemoArea(R.string.module_simulator_area_usa, 34.063191, -118.121621, "US"),
            SimulatorDemoArea(R.string.module_simulator_area_japan, 35.658890, 139.746074, "JP"),
            SimulatorDemoArea(R.string.module_simulator_area_france, 48.860284, 2.336282, "FR"),
            SimulatorDemoArea(R.string.module_simulator_area_germany, 52.516294, 13.376631, "DE"),
            SimulatorDemoArea(R.string.module_simulator_area_no_fly, 22.645945, 113.816311, "CN"),
            SimulatorDemoArea(R.string.module_simulator_area_authorized, 22.395237, 114.203203, "CN"),
            SimulatorDemoArea(R.string.module_simulator_area_enhanced_warning, 22.208262, 114.03056, "CN")
        )
    }
}
