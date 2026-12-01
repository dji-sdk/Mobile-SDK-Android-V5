package dji.v5.ux.media.livestream.model

/**
 * 直播生命周期状态。
 */
enum class LiveStreamState {
    IDLE,
    STARTING,
    STREAMING,
    STOPPING,
    ERROR
}
