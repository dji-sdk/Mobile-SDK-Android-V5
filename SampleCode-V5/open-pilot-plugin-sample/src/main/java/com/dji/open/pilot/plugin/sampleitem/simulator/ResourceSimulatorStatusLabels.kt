package com.dji.open.pilot.plugin.sampleitem.simulator

import android.content.res.Resources
import com.dji.open.pilot.plugin.R
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusField
import dji.v5.ux.training.simulatorcontrol.model.SimulatorStatusLabels

/**
 * 基于字符串资源的状态标签提供者，随系统语言输出对应文案。
 */
class ResourceSimulatorStatusLabels(private val resources: Resources) : SimulatorStatusLabels {

    override fun label(field: SimulatorStatusField): String =
        resources.getString(field.stringRes())

    private fun SimulatorStatusField.stringRes(): Int = when (this) {
        SimulatorStatusField.MOTOR_ON -> R.string.module_simulator_state_motor_on
        SimulatorStatusField.IN_THE_AIR -> R.string.module_simulator_state_in_the_air
        SimulatorStatusField.ROLL -> R.string.module_simulator_state_roll
        SimulatorStatusField.PITCH -> R.string.module_simulator_state_pitch
        SimulatorStatusField.YAW -> R.string.module_simulator_state_yaw
        SimulatorStatusField.POSITION_X -> R.string.module_simulator_state_position_x
        SimulatorStatusField.POSITION_Y -> R.string.module_simulator_state_position_y
        SimulatorStatusField.POSITION_Z -> R.string.module_simulator_state_position_z
        SimulatorStatusField.LATITUDE -> R.string.module_simulator_state_latitude
        SimulatorStatusField.LONGITUDE -> R.string.module_simulator_state_longitude
    }
}
