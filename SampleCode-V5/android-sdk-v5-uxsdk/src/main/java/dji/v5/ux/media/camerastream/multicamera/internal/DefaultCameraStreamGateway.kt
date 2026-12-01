package dji.v5.ux.media.camerastream.multicamera.internal

import android.view.Surface
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.value.airlink.ChannelPriority
import dji.sdk.keyvalue.value.camera.CameraMode
import dji.sdk.keyvalue.value.camera.CameraType
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.common.callback.CommonCallbacks
import dji.v5.et.cancelListen
import dji.v5.et.create
import dji.v5.et.listen
import dji.v5.et.set
import dji.v5.manager.datacenter.MediaDataCenter
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.utils.inner.SDKConfig

internal object DefaultCameraStreamGateway : CameraStreamGateway {

    private val manager: ICameraStreamManager
        get() = MediaDataCenter.getInstance().cameraStreamManager

    override val isLocalLinkMode: Boolean
        get() = SDKConfig.getInstance().isLocalLinkMode()

    override val streamManagerImplName: String
        get() = manager.javaClass.simpleName

    override fun addAvailableCameraListener(listener: ICameraStreamManager.AvailableCameraUpdatedListener) {
        manager.addAvailableCameraUpdatedListener(listener)
    }

    override fun removeAvailableCameraListener(listener: ICameraStreamManager.AvailableCameraUpdatedListener) {
        manager.removeAvailableCameraUpdatedListener(listener)
    }

    override fun addVisionAssistListener(listener: ICameraStreamManager.VisionAssistStatusListener) {
        manager.addVisionAssistStatusListener(listener)
    }

    override fun removeVisionAssistListener(listener: ICameraStreamManager.VisionAssistStatusListener) {
        manager.removeVisionAssistStatusListener(listener)
    }

    override fun addFrameListener(
        cameraIndex: ComponentIndexType,
        format: ICameraStreamManager.FrameFormat,
        listener: ICameraStreamManager.CameraFrameListener
    ) {
        manager.addFrameListener(cameraIndex, format, listener)
    }

    override fun removeFrameListener(listener: ICameraStreamManager.CameraFrameListener) {
        manager.removeFrameListener(listener)
    }

    override fun addReceiveStreamListener(
        cameraIndex: ComponentIndexType,
        listener: ICameraStreamManager.ReceiveStreamListener
    ) {
        manager.addReceiveStreamListener(cameraIndex, listener)
    }

    override fun removeReceiveStreamListener(listener: ICameraStreamManager.ReceiveStreamListener) {
        manager.removeReceiveStreamListener(listener)
    }

    override fun putCameraStreamSurface(
        cameraIndex: ComponentIndexType,
        surface: Surface,
        width: Int,
        height: Int,
        scaleType: ICameraStreamManager.ScaleType
    ) {
        manager.putCameraStreamSurface(cameraIndex, surface, width, height, scaleType)
    }

    override fun removeCameraStreamSurface(surface: Surface) {
        manager.removeCameraStreamSurface(surface)
    }

    override fun enableVisionAssist(
        isEnabled: Boolean,
        callback: CommonCallbacks.CompletionCallback
    ) {
        manager.enableVisionAssist(isEnabled, callback)
    }

    override fun setVisionAssistViewDirection(
        direction: VisionAssistDirection,
        callback: CommonCallbacks.CompletionCallback
    ) {
        manager.setVisionAssistViewDirection(direction, callback)
    }

    override fun setStreamEncoderBitrate(cameraIndex: ComponentIndexType, bitrate: Int) {
        manager.setStreamEncoderBitrate(cameraIndex, bitrate)
    }

    override fun getStreamEncoderBitrate(cameraIndex: ComponentIndexType): Int {
        return manager.getStreamEncoderBitrate(cameraIndex)
    }

    override fun setStreamPriority(cameraIndex: ComponentIndexType, priority: ChannelPriority) {
        manager.setStreamPriority(cameraIndex, priority)
    }

    override fun getStreamPriority(cameraIndex: ComponentIndexType): ChannelPriority {
        return manager.getStreamPriority(cameraIndex)
    }

    override fun enableStream(cameraIndex: ComponentIndexType, isEnabled: Boolean) {
        manager.enableStream(cameraIndex, isEnabled)
    }

    override fun listenCameraType(
        owner: Any,
        cameraIndex: ComponentIndexType,
        onChange: (CameraType?) -> Unit
    ) {
        CameraKey.KeyCameraType.create(cameraIndex).listen(owner) { onChange(it) }
    }

    override fun cancelCameraType(owner: Any, cameraIndex: ComponentIndexType) {
        CameraKey.KeyCameraType.create(cameraIndex).cancelListen(owner)
    }

    override fun listenMotorsOn(owner: Any, onChange: (Boolean) -> Unit) {
        FlightControllerKey.KeyAreMotorsOn.create().listen(owner) { onChange(it == true) }
    }

    override fun cancelMotorsOn(owner: Any) {
        FlightControllerKey.KeyAreMotorsOn.create().cancelListen(owner)
    }

    override fun listenLensList(
        owner: Any,
        cameraIndex: ComponentIndexType,
        onChange: (List<CameraVideoStreamSourceType>) -> Unit
    ) {
        CameraKey.KeyCameraVideoStreamSourceRange.create(cameraIndex).listen(owner) {
            onChange(it ?: emptyList())
        }
    }

    override fun cancelLensList(owner: Any, cameraIndex: ComponentIndexType) {
        CameraKey.KeyCameraVideoStreamSourceRange.create(cameraIndex).cancelListen(owner)
    }

    override fun listenCurrentLens(
        owner: Any,
        cameraIndex: ComponentIndexType,
        onChange: (CameraVideoStreamSourceType?) -> Unit
    ) {
        CameraKey.KeyCameraVideoStreamSource.create(cameraIndex).listen(owner) { onChange(it) }
    }

    override fun cancelCurrentLens(owner: Any, cameraIndex: ComponentIndexType) {
        CameraKey.KeyCameraVideoStreamSource.create(cameraIndex).cancelListen(owner)
    }

    override fun setCameraLens(cameraIndex: ComponentIndexType, lensType: CameraVideoStreamSourceType) {
        CameraKey.KeyCameraVideoStreamSource.create(cameraIndex).set(lensType)
    }

    override fun setCameraMode(mode: CameraMode) {
        CameraKey.KeyCameraMode.create().set(mode)
    }

    override fun listenCameraMode(owner: Any, onChange: (CameraMode?) -> Unit) {
        CameraKey.KeyCameraMode.create().listen(owner) { onChange(it) }
    }

    override fun cancelCameraMode(owner: Any) {
        CameraKey.KeyCameraMode.create().cancelListen(owner)
    }
}
