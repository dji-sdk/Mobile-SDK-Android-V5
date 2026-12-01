package dji.v5.ux.media.livestream.config

/**
 * 直播协议类型，与 SDK 的 [dji.v5.manager.datacenter.livestream.LiveStreamType] 一一对应。
 */
enum class LiveStreamProtocol {
    RTMP,
    RTSP,
    GB28181,
    AGORA
}
