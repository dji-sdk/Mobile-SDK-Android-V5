package dji.v5.ux.media.livestream.internal

import android.view.Surface
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.lib.codec.model.FrameInfo
import dji.v5.manager.datacenter.MediaDataCenter
import dji.v5.manager.datacenter.livestream.LiveStreamSettings
import dji.v5.manager.datacenter.livestream.LiveStreamStatusListener
import dji.v5.manager.datacenter.livestream.LiveStreamType
import dji.v5.manager.datacenter.livestream.LiveVideoBitrateMode
import dji.v5.manager.datacenter.livestream.StreamQuality
import dji.v5.manager.datacenter.livestream.settings.AgoraSettings
import dji.v5.manager.datacenter.livestream.settings.GB28181Settings
import dji.v5.manager.datacenter.livestream.settings.RtmpSettings
import dji.v5.manager.datacenter.livestream.settings.RtspSettings
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.manager.interfaces.ILiveStreamManager
import dji.v5.ux.media.livestream.config.LiveStreamRuntimeConfig

/**
 * 生产环境实现，所有调用都经 `MediaDataCenter` 转发给 SDK。
 */
internal object DefaultLiveStreamGateway : LiveStreamGateway {

    private val streamManager: ILiveStreamManager
        get() = MediaDataCenter.getInstance().liveStreamManager

    private val cameraManager: ICameraStreamManager
        get() = MediaDataCenter.getInstance().cameraStreamManager

    override fun isStreaming(): Boolean = streamManager.isStreaming

    override fun startStream(callback: CommonCallbacks.CompletionCallback) {
        streamManager.startStream(callback)
    }

    override fun stopStream(callback: CommonCallbacks.CompletionCallback?) {
        streamManager.stopStream(callback)
    }

    override fun setCameraIndex(cameraIndex: ComponentIndexType) {
        streamManager.cameraIndex = cameraIndex
    }

    override fun setQuality(quality: StreamQuality) {
        streamManager.liveStreamQuality = quality
    }

    override fun setLiveStreamScaleType(scaleType: ICameraStreamManager.ScaleType) {
        streamManager.liveStreamScaleType = scaleType
    }

    override fun setBitrateMode(mode: LiveVideoBitrateMode) {
        streamManager.liveVideoBitrateMode = mode
    }

    override fun setBitrate(bitrate: Int) {
        streamManager.liveVideoBitrate = bitrate
    }

    override fun buildSettings(config: LiveStreamRuntimeConfig): LiveStreamSettings {
        val builder = LiveStreamSettings.Builder()
        return when (config) {
            is LiveStreamRuntimeConfig.Rtmp -> builder
                .setLiveStreamType(LiveStreamType.RTMP)
                .setRtmpSettings(RtmpSettings.Builder().setUrl(config.rtmpUrl).build())
                .build()

            is LiveStreamRuntimeConfig.Rtsp -> builder
                .setLiveStreamType(LiveStreamType.RTSP)
                .setRtspSettings(
                    RtspSettings.Builder()
                        .setUserName(config.userName)
                        .setPassWord(config.password)
                        .setPort(config.port)
                        .setMisbEnabled(config.isMisbEnabled)
                        .build()
                )
                .build()

            is LiveStreamRuntimeConfig.Gb28181 -> builder
                .setLiveStreamType(LiveStreamType.GB28181)
                .setGB28181Settings(
                    GB28181Settings.Builder()
                        .setServerIP(config.serverIp)
                        .setServerPort(config.serverPort)
                        .setServerID(config.serverId)
                        .setAgentID(config.agentId)
                        .setChannel(config.channel)
                        .setLocalPort(config.localPort)
                        .setPassword(config.password)
                        .build()
                )
                .build()

            is LiveStreamRuntimeConfig.Agora -> builder
                .setLiveStreamType(LiveStreamType.AGORA)
                .setAgoraSettings(
                    AgoraSettings.Builder()
                        .setChannelId(config.channelId)
                        .setToken(config.token)
                        .setUid(config.uid)
                        .setEnableSafety(false)
                        .build()
                )
                .build()
        }
    }

    override fun applySettings(settings: LiveStreamSettings) {
        streamManager.liveStreamSettings = settings
    }

    override fun addStatusListener(listener: LiveStreamStatusListener) {
        streamManager.addLiveStreamStatusListener(listener)
    }

    override fun removeStatusListener(listener: LiveStreamStatusListener) {
        streamManager.removeLiveStreamStatusListener(listener)
    }

    override fun addAvailableCameraListener(
        listener: ICameraStreamManager.AvailableCameraUpdatedListener
    ) {
        cameraManager.addAvailableCameraUpdatedListener(listener)
    }

    override fun removeAvailableCameraListener(
        listener: ICameraStreamManager.AvailableCameraUpdatedListener
    ) {
        cameraManager.removeAvailableCameraUpdatedListener(listener)
    }

    override fun putCameraStreamSurface(
        cameraIndex: ComponentIndexType,
        surface: Surface,
        width: Int,
        height: Int,
        scaleType: ICameraStreamManager.ScaleType
    ) {
        cameraManager.putCameraStreamSurface(cameraIndex, surface, width, height, scaleType)
    }

    override fun removeCameraStreamSurface(surface: Surface) {
        cameraManager.removeCameraStreamSurface(surface)
    }

    override fun getAircraftStreamFrameInfo(cameraIndex: ComponentIndexType): FrameInfo? =
        cameraManager.getAircraftStreamFrameInfo(cameraIndex)
}
