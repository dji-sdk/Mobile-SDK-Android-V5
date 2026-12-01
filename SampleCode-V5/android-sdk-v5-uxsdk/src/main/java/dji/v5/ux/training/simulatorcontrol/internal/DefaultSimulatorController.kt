package dji.v5.ux.training.simulatorcontrol.internal

import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.aircraft.simulator.SimulatorManager
import dji.v5.manager.aircraft.simulator.SimulatorStatusListener
import dji.v5.ux.training.simulatorcontrol.controller.SimulatorController
import dji.v5.ux.training.simulatorcontrol.model.SimulatorInput

internal class DefaultSimulatorController(
    private val gateway: SimulatorGateway
) : SimulatorController {
    constructor() : this(SimulatorManagerGateway)

    override fun isEnabled(): Boolean = gateway.isEnabled()

    override fun start(input: SimulatorInput, callback: CommonCallbacks.CompletionCallback) {
        gateway.start(input, callback)
    }

    override fun stop(callback: CommonCallbacks.CompletionCallback) {
        gateway.stop(callback)
    }

    override fun addStateListener(listener: SimulatorStatusListener) {
        gateway.addStateListener(listener)
    }

    override fun removeStateListener(listener: SimulatorStatusListener) {
        gateway.removeStateListener(listener)
    }
}

internal interface SimulatorGateway {
    fun isEnabled(): Boolean

    fun start(input: SimulatorInput, callback: CommonCallbacks.CompletionCallback)

    fun stop(callback: CommonCallbacks.CompletionCallback)

    fun addStateListener(listener: SimulatorStatusListener)

    fun removeStateListener(listener: SimulatorStatusListener)
}

private object SimulatorManagerGateway : SimulatorGateway {
    private val manager: SimulatorManager
        get() = SimulatorManager.getInstance()

    override fun isEnabled(): Boolean = manager.isSimulatorEnabled

    override fun start(input: SimulatorInput, callback: CommonCallbacks.CompletionCallback) {
        manager.enableSimulator(SimulatorInputMapper.map(input), callback)
    }

    override fun stop(callback: CommonCallbacks.CompletionCallback) {
        manager.disableSimulator(callback)
    }

    override fun addStateListener(listener: SimulatorStatusListener) {
        manager.addSimulatorStateListener(listener)
    }

    override fun removeStateListener(listener: SimulatorStatusListener) {
        manager.removeSimulatorStateListener(listener)
    }
}
