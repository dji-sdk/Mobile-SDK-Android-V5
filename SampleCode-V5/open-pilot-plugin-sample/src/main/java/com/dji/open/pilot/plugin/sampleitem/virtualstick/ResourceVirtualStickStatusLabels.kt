package com.dji.open.pilot.plugin.sampleitem.virtualstick

import android.content.res.Resources
import com.dji.open.pilot.plugin.R

/**
 * 基于字符串资源的虚拟摇杆状态标签，随系统语言输出对应文案。
 */
class ResourceVirtualStickStatusLabels(private val resources: Resources) : VirtualStickStatusLabels {

    override fun label(field: VirtualStickStatusField): String =
        resources.getString(field.stringRes())

    private fun VirtualStickStatusField.stringRes(): Int = when (this) {
        VirtualStickStatusField.SPEED_LEVEL -> R.string.module_virtual_stick_state_speed_level
        VirtualStickStatusField.USE_RC_STICK -> R.string.module_virtual_stick_state_use_rc_stick
        VirtualStickStatusField.VIRTUAL_STICK_ENABLED -> R.string.module_virtual_stick_state_enabled
        VirtualStickStatusField.AUTHORITY_OWNER -> R.string.module_virtual_stick_state_authority_owner
        VirtualStickStatusField.CHANGE_REASON -> R.string.module_virtual_stick_state_change_reason
        VirtualStickStatusField.RC_STICK_VALUE -> R.string.module_virtual_stick_state_rc_stick_value
        VirtualStickStatusField.ADVANCED_MODE -> R.string.module_virtual_stick_state_advanced_mode
        VirtualStickStatusField.ADVANCED_PARAM -> R.string.module_virtual_stick_state_advanced_param
    }
}
