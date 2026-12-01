package com.dji.open.pilot.plugin.sampleitem.camerastream

import android.view.Surface
import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.Event
import com.dji.open.pilot.plugin.common.MainViewModelServerConnectionStateSource
import com.dji.open.pilot.plugin.common.ServerConnectionStateSource
import com.dji.open.pilot.plugin.main.MainViewModel
import dji.open.pilot.client.manager.ServerState
import dji.sdk.keyvalue.value.airlink.ChannelPriority
import dji.sdk.keyvalue.value.camera.CameraMode
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.camerastream.multicamera.MultiCameraStreamWidgetModel
import dji.v5.ux.media.camerastream.multicamera.model.CameraStreamCapability
import dji.v5.ux.media.camerastream.multicamera.model.CameraStreamEvent
import dji.v5.ux.media.camerastream.multicamera.model.CapabilityState

/**
 * 单个相机 cell 的状态与操作，对齐 sample 的 `CameraStreamDetailVM`。
 *
 * **每个 cell 持有独立的 [MultiCameraStreamWidgetModel]**（与 sample 一致）：
 * `init` 里 setup + 订阅事件，[onCleared] 里先把 activeCameraIndex 置 UNKNOWN 再精确解绑、cleanup。
 *
 * 相比 sample 多出的插件侧职责（跨进程必需，sample 单进程不需要）：
 * - 连接门禁：未连接时禁止所有操作
 * - 断连清理：Pilot 断连即 cleanup（释放监听与已绑定 Surface），重连只恢复能力探测，不自动重启保存任务
 * - 能力门禁：口径统一走 [CapabilityState.isUsable]（仅 UNSUPPORTED 拦截并提示本地化原因），
 *   CHECKING 放行，避免 YUV / 裸码流 / 码率三项在远程模式下永久点不动
 */
class CameraStreamCellViewModel internal constructor(
    private val model: MultiCameraStreamWidgetModel,
    private val serverStateSource: ServerConnectionStateSource
) : ViewModel() {

    val cameraName: LiveData<String> = model.cameraName

    val availableLensList: LiveData<List<CameraVideoStreamSourceType>> = model.availableLensList

    val currentLens: LiveData<CameraVideoStreamSourceType> = model.currentLens

    val isVisionAssistEnabled: LiveData<Boolean> = model.isVisionAssistEnabled

    val visionAssistViewDirection: LiveData<VisionAssistDirection> = model.visionAssistViewDirection

    val visionAssistViewDirectionRange: LiveData<List<VisionAssistDirection>> =
        model.visionAssistViewDirectionRange

    val cameraStreamEnableMap: LiveData<Map<ComponentIndexType, Boolean>> =
        model.cameraStreamEnableMap

    val capabilityStates: LiveData<Map<CameraStreamCapability, CapabilityState>> =
        model.capabilityStates

    private val _isOperationsEnabled = MutableLiveData(false)
    val isOperationsEnabled: LiveData<Boolean> = _isOperationsEnabled

    private val _messageEvent = MutableLiveData<Event<Int>>()
    val messageEvent: LiveData<Event<Int>> = _messageEvent

    /** model 当前是否处于已 setup 状态，避免首次连接时重复 setup、断连后漏 setup */
    private var isModelSetUp = false

    /** 记住 cell 绑定的相机：断连 cleanup 会把 model 的 activeCameraIndex 清成 UNKNOWN，重连后需还原 */
    private var cameraIndex = ComponentIndexType.UNKNOWN

    private val eventObserver = Observer<CameraStreamEvent> { handleEvent(it) }

    private val serverStateObserver = Observer<ServerState> { state ->
        onServerStateChanged(state == ServerState.CONNECTED)
    }

    init {
        model.setup()
        isModelSetUp = true
        model.events.observeForever(eventObserver)
        serverStateSource.serverState.observeForever(serverStateObserver)
    }

    override fun onCleared() {
        super.onCleared()
        serverStateSource.serverState.removeObserver(serverStateObserver)
        model.events.removeObserver(eventObserver)
        model.setActiveCameraIndex(ComponentIndexType.UNKNOWN)
        model.cleanup()
    }

    fun setCameraIndex(cameraIndex: ComponentIndexType) {
        this.cameraIndex = cameraIndex
        model.setActiveCameraIndex(cameraIndex)
    }

    fun capabilityOf(capability: CameraStreamCapability): CapabilityState =
        model.capabilityStates.value?.get(capability) ?: CapabilityState.CHECKING

    fun putCameraStreamSurface(
        surface: Surface,
        width: Int,
        height: Int,
        scaleType: ICameraStreamManager.ScaleType
    ) {
        model.putCameraStreamSurface(surface, width, height, scaleType)
    }

    fun removeCameraStreamSurface(surface: Surface) {
        model.removeCameraStreamSurface(surface)
    }

    fun changeLens(lensType: CameraVideoStreamSourceType) {
        if (!ensureAllowed(CameraStreamCapability.LENS)) {
            return
        }
        model.changeCameraLens(lensType)
    }

    fun enableVisionAssist(isEnabled: Boolean) {
        if (!ensureAllowed(CameraStreamCapability.VISION_ASSIST)) {
            return
        }
        model.enableVisionAssist(isEnabled)
    }

    fun setVisionAssistDirection(direction: VisionAssistDirection) {
        if (!ensureAllowed(CameraStreamCapability.VISION_ASSIST)) {
            return
        }
        model.setVisionAssistViewDirection(direction)
    }

    fun enableStream(isEnabled: Boolean) {
        if (!ensureAllowed(CameraStreamCapability.STREAM_ENABLE)) {
            return
        }
        model.enableStream(isEnabled)
    }

    fun setStreamPriority(priority: ChannelPriority) {
        if (!ensureAllowed(CameraStreamCapability.STREAM_PRIORITY)) {
            return
        }
        model.setStreamPriority(priority)
    }

    fun getStreamPriority(): ChannelPriority = model.getStreamPriority()

    fun captureYuv(format: ICameraStreamManager.FrameFormat, formatName: String) {
        if (!ensureAllowed(CameraStreamCapability.YUV)) {
            return
        }
        model.downloadYUVImageToLocal(format, formatName)
    }

    fun beginRawCapture() {
        if (!ensureAllowed(CameraStreamCapability.RAW)) {
            return
        }
        model.beginDownloadStreamToLocal()
    }

    fun stopRawCapture() {
        if (!ensureOperational()) {
            return
        }
        model.stopDownloadStreamToLocal()
    }

    fun setBitrate(bitrate: Int) {
        if (!ensureAllowed(CameraStreamCapability.BITRATE)) {
            return
        }
        model.setStreamEncoderBitrate(bitrate)
        val readBack = model.getStreamEncoderBitrate()
        postMessage(
            if (readBack == bitrate) {
                R.string.module_camera_stream_bitrate_success
            } else {
                R.string.module_camera_stream_bitrate_unconfirmed
            }
        )
    }

    fun getBitrate(): Int? {
        if (!ensureOperational()) {
            return null
        }
        return model.getStreamEncoderBitrate()
    }

    fun changeCameraMode(mode: CameraMode) {
        if (!ensureAllowed(CameraStreamCapability.CAMERA_MODE)) {
            return
        }
        model.changeCameraMode(mode)
    }

    internal fun onServerStateChanged(isConnectedNow: Boolean) {
        if (!isConnectedNow) {
            if (isModelSetUp) {
                // 断连：释放监听与已绑定 Surface，禁止后续操作
                model.cleanup()
                isModelSetUp = false
            }
        } else if (!isModelSetUp) {
            // 重连：恢复能力探测并还原 activeCameraIndex（cleanup 已把它清成 UNKNOWN），
            // 不自动重启保存任务；Surface 由宿主 Fragment 在操作恢复后重新 put
            model.setup()
            isModelSetUp = true
            if (cameraIndex != ComponentIndexType.UNKNOWN) {
                model.setActiveCameraIndex(cameraIndex)
            }
        }
        _isOperationsEnabled.postValue(isConnectedNow)
    }

    /**
     * 连接门禁 + 能力门禁。能力门禁只拦 [CapabilityState.UNSUPPORTED]
     * （口径见 [CapabilityState.isUsable]），CHECKING 放行以避免自锁。
     */
    private fun ensureAllowed(capability: CameraStreamCapability): Boolean {
        if (!ensureOperational()) {
            return false
        }
        val state = capabilityOf(capability)
        if (state is CapabilityState.UNSUPPORTED) {
            postMessage(state.reasonResId)
            return false
        }
        return true
    }

    private fun ensureOperational(): Boolean = _isOperationsEnabled.value == true

    private fun handleEvent(event: CameraStreamEvent) {
        when (event) {
            is CameraStreamEvent.CaptureStarted ->
                postMessage(R.string.module_camera_stream_capture_started, event.filePath)
            is CameraStreamEvent.CaptureStopped ->
                postMessage(R.string.module_camera_stream_capture_stopped, event.filePath)
            CameraStreamEvent.CaptureAlreadyRunning ->
                postMessage(R.string.module_camera_stream_capture_already_running)
            CameraStreamEvent.CaptureNotRunning ->
                postMessage(R.string.module_camera_stream_capture_not_running)
            is CameraStreamEvent.FrameSaved ->
                postMessage(R.string.module_camera_stream_frame_saved, event.filePath)
            is CameraStreamEvent.SaveFailed -> postMessage(R.string.module_camera_stream_save_failed)
            is CameraStreamEvent.VisionAssistResult ->
                if (event.isSuccess) {
                    postMessage(R.string.module_camera_stream_vision_assist_success)
                } else {
                    postMessage(R.string.module_camera_stream_vision_assist_failed)
                }
            is CameraStreamEvent.VisionAssistDirectionResult ->
                if (event.isSuccess) {
                    postMessage(R.string.module_camera_stream_vision_direction_success)
                } else {
                    postMessage(R.string.module_camera_stream_vision_direction_failed)
                }
        }
    }

    private fun postMessage(@StringRes messageRes: Int, vararg formatArgs: String) {
        _messageEvent.postValue(Event(messageRes, formatArgs.toList()))
    }

    companion object {
        fun factory(mainViewModel: MainViewModel): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    CameraStreamCellViewModel(
                        MultiCameraStreamWidgetModel(),
                        MainViewModelServerConnectionStateSource(mainViewModel)
                    ) as T
            }
    }
}
