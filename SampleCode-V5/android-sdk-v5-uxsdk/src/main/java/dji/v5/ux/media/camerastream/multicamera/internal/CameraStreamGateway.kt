package dji.v5.ux.media.camerastream.multicamera.internal

import android.view.Surface
import dji.sdk.keyvalue.value.airlink.ChannelPriority
import dji.sdk.keyvalue.value.camera.CameraMode
import dji.sdk.keyvalue.value.camera.CameraType
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.interfaces.ICameraStreamManager

internal interface CameraStreamGateway {

    val isLocalLinkMode: Boolean

    /**
     * 码流管理器的实际实现类名（诊断用）。
     *
     * 插件进程看不到 `RemoteDJIVideoManager` 的 delegate 是否注入成功，
     * 但实现类名可反证 `CameraStreamManager.init` 有没有按远程模式分流出
     * `RemoteCameraStreamManager` —— 对应排查手册的 ★1。
     */
    val streamManagerImplName: String

    fun addAvailableCameraListener(listener: ICameraStreamManager.AvailableCameraUpdatedListener)

    fun removeAvailableCameraListener(listener: ICameraStreamManager.AvailableCameraUpdatedListener)

    fun addVisionAssistListener(listener: ICameraStreamManager.VisionAssistStatusListener)

    fun removeVisionAssistListener(listener: ICameraStreamManager.VisionAssistStatusListener)

    fun addFrameListener(
        cameraIndex: ComponentIndexType,
        format: ICameraStreamManager.FrameFormat,
        listener: ICameraStreamManager.CameraFrameListener
    )

    fun removeFrameListener(listener: ICameraStreamManager.CameraFrameListener)

    fun addReceiveStreamListener(
        cameraIndex: ComponentIndexType,
        listener: ICameraStreamManager.ReceiveStreamListener
    )

    fun removeReceiveStreamListener(listener: ICameraStreamManager.ReceiveStreamListener)

    fun putCameraStreamSurface(
        cameraIndex: ComponentIndexType,
        surface: Surface,
        width: Int,
        height: Int,
        scaleType: ICameraStreamManager.ScaleType
    )

    fun removeCameraStreamSurface(surface: Surface)

    fun enableVisionAssist(isEnabled: Boolean, callback: CommonCallbacks.CompletionCallback)

    fun setVisionAssistViewDirection(
        direction: VisionAssistDirection,
        callback: CommonCallbacks.CompletionCallback
    )

    fun setStreamEncoderBitrate(cameraIndex: ComponentIndexType, bitrate: Int)

    fun getStreamEncoderBitrate(cameraIndex: ComponentIndexType): Int

    fun setStreamPriority(cameraIndex: ComponentIndexType, priority: ChannelPriority)

    fun getStreamPriority(cameraIndex: ComponentIndexType): ChannelPriority

    fun enableStream(cameraIndex: ComponentIndexType, isEnabled: Boolean)

    fun listenCameraType(
        owner: Any,
        cameraIndex: ComponentIndexType,
        onChange: (CameraType?) -> Unit
    )

    fun cancelCameraType(owner: Any, cameraIndex: ComponentIndexType)

    fun listenMotorsOn(owner: Any, onChange: (Boolean) -> Unit)

    fun cancelMotorsOn(owner: Any)

    fun listenLensList(
        owner: Any,
        cameraIndex: ComponentIndexType,
        onChange: (List<CameraVideoStreamSourceType>) -> Unit
    )

    fun cancelLensList(owner: Any, cameraIndex: ComponentIndexType)

    fun listenCurrentLens(
        owner: Any,
        cameraIndex: ComponentIndexType,
        onChange: (CameraVideoStreamSourceType?) -> Unit
    )

    fun cancelCurrentLens(owner: Any, cameraIndex: ComponentIndexType)

    fun setCameraLens(cameraIndex: ComponentIndexType, lensType: CameraVideoStreamSourceType)

    fun setCameraMode(mode: CameraMode)

    fun listenCameraMode(owner: Any, onChange: (CameraMode?) -> Unit)

    fun cancelCameraMode(owner: Any)
}
