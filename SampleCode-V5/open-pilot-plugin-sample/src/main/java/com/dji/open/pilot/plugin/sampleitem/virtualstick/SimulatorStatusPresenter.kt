package com.dji.open.pilot.plugin.sampleitem.virtualstick

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import dji.v5.manager.aircraft.simulator.SimulatorStatusListener
import dji.v5.ux.training.simulatorcontrol.controller.SimulatorController
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusFormatter
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusLabels

/**
 * 将 Simulator 状态格式化为本地化文本，start/stop 成对管理监听生命周期。
 */
class SimulatorStatusPresenter(
    private val simulatorController: SimulatorController,
    statusLabels: SimulatorStatusLabels
) {

    private val statusFormatter = SimulatorStatusFormatter(statusLabels)

    private val _statusText = MutableLiveData("")
    val statusText: LiveData<String> = _statusText

    private var isListening = false

    private val statusListener = SimulatorStatusListener { state ->
        _statusText.postValue(statusFormatter.format(state))
    }

    fun start() {
        if (isListening) {
            return
        }
        isListening = true
        simulatorController.addStateListener(statusListener)
    }

    fun stop() {
        if (!isListening) {
            return
        }
        isListening = false
        simulatorController.removeStateListener(statusListener)
    }
}
