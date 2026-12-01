package com.dji.open.pilot.plugin.sampleitem.virtualstick

/**
 * 虚拟摇杆状态文本字段，顺序与展示顺序一致。
 */
enum class VirtualStickStatusField {
    SPEED_LEVEL,
    USE_RC_STICK,
    VIRTUAL_STICK_ENABLED,
    AUTHORITY_OWNER,
    CHANGE_REASON,
    RC_STICK_VALUE,
    ADVANCED_MODE,
    ADVANCED_PARAM
}

/**
 * 状态字段标签提供者，便于调用方注入本地化文案。
 */
fun interface VirtualStickStatusLabels {
    fun label(field: VirtualStickStatusField): String
}

data class VirtualStickStatusSnapshot(
    val speedLevel: Double,
    val useRcStick: Boolean,
    val isVirtualStickEnabled: Boolean,
    val controlAuthorityOwner: String,
    val changeReason: String,
    val rcStickValue: String,
    val isAdvancedModeEnabled: Boolean,
    val advancedParamJson: String
)

/**
 * 将状态快照格式化为多行文本，每行格式为 `Label : value`，与 SimulatorStatusFormatter 保持一致。
 */
class VirtualStickStatusFormatter(private val labels: VirtualStickStatusLabels) {

    fun format(snapshot: VirtualStickStatusSnapshot): String = buildString {
        appendStatusLine(labels.label(VirtualStickStatusField.SPEED_LEVEL), snapshot.speedLevel)
        appendStatusLine(labels.label(VirtualStickStatusField.USE_RC_STICK), snapshot.useRcStick)
        appendStatusLine(labels.label(VirtualStickStatusField.VIRTUAL_STICK_ENABLED), snapshot.isVirtualStickEnabled)
        appendStatusLine(labels.label(VirtualStickStatusField.AUTHORITY_OWNER), snapshot.controlAuthorityOwner)
        appendStatusLine(labels.label(VirtualStickStatusField.CHANGE_REASON), snapshot.changeReason)
        appendStatusLine(labels.label(VirtualStickStatusField.RC_STICK_VALUE), snapshot.rcStickValue)
        appendStatusLine(labels.label(VirtualStickStatusField.ADVANCED_MODE), snapshot.isAdvancedModeEnabled)
        appendStatusLine(labels.label(VirtualStickStatusField.ADVANCED_PARAM), snapshot.advancedParamJson)
    }

    private fun StringBuilder.appendStatusLine(label: String, value: Any?) {
        append(label).append(" : ").append(value).append('\n')
    }
}
