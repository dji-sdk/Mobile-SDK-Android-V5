package dji.v5.ux.media.livestream.internal

import android.view.Surface
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.lib.codec.model.FrameInfo
import dji.v5.manager.datacenter.livestream.LiveStreamSettings
import dji.v5.manager.datacenter.livestream.LiveStreamStatusListener
import dji.v5.manager.datacenter.livestream.LiveVideoBitrateMode
import dji.v5.manager.datacenter.livestream.StreamQuality
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.livestream.config.LiveStreamRuntimeConfig

/**
 * 只封装 `MediaDataCenter.liveStreamManager` 与 `cameraStreamManager` 的直播能力，
 * 便于在没有 Binder 的 JVM 测试中替换为 Fake。
 */
internal interface LiveStreamGateway {

    fun isStreaming(): Boolean

    fun startStream(callback: CommonCallbacks.CompletionCallback)

    fun stopStream(callback: CommonCallbacks.CompletionCallback?)

    fun setCameraIndex(cameraIndex: ComponentIndexType)

    fun setQuality(quality: StreamQuality)

    fun setLiveStreamScaleType(scaleType: ICameraStreamManager.ScaleType)

    fun setBitrateMode(mode: LiveVideoBitrateMode)

    fun setBitrate(bitrate: Int)

    fun buildSettings(config: LiveStreamRuntimeConfig): LiveStreamSettings

    fun applySettings(settings: LiveStreamSettings)

    fun addStatusListener(listener: LiveStreamStatusListener)

    fun removeStatusListener(listener: LiveStreamStatusListener)

    fun addAvailableCameraListener(listener: ICameraStreamManager.AvailableCameraUpdatedListener)

    fun removeAvailableCameraListener(listener: ICameraStreamManager.AvailableCameraUpdatedListener)

    fun putCameraStreamSurface(
        cameraIndex: ComponentIndexType,
        surface: Surface,
        width: Int,
        height: Int,
        scaleType: ICameraStreamManager.ScaleType
    )

    fun removeCameraStreamSurface(surface: Surface)

    fun getAircraftStreamFrameInfo(cameraIndex: ComponentIndexType): FrameInfo?
}
