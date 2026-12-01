package com.dji.open.pilot.plugin.sampleitem.livestream.data

import android.content.Context
import dji.v5.ux.media.livestream.config.LiveStreamConfigStore
import dji.v5.ux.media.livestream.config.LiveStreamProtocol
import dji.v5.ux.media.livestream.config.PersistedLiveStreamConfig

/**
 * 插件侧直播配置持久化：只保存非敏感字段，密码与 token 仅保留在内存中。
 */
class PluginLiveStreamConfigStore(context: Context) : LiveStreamConfigStore {

    private val preferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    override fun load(): PersistedLiveStreamConfig = PersistedLiveStreamConfig(
        protocol = parseProtocol(preferences.getString(KEY_PROTOCOL, null)),
        rtmpUrl = preferences.getString(KEY_RTMP_URL, EMPTY) ?: EMPTY,
        rtspUserName = preferences.getString(KEY_RTSP_USER_NAME, EMPTY) ?: EMPTY,
        rtspPort = preferences.getInt(KEY_RTSP_PORT, 0),
        isRtspMisbEnabled = preferences.getBoolean(KEY_RTSP_MISB, false),
        gbServerIp = preferences.getString(KEY_GB_SERVER_IP, EMPTY) ?: EMPTY,
        gbServerPort = preferences.getInt(KEY_GB_SERVER_PORT, 0),
        gbServerId = preferences.getString(KEY_GB_SERVER_ID, EMPTY) ?: EMPTY,
        gbAgentId = preferences.getString(KEY_GB_AGENT_ID, EMPTY) ?: EMPTY,
        gbChannel = preferences.getString(KEY_GB_CHANNEL, EMPTY) ?: EMPTY,
        gbLocalPort = preferences.getInt(KEY_GB_LOCAL_PORT, 0),
        agoraChannelId = preferences.getString(KEY_AGORA_CHANNEL_ID, EMPTY) ?: EMPTY,
        agoraUid = preferences.getString(KEY_AGORA_UID, EMPTY) ?: EMPTY
    )

    override fun save(config: PersistedLiveStreamConfig) {
        preferences.edit()
            .putString(KEY_PROTOCOL, config.protocol.name)
            .putString(KEY_RTMP_URL, config.rtmpUrl)
            .putString(KEY_RTSP_USER_NAME, config.rtspUserName)
            .putInt(KEY_RTSP_PORT, config.rtspPort)
            .putBoolean(KEY_RTSP_MISB, config.isRtspMisbEnabled)
            .putString(KEY_GB_SERVER_IP, config.gbServerIp)
            .putInt(KEY_GB_SERVER_PORT, config.gbServerPort)
            .putString(KEY_GB_SERVER_ID, config.gbServerId)
            .putString(KEY_GB_AGENT_ID, config.gbAgentId)
            .putString(KEY_GB_CHANNEL, config.gbChannel)
            .putInt(KEY_GB_LOCAL_PORT, config.gbLocalPort)
            .putString(KEY_AGORA_CHANNEL_ID, config.agoraChannelId)
            .putString(KEY_AGORA_UID, config.agoraUid)
            .apply()
    }

    private fun parseProtocol(name: String?): LiveStreamProtocol =
        LiveStreamProtocol.values().firstOrNull { it.name == name } ?: LiveStreamProtocol.RTMP

    private companion object {
        const val PREF_NAME = "open_pilot_livestream_config"
        const val EMPTY = ""
        const val KEY_PROTOCOL = "protocol"
        const val KEY_RTMP_URL = "rtmp_url"
        const val KEY_RTSP_USER_NAME = "rtsp_user_name"
        const val KEY_RTSP_PORT = "rtsp_port"
        const val KEY_RTSP_MISB = "rtsp_misb"
        const val KEY_GB_SERVER_IP = "gb_server_ip"
        const val KEY_GB_SERVER_PORT = "gb_server_port"
        const val KEY_GB_SERVER_ID = "gb_server_id"
        const val KEY_GB_AGENT_ID = "gb_agent_id"
        const val KEY_GB_CHANNEL = "gb_channel"
        const val KEY_GB_LOCAL_PORT = "gb_local_port"
        const val KEY_AGORA_CHANNEL_ID = "agora_channel_id"
        const val KEY_AGORA_UID = "agora_uid"
    }
}
