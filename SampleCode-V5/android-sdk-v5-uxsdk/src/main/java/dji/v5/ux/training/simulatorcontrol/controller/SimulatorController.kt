package dji.v5.ux.training.simulatorcontrol.controller

import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.aircraft.simulator.SimulatorStatusListener
import dji.v5.ux.training.simulatorcontrol.internal.DefaultSimulatorController
import dji.v5.ux.training.simulatorcontrol.model.SimulatorInput

interface SimulatorController {
    fun isEnabled(): Boolean

    fun start(input: SimulatorInput, callback: CommonCallbacks.CompletionCallback)

    fun stop(callback: CommonCallbacks.CompletionCallback)

    fun addStateListener(listener: SimulatorStatusListener)

    fun removeStateListener(listener: SimulatorStatusListener)

    companion object {
        @JvmStatic
        fun create(): SimulatorController = DefaultSimulatorController()
    }
}
