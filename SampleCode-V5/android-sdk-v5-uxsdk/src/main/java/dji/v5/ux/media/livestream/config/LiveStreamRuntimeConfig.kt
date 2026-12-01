package dji.v5.ux.media.livestream.config

/**
 * 直播运行期配置，包含密码 / token 等敏感字段，只允许在内存中传递，
 * 禁止落盘或写入日志。持久化请使用 [PersistedLiveStreamConfig]。
 */
sealed interface LiveStreamRuntimeConfig {

    val protocol: LiveStreamProtocol

    data class Rtmp(
        val rtmpUrl: String
    ) : LiveStreamRuntimeConfig {
        override val protocol: LiveStreamProtocol
            get() = LiveStreamProtocol.RTMP
    }

    data class Rtsp(
        val userName: String,
        val password: String,
        val port: Int,
        val isMisbEnabled: Boolean = false
    ) : LiveStreamRuntimeConfig {
        override val protocol: LiveStreamProtocol
            get() = LiveStreamProtocol.RTSP
    }

    data class Gb28181(
        val serverIp: String,
        val serverPort: Int,
        val serverId: String,
        val agentId: String,
        val channel: String,
        val localPort: Int,
        val password: String
    ) : LiveStreamRuntimeConfig {
        override val protocol: LiveStreamProtocol
            get() = LiveStreamProtocol.GB28181
    }

    data class Agora(
        val channelId: String,
        val token: String,
        val uid: String
    ) : LiveStreamRuntimeConfig {
        override val protocol: LiveStreamProtocol
            get() = LiveStreamProtocol.AGORA
    }
}
