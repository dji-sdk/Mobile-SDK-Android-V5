package dji.v5.ux.media.livestream.config

/**
 * 可持久化的直播配置，只包含协议、非敏感地址字段、端口和开关。
 * 严禁在此类中增加密码、token 或通用原始 JSON 字段。
 */
data class PersistedLiveStreamConfig(
    val protocol: LiveStreamProtocol = LiveStreamProtocol.RTMP,
    val rtmpUrl: String = "",
    val rtspUserName: String = "",
    val rtspPort: Int = 0,
    val isRtspMisbEnabled: Boolean = false,
    val gbServerIp: String = "",
    val gbServerPort: Int = 0,
    val gbServerId: String = "",
    val gbAgentId: String = "",
    val gbChannel: String = "",
    val gbLocalPort: Int = 0,
    val agoraChannelId: String = "",
    val agoraUid: String = ""
)
