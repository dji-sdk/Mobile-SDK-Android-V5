package dji.v5.ux.training.simulatorcontrol.internal

import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.v5.manager.aircraft.simulator.InitializationSettings
import dji.v5.ux.training.simulatorcontrol.model.SimulatorInput

internal object SimulatorInputMapper {
    fun map(input: SimulatorInput): InitializationSettings {
        val location = LocationCoordinate2D(input.latitude, input.longitude)
        return InitializationSettings.createInstance(location, input.satelliteCount)
    }
}
