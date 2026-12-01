package com.dji.open.pilot.plugin.sampleitem.livestream

import android.content.Context
import android.text.InputType
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import com.dji.open.pilot.plugin.R
import dji.v5.ux.media.livestream.config.LiveStreamProtocol
import dji.v5.ux.media.livestream.config.LiveStreamRuntimeConfig
import dji.v5.ux.media.livestream.config.PersistedLiveStreamConfig
import dji.v5.ux.util.ToastUtils.showToast

/**
 * 直播协议配置弹窗。密码与 token 只存在于输入框和返回的内存配置对象中，不参与持久化。
 * 校验失败时给出本地化提示并终止确认流程。
 */
internal class LiveStreamConfigDialog(
    private val context: Context,
    private val onConfirmed: (ConfigResult) -> Unit
) {

    data class ConfigResult(
        val protocol: LiveStreamProtocol,
        val runtimeConfig: LiveStreamRuntimeConfig,
        val persistedConfig: PersistedLiveStreamConfig
    )

    private class ConfigForm {
        val inputs = mutableListOf<EditText>()
        var misbCheckBox: CheckBox? = null
    }

    fun show(protocol: LiveStreamProtocol, persisted: PersistedLiveStreamConfig) {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (DIALOG_PADDING_DP * context.resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        val form = buildConfigForm(protocol, container, persisted)

        AlertDialog.Builder(context)
            .setTitle(configTitleRes(protocol))
            .setView(container)
            .setPositiveButton(R.string.module_livestream_confirm) { _, _ ->
                confirm(protocol, form, persisted)
            }
            .setNegativeButton(R.string.module_livestream_cancel, null)
            .show()
    }

    private fun confirm(
        protocol: LiveStreamProtocol,
        form: ConfigForm,
        persisted: PersistedLiveStreamConfig
    ) {
        val values = form.inputs.map { it.text.toString().trim() }
        if (values.any { it.isEmpty() }) {
            showToast(context.getString(R.string.module_livestream_input_empty))
            return
        }
        val result = when (protocol) {
            LiveStreamProtocol.RTMP -> confirmRtmp(values, persisted)
            LiveStreamProtocol.RTSP -> confirmRtsp(values, form.misbCheckBox?.isChecked == true, persisted)
            LiveStreamProtocol.GB28181 -> confirmGb28181(values, persisted)
            LiveStreamProtocol.AGORA -> confirmAgora(values, persisted)
        } ?: return
        onConfirmed(result)
    }

    private fun confirmRtmp(
        values: List<String>,
        persisted: PersistedLiveStreamConfig
    ): ConfigResult = ConfigResult(
        protocol = LiveStreamProtocol.RTMP,
        runtimeConfig = LiveStreamRuntimeConfig.Rtmp(values[0]),
        persistedConfig = persisted.copy(protocol = LiveStreamProtocol.RTMP, rtmpUrl = values[0])
    )

    private fun confirmRtsp(
        values: List<String>,
        isMisbEnabled: Boolean,
        persisted: PersistedLiveStreamConfig
    ): ConfigResult? {
        val port = values[2].toIntOrNull()
        if (port == null) {
            showToast(context.getString(R.string.module_livestream_port_invalid))
            return null
        }
        return ConfigResult(
            protocol = LiveStreamProtocol.RTSP,
            runtimeConfig = LiveStreamRuntimeConfig.Rtsp(values[0], values[1], port, isMisbEnabled),
            persistedConfig = persisted.copy(
                protocol = LiveStreamProtocol.RTSP,
                rtspUserName = values[0],
                rtspPort = port,
                isRtspMisbEnabled = isMisbEnabled
            )
        )
    }

    private fun confirmGb28181(
        values: List<String>,
        persisted: PersistedLiveStreamConfig
    ): ConfigResult? {
        val serverPort = values[1].toIntOrNull()
        val localPort = values[5].toIntOrNull()
        if (serverPort == null || localPort == null) {
            showToast(context.getString(R.string.module_livestream_port_invalid))
            return null
        }
        return ConfigResult(
            protocol = LiveStreamProtocol.GB28181,
            runtimeConfig = LiveStreamRuntimeConfig.Gb28181(
                values[0],
                serverPort,
                values[2],
                values[3],
                values[4],
                localPort,
                values[6]
            ),
            persistedConfig = persisted.copy(
                protocol = LiveStreamProtocol.GB28181,
                gbServerIp = values[0],
                gbServerPort = serverPort,
                gbServerId = values[2],
                gbAgentId = values[3],
                gbChannel = values[4],
                gbLocalPort = localPort
            )
        )
    }

    private fun confirmAgora(
        values: List<String>,
        persisted: PersistedLiveStreamConfig
    ): ConfigResult = ConfigResult(
        protocol = LiveStreamProtocol.AGORA,
        runtimeConfig = LiveStreamRuntimeConfig.Agora(values[0], values[1], values[2]),
        persistedConfig = persisted.copy(
            protocol = LiveStreamProtocol.AGORA,
            agoraChannelId = values[0],
            agoraUid = values[2]
        )
    )

    private fun buildConfigForm(
        protocol: LiveStreamProtocol,
        container: LinearLayout,
        persisted: PersistedLiveStreamConfig
    ): ConfigForm = when (protocol) {
        LiveStreamProtocol.RTMP -> buildRtmpForm(container, persisted)
        LiveStreamProtocol.RTSP -> buildRtspForm(container, persisted)
        LiveStreamProtocol.GB28181 -> buildGb28181Form(container, persisted)
        LiveStreamProtocol.AGORA -> buildAgoraForm(container, persisted)
    }

    private fun buildRtmpForm(
        container: LinearLayout,
        persisted: PersistedLiveStreamConfig
    ): ConfigForm {
        val form = ConfigForm()
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_rtmp_url,
            persisted.rtmpUrl,
            isSecret = false,
            isNumeric = false
        )
        return form
    }

    private fun buildRtspForm(
        container: LinearLayout,
        persisted: PersistedLiveStreamConfig
    ): ConfigForm {
        val form = ConfigForm()
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_rtsp_username,
            persisted.rtspUserName,
            isSecret = false,
            isNumeric = false
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_rtsp_password,
            "",
            isSecret = true,
            isNumeric = false
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_rtsp_port,
            portText(persisted.rtspPort),
            isSecret = false,
            isNumeric = true
        )
        form.misbCheckBox = CheckBox(context).apply {
            text = context.getString(R.string.module_livestream_hint_rtsp_misb)
            isChecked = persisted.isRtspMisbEnabled
        }.also { container.addView(it) }
        return form
    }

    private fun buildGb28181Form(
        container: LinearLayout,
        persisted: PersistedLiveStreamConfig
    ): ConfigForm {
        val form = ConfigForm()
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_gb_server_ip,
            persisted.gbServerIp,
            isSecret = false,
            isNumeric = false
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_gb_server_port,
            portText(persisted.gbServerPort),
            isSecret = false,
            isNumeric = true
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_gb_server_id,
            persisted.gbServerId,
            isSecret = false,
            isNumeric = false
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_gb_agent_id,
            persisted.gbAgentId,
            isSecret = false,
            isNumeric = false
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_gb_channel,
            persisted.gbChannel,
            isSecret = false,
            isNumeric = false
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_gb_local_port,
            portText(persisted.gbLocalPort),
            isSecret = false,
            isNumeric = true
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_gb_password,
            "",
            isSecret = true,
            isNumeric = false
        )
        return form
    }

    private fun buildAgoraForm(
        container: LinearLayout,
        persisted: PersistedLiveStreamConfig
    ): ConfigForm {
        val form = ConfigForm()
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_agora_channel_id,
            persisted.agoraChannelId,
            isSecret = false,
            isNumeric = false
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_agora_token,
            "",
            isSecret = true,
            isNumeric = false
        )
        form.inputs += addField(
            container,
            R.string.module_livestream_hint_agora_uid,
            persisted.agoraUid,
            isSecret = false,
            isNumeric = false
        )
        return form
    }

    private fun addField(
        container: LinearLayout,
        @StringRes hintRes: Int,
        value: String,
        isSecret: Boolean,
        isNumeric: Boolean
    ): EditText {
        val editText = EditText(context).apply {
            hint = context.getString(hintRes)
            setText(value)
            inputType = when {
                isSecret -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                isNumeric -> InputType.TYPE_CLASS_NUMBER
                else -> InputType.TYPE_CLASS_TEXT
            }
        }
        container.addView(editText)
        return editText
    }

    private fun portText(port: Int): String = if (port > 0) port.toString() else ""

    private fun configTitleRes(protocol: LiveStreamProtocol): Int = when (protocol) {
        LiveStreamProtocol.RTMP -> R.string.module_livestream_rtmp_title
        LiveStreamProtocol.RTSP -> R.string.module_livestream_rtsp_title
        LiveStreamProtocol.GB28181 -> R.string.module_livestream_gb28181_title
        LiveStreamProtocol.AGORA -> R.string.module_livestream_agora_title
    }

    private companion object {
        const val DIALOG_PADDING_DP = 16
    }
}
