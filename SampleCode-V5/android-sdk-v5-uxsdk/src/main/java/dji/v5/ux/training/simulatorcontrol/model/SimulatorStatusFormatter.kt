package dji.v5.ux.training.simulatorcontrol.model

import dji.v5.manager.aircraft.simulator.SimulatorState

/**
 * 模拟器状态文本中的字段，顺序与展示顺序一致。
 */
enum class SimulatorStatusField {
    MOTOR_ON,
    IN_THE_AIR,
    ROLL,
    PITCH,
    YAW,
    POSITION_X,
    POSITION_Y,
    POSITION_Z,
    LATITUDE,
    LONGITUDE
}

/**
 * 状态字段标签提供者，便于调用方注入本地化文案。
 */
fun interface SimulatorStatusLabels {
    fun label(field: SimulatorStatusField): String
}

/**
 * 将 [SimulatorState] 格式化为模拟器状态文本，每行格式为 `Label : value`。
 */
class SimulatorStatusFormatter(private val labels: SimulatorStatusLabels) {

    fun format(state: SimulatorState): String = buildString {
        appendStatusLine(labels.label(SimulatorStatusField.MOTOR_ON), state.areMotorsOn())
        appendStatusLine(labels.label(SimulatorStatusField.IN_THE_AIR), state.isFlying)
        appendStatusLine(labels.label(SimulatorStatusField.ROLL), state.roll)
        appendStatusLine(labels.label(SimulatorStatusField.PITCH), state.pitch)
        appendStatusLine(labels.label(SimulatorStatusField.YAW), state.yaw)
        appendStatusLine(labels.label(SimulatorStatusField.POSITION_X), state.positionX)
        appendStatusLine(labels.label(SimulatorStatusField.POSITION_Y), state.positionY)
        appendStatusLine(labels.label(SimulatorStatusField.POSITION_Z), state.positionZ)
        appendStatusLine(labels.label(SimulatorStatusField.LATITUDE), state.location.latitude)
        appendStatusLine(labels.label(SimulatorStatusField.LONGITUDE), state.location.longitude)
    }

    private fun StringBuilder.appendStatusLine(label: String, value: Any?) {
        append(label).append(" : ").append(value).append('\n')
    }
}
