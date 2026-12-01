package dji.sampleV5.aircraft.models

import android.view.Surface
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import dji.v5.ux.util.ToastUtils
import dji.sdk.keyvalue.value.camera.CameraMode
import dji.sdk.keyvalue.value.airlink.ChannelPriority
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.camerastream.multicamera.MultiCameraStreamWidgetModel
import dji.v5.ux.media.camerastream.multicamera.model.CameraStreamEvent

const val TAG = "CameraStreamDetailFragmentVM"

class CameraStreamDetailVM internal constructor(
    private val streamModel: MultiCameraStreamWidgetModel
) : DJIViewModel() {

    constructor() : this(MultiCameraStreamWidgetModel())

    private val eventObserver = Observer<CameraStreamEvent> { event ->
        handleEvent(event)
    }

    init {
        streamModel.setup()
        streamModel.events.observeForever(eventObserver)
    }

    override fun onCleared() {
        super.onCleared()
        streamModel.setActiveCameraIndex(ComponentIndexType.UNKNOWN)
        streamModel.events.removeObserver(eventObserver)
        streamModel.cleanup()
    }

    fun setCameraIndex(cameraIndex: ComponentIndexType) {
        streamModel.setActiveCameraIndex(cameraIndex)
    }

    fun changeCameraLens(lensType: CameraVideoStreamSourceType) {
        streamModel.changeCameraLens(lensType)
    }

    fun putCameraStreamSurface(
        surface: Surface, width: Int, height: Int, scaleType: ICameraStreamManager.ScaleType
    ) {
        streamModel.putCameraStreamSurface(surface, width, height, scaleType)
    }

    fun removeCameraStreamSurface(surface: Surface) {
        streamModel.removeCameraStreamSurface(surface)
    }

    fun downloadYUVImageToLocal(format: ICameraStreamManager.FrameFormat, formatName: String) {
        streamModel.downloadYUVImageToLocal(format, formatName)
    }

    fun enableVisionAssist(enable: Boolean) {
        streamModel.enableVisionAssist(enable)
    }

    fun setVisionAssistViewDirection(direction: VisionAssistDirection) {
        streamModel.setVisionAssistViewDirection(direction)
    }

    fun beginDownloadStreamToLocal() {
        streamModel.beginDownloadStreamToLocal()
    }

    fun stopDownloadStreamToLocal() {
        streamModel.stopDownloadStreamToLocal()
    }

    fun setStreamEncoderBitrate(bitrate: Int) {
        streamModel.setStreamEncoderBitrate(bitrate)
    }

    fun getStreamEncoderBitrate(): Int = streamModel.getStreamEncoderBitrate()

    fun changeCameraMode(mode: CameraMode) {
        streamModel.changeCameraMode(mode)
    }

    fun setStreamPriority(priority: ChannelPriority) {
        streamModel.setStreamPriority(priority)
    }

    fun getStreamPriority(): ChannelPriority = streamModel.getStreamPriority()

    fun enableStream(enable: Boolean) {
        streamModel.enableStream(enable)
    }

    private fun handleEvent(event: CameraStreamEvent) {
        when (event) {
            is CameraStreamEvent.CaptureStarted ->
                ToastUtils.showToast("begin to save,${event.fileName}")
            is CameraStreamEvent.CaptureStopped ->
                ToastUtils.showToast("stop to save,${event.fileName}")
            CameraStreamEvent.CaptureAlreadyRunning ->
                ToastUtils.showToast("Pls stop first.")
            CameraStreamEvent.CaptureNotRunning ->
                ToastUtils.showToast("Pls begin first.")
            is CameraStreamEvent.FrameSaved ->
                ToastUtils.showToast("Save to : ${event.filePath}")
            is CameraStreamEvent.SaveFailed ->
                ToastUtils.showToast("Save fail : ${event.reason}")
            is CameraStreamEvent.VisionAssistResult -> {
                if (event.isSuccess) {
                    ToastUtils.showToast("enableVisionAssist onSuccess ${event.isEnabled}")
                } else {
                    ToastUtils.showToast(
                        "enableVisionAssist onFailure ${event.isEnabled},error:${event.error}"
                    )
                }
            }
            is CameraStreamEvent.VisionAssistDirectionResult -> {
                if (event.isSuccess) {
                    ToastUtils.showToast("set Direction onSuccess ${event.direction}")
                } else {
                    ToastUtils.showToast(
                        "set Direction onFailure ${event.direction},error:${event.error}"
                    )
                }
            }
        }
    }

    val availableLensListData: LiveData<List<CameraVideoStreamSourceType>>
        get() = streamModel.availableLensList

    val currentLensData: LiveData<CameraVideoStreamSourceType>
        get() = streamModel.currentLens

    val cameraName: LiveData<String>
        get() = streamModel.cameraName

    val isVisionAssistEnabled: LiveData<Boolean>
        get() = streamModel.isVisionAssistEnabled

    val visionAssistViewDirection: LiveData<VisionAssistDirection>
        get() = streamModel.visionAssistViewDirection

    val visionAssistViewDirectionRange: LiveData<List<VisionAssistDirection>>
        get() = streamModel.visionAssistViewDirectionRange

    val cameraStreamEnableMap: LiveData<Map<ComponentIndexType, Boolean>>
        get() = streamModel.cameraStreamEnableMap
}
