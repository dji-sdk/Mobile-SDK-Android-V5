package dji.v5.ux.media.camerastream.multicamera

import android.view.Surface
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import dji.sdk.keyvalue.value.airlink.ChannelPriority
import dji.sdk.keyvalue.value.camera.CameraMode
import dji.sdk.keyvalue.value.camera.CameraType
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.datacenter.camera.StreamInfo
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.R
import dji.v5.ux.media.camerastream.multicamera.internal.CameraStreamCaptureStore
import dji.v5.ux.media.camerastream.multicamera.internal.CameraStreamGateway
import dji.v5.ux.media.camerastream.multicamera.internal.DefaultCameraStreamGateway
import dji.v5.ux.media.camerastream.multicamera.model.CameraStreamCapability
import dji.v5.ux.media.camerastream.multicamera.model.CameraStreamEvent
import dji.v5.ux.media.camerastream.multicamera.model.CapabilityState
import dji.v5.utils.common.DateUtils
import dji.v5.utils.common.LogUtils
import dji.v5.utils.common.StringUtils
import java.util.Locale

open class MultiCameraStreamWidgetModel internal constructor(
    private val gateway: CameraStreamGateway,
    private val captureStore: CameraStreamCaptureStore
) {

    constructor() : this(DefaultCameraStreamGateway, CameraStreamCaptureStore())

    private val _availableCameras = MutableLiveData<List<ComponentIndexType>>(emptyList())
    open val availableCameras: LiveData<List<ComponentIndexType>> get() = _availableCameras

    private val _cameraStreamEnableMap = MutableLiveData<Map<ComponentIndexType, Boolean>>(emptyMap())
    open val cameraStreamEnableMap: LiveData<Map<ComponentIndexType, Boolean>> get() = _cameraStreamEnableMap

    private val _cameraName = MutableLiveData(DEFAULT_CAMERA_NAME)
    open val cameraName: LiveData<String> get() = _cameraName

    private val _availableLensList = MutableLiveData<List<CameraVideoStreamSourceType>>(emptyList())
    open val availableLensList: LiveData<List<CameraVideoStreamSourceType>> get() = _availableLensList

    private val _currentLens = MutableLiveData(CameraVideoStreamSourceType.DEFAULT_CAMERA)
    open val currentLens: LiveData<CameraVideoStreamSourceType> get() = _currentLens

    private val _isVisionAssistEnabled = MutableLiveData(false)
    open val isVisionAssistEnabled: LiveData<Boolean> get() = _isVisionAssistEnabled

    private val _visionAssistViewDirection = MutableLiveData(VisionAssistDirection.UNKNOWN)
    open val visionAssistViewDirection: LiveData<VisionAssistDirection> get() = _visionAssistViewDirection

    private val _visionAssistViewDirectionRange = MutableLiveData<List<VisionAssistDirection>>(emptyList())
    open val visionAssistViewDirectionRange: LiveData<List<VisionAssistDirection>> get() = _visionAssistViewDirectionRange

    private val _capabilityStates =
        MutableLiveData<Map<CameraStreamCapability, CapabilityState>>(emptyMap())
    open val capabilityStates: LiveData<Map<CameraStreamCapability, CapabilityState>> get() = _capabilityStates

    private val _events = MutableLiveData<CameraStreamEvent>()
    open val events: LiveData<CameraStreamEvent> get() = _events

    var scaleType: ICameraStreamManager.ScaleType = ICameraStreamManager.ScaleType.CENTER_INSIDE

    private val capabilityStateMap = LinkedHashMap<CameraStreamCapability, CapabilityState>()
    private val boundSurfaces = mutableSetOf<Surface>()

    private var activeCameraIndex = ComponentIndexType.UNKNOWN
    private var cameraTypeName: String = CameraType.NOT_SUPPORTED.name
    private var isMotorOn = false
    private var isSetup = false

    private var availableCameraListener: ICameraStreamManager.AvailableCameraUpdatedListener? = null
    private var visionAssistListener: ICameraStreamManager.VisionAssistStatusListener? = null
    private var yuvFrameListener: ICameraStreamManager.CameraFrameListener? = null
    private var streamReceiveListener: ICameraStreamManager.ReceiveStreamListener? = null

    open fun setup() {
        if (isSetup) {
            return
        }
        isSetup = true
        // ★1 诊断：插件进程看不到 delegate 注入结果，实现类名可反证远程/本地分流是否按预期发生
        LogUtils.i(
            TAG,
            "setup: isLocalLinkMode=${gateway.isLocalLinkMode}",
            "streamManager=${gateway.streamManagerImplName}"
        )
        initializeCapabilities()
        val availableListener = object : ICameraStreamManager.AvailableCameraUpdatedListener {
            override fun onAvailableCameraUpdated(availableCameraList: List<ComponentIndexType>) {
                // ★2 诊断：push 路径。注意首次注册必定立即回调一次，空列表是正常表现
                LogUtils.i(TAG, "availableCameras(push):", availableCameraList)
                onAvailableCamerasChanged(availableCameraList)
            }

            override fun onCameraStreamEnableUpdate(cameraStreamEnableMap: Map<ComponentIndexType, Boolean>) {
                _cameraStreamEnableMap.postValue(cameraStreamEnableMap)
            }
        }
        availableCameraListener = availableListener
        gateway.addAvailableCameraListener(availableListener)

        val visionListener = object : ICameraStreamManager.VisionAssistStatusListener {
            override fun onVisionAssistEnabled(isEnable: Boolean) {
                _isVisionAssistEnabled.postValue(isEnable)
                updateCapability(CameraStreamCapability.VISION_ASSIST, CapabilityState.SUPPORTED)
            }

            override fun onVisionAssistViewDirectionUpdated(mode: VisionAssistDirection) {
                _visionAssistViewDirection.postValue(mode)
            }

            override fun onVisionAssistViewDirectionRangeUpdated(modes: List<VisionAssistDirection>) {
                _visionAssistViewDirectionRange.postValue(modes)
                updateCapability(CameraStreamCapability.VISION_ASSIST, CapabilityState.SUPPORTED)
            }
        }
        visionAssistListener = visionListener
        gateway.addVisionAssistListener(visionListener)
        _capabilityStates.postValue(LinkedHashMap(capabilityStateMap))
    }

    open fun cleanup() {
        availableCameraListener?.let { gateway.removeAvailableCameraListener(it) }
        availableCameraListener = null
        visionAssistListener?.let { gateway.removeVisionAssistListener(it) }
        visionAssistListener = null
        releaseActiveCameraListeners()
        yuvFrameListener?.let { gateway.removeFrameListener(it) }
        yuvFrameListener = null
        streamReceiveListener?.let { gateway.removeReceiveStreamListener(it) }
        streamReceiveListener = null
        captureStore.close()
        boundSurfaces.forEach { gateway.removeCameraStreamSurface(it) }
        boundSurfaces.clear()
        activeCameraIndex = ComponentIndexType.UNKNOWN
        isSetup = false
    }

    open fun setActiveCameraIndex(cameraIndex: ComponentIndexType) {
        if (activeCameraIndex == cameraIndex && cameraIndex != ComponentIndexType.UNKNOWN) {
            return
        }
        releaseActiveCameraListeners()
        activeCameraIndex = cameraIndex
        if (cameraIndex == ComponentIndexType.UNKNOWN) {
            return
        }
        listenCameraName()
        listenLens()
        listenCurrentLens()
        listenCameraMode()
    }

    open fun changeCameraLens(lensType: CameraVideoStreamSourceType) {
        gateway.setCameraLens(activeCameraIndex, lensType)
    }

    open fun putCameraStreamSurface(
        surface: Surface,
        width: Int,
        height: Int,
        scaleType: ICameraStreamManager.ScaleType
    ) {
        this.scaleType = scaleType
        if (activeCameraIndex == ComponentIndexType.UNKNOWN) {
            LogUtils.w(TAG, "putCameraStreamSurface skipped: activeCameraIndex is UNKNOWN")
            onSurfaceBindFailed()
            return
        }
        // ★3/★4 诊断：本调用会触发 updateAllCameraStream 与远程码流监听注册，
        // 有本行而画面仍黑屏，说明断点在 liveSource（★3）或码流监听注册（★4）
        LogUtils.i(
            TAG,
            "putCameraStreamSurface:",
            activeCameraIndex,
            "size=${width}x$height",
            scaleType
        )
        try {
            gateway.putCameraStreamSurface(activeCameraIndex, surface, width, height, scaleType)
            boundSurfaces.add(surface)
            onSurfaceBound()
        } catch (e: Exception) {
            LogUtils.e(TAG, "putCameraStreamSurface failed", e)
            onSurfaceBindFailed()
        }
    }

    internal fun onSurfaceBound() {
        updateCapability(CameraStreamCapability.SURFACE, CapabilityState.SUPPORTED)
    }

    internal fun onSurfaceBindFailed() {
        LogUtils.w(TAG, "surface bind failed, cameraIndex:", activeCameraIndex)
        updateCapability(
            CameraStreamCapability.SURFACE,
            CapabilityState.UNSUPPORTED(R.string.uxsdk_camera_stream_surface_failed)
        )
    }

    open fun removeCameraStreamSurface(surface: Surface) {
        LogUtils.i(TAG, "removeCameraStreamSurface, cameraIndex:", activeCameraIndex)
        boundSurfaces.remove(surface)
        gateway.removeCameraStreamSurface(surface)
    }

    open fun downloadYUVImageToLocal(format: ICameraStreamManager.FrameFormat, formatName: String) {
        yuvFrameListener?.let { gateway.removeFrameListener(it) }
        yuvFrameListener = null
        val listener = object : ICameraStreamManager.CameraFrameListener {
            override fun onFrame(
                frameData: ByteArray,
                offset: Int,
                length: Int,
                width: Int,
                height: Int,
                format: ICameraStreamManager.FrameFormat
            ) {
                val fileName =
                    "[${activeCameraIndex.name}][$width x $height]${DateUtils.getSystemTime()}.$formatName"
                captureStore.saveYuvFrameAsync(frameData, offset, length, fileName) { result ->
                    val error = result.error
                    if (error == null) {
                        _events.postValue(CameraStreamEvent.FrameSaved(result.file?.path.orEmpty()))
                    } else {
                        _events.postValue(CameraStreamEvent.SaveFailed(error.toString()))
                    }
                }
                updateCapability(CameraStreamCapability.YUV, CapabilityState.SUPPORTED)
                gateway.removeFrameListener(this)
                if (yuvFrameListener === this) {
                    yuvFrameListener = null
                }
            }
        }
        yuvFrameListener = listener
        gateway.addFrameListener(activeCameraIndex, format, listener)
    }

    open fun enableVisionAssist(isEnabled: Boolean) {
        gateway.enableVisionAssist(
            isEnabled,
            object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    _events.postValue(CameraStreamEvent.VisionAssistResult(true, isEnabled, null))
                }

                override fun onFailure(error: IDJIError) {
                    _events.postValue(CameraStreamEvent.VisionAssistResult(false, isEnabled, error))
                }
            }
        )
    }

    open fun setVisionAssistViewDirection(direction: VisionAssistDirection) {
        gateway.setVisionAssistViewDirection(
            direction,
            object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    _events.postValue(
                        CameraStreamEvent.VisionAssistDirectionResult(true, direction, null)
                    )
                }

                override fun onFailure(error: IDJIError) {
                    _events.postValue(
                        CameraStreamEvent.VisionAssistDirectionResult(false, direction, error)
                    )
                }
            }
        )
    }

    open fun beginDownloadStreamToLocal() {
        if (captureStore.isStreamCaptureActive) {
            _events.postValue(CameraStreamEvent.CaptureAlreadyRunning)
            return
        }
        streamReceiveListener?.let { gateway.removeReceiveStreamListener(it) }
        streamReceiveListener = null
        val listener = object : ICameraStreamManager.ReceiveStreamListener {
            override fun onReceiveStream(data: ByteArray, offset: Int, length: Int, info: StreamInfo) {
                if (!captureStore.isStreamCaptureActive) {
                    val fileName =
                        "[${activeCameraIndex.name}]${DateUtils.getSystemTime()}." +
                            info.mimeType.name.lowercase(Locale.ROOT)
                    val file = captureStore.startStreamCapture(fileName)
                    _events.postValue(CameraStreamEvent.CaptureStarted(file.absolutePath))
                    return
                }
                captureStore.writeStreamFrame(data, offset, length)
                updateCapability(CameraStreamCapability.RAW, CapabilityState.SUPPORTED)
            }
        }
        streamReceiveListener = listener
        gateway.addReceiveStreamListener(activeCameraIndex, listener)
    }

    open fun stopDownloadStreamToLocal() {
        if (!captureStore.isStreamCaptureActive) {
            _events.postValue(CameraStreamEvent.CaptureNotRunning)
            return
        }
        val file = captureStore.stopStreamCapture()
        streamReceiveListener?.let { gateway.removeReceiveStreamListener(it) }
        streamReceiveListener = null
        _events.postValue(CameraStreamEvent.CaptureStopped(file?.absolutePath.orEmpty()))
    }

    open fun setStreamEncoderBitrate(bitrate: Int) {
        gateway.setStreamEncoderBitrate(activeCameraIndex, bitrate)
        val readBack = gateway.getStreamEncoderBitrate(activeCameraIndex)
        updateCapability(
            CameraStreamCapability.BITRATE,
            if (readBack == bitrate) {
                CapabilityState.SUPPORTED
            } else {
                CapabilityState.CHECKING
            }
        )
    }

    open fun getStreamEncoderBitrate(): Int = gateway.getStreamEncoderBitrate(activeCameraIndex)

    open fun changeCameraMode(mode: CameraMode) {
        gateway.setCameraMode(mode)
    }

    open fun setStreamPriority(priority: ChannelPriority) {
        if (!isCapabilityUsable(CameraStreamCapability.STREAM_PRIORITY)) {
            return
        }
        gateway.setStreamPriority(activeCameraIndex, priority)
    }

    open fun getStreamPriority(): ChannelPriority = gateway.getStreamPriority(activeCameraIndex)

    open fun enableStream(isEnabled: Boolean) {
        if (!isCapabilityUsable(CameraStreamCapability.STREAM_ENABLE)) {
            return
        }
        gateway.enableStream(activeCameraIndex, isEnabled)
    }

    fun capabilityOf(capability: CameraStreamCapability): CapabilityState {
        return capabilityStateMap[capability] ?: CapabilityState.CHECKING
    }

    private fun initializeCapabilities() {
        capabilityStateMap.clear()
        val unsupportedReasonResId = R.string.uxsdk_camera_stream_remote_unsupported
        CameraStreamCapability.values().forEach { capability ->
            capabilityStateMap[capability] = when {
                gateway.isLocalLinkMode -> CapabilityState.SUPPORTED
                capability == CameraStreamCapability.STREAM_ENABLE ||
                    capability == CameraStreamCapability.STREAM_PRIORITY ->
                    CapabilityState.UNSUPPORTED(unsupportedReasonResId)
                else -> CapabilityState.CHECKING
            }
        }
    }

    /**
     * 能力是否允许尝试下发，口径见 [CapabilityState.isUsable]（仅 UNSUPPORTED 拦截）。
     */
    private fun isCapabilityUsable(capability: CameraStreamCapability): Boolean {
        return capabilityOf(capability).isUsable
    }

    private fun updateCapability(capability: CameraStreamCapability, state: CapabilityState) {
        if (capabilityStateMap[capability] == state) {
            return
        }
        capabilityStateMap[capability] = state
        _capabilityStates.postValue(LinkedHashMap(capabilityStateMap))
    }

    private fun onAvailableCamerasChanged(cameras: List<ComponentIndexType>) {
        _availableCameras.postValue(cameras)
        if (cameras.isNotEmpty()) {
            updateCapability(CameraStreamCapability.CAMERA_LIST, CapabilityState.SUPPORTED)
        }
    }

    private fun releaseActiveCameraListeners() {
        val index = activeCameraIndex
        if (index == ComponentIndexType.UNKNOWN) {
            return
        }
        gateway.cancelCameraType(this, index)
        gateway.cancelMotorsOn(this)
        gateway.cancelLensList(this, index)
        gateway.cancelCurrentLens(this, index)
        gateway.cancelCameraMode(this)
    }

    private fun listenCameraName() {
        gateway.listenCameraType(this, activeCameraIndex) {
            cameraTypeName = it?.name ?: CameraType.NOT_SUPPORTED.name
            updateCameraName()
        }
        gateway.listenMotorsOn(this) {
            isMotorOn = it
            updateCameraName()
        }
    }

    private fun updateCameraName() {
        _cameraName.postValue("")
        when (activeCameraIndex) {
            ComponentIndexType.UNKNOWN -> return
            ComponentIndexType.FPV -> _cameraName.postValue(ComponentIndexType.FPV.name)
            ComponentIndexType.VISION_ASSIST -> {
                var message = ComponentIndexType.VISION_ASSIST.name
                if (!isMotorOn) {
                    message = "$message(${StringUtils.getResStr(R.string.uxsdk_assistant_video_empty_text)})"
                }
                _cameraName.postValue(message)
            }
            else -> _cameraName.postValue(cameraTypeName)
        }
    }

    private fun listenLens() {
        _availableLensList.postValue(emptyList())
        gateway.listenLensList(this, activeCameraIndex) {
            _availableLensList.postValue(it)
            updateCapability(CameraStreamCapability.LENS, CapabilityState.SUPPORTED)
        }
    }

    private fun listenCurrentLens() {
        _currentLens.postValue(CameraVideoStreamSourceType.DEFAULT_CAMERA)
        gateway.listenCurrentLens(this, activeCameraIndex) {
            _currentLens.postValue(it ?: CameraVideoStreamSourceType.DEFAULT_CAMERA)
        }
    }

    private fun listenCameraMode() {
        gateway.listenCameraMode(this) {
            updateCapability(CameraStreamCapability.CAMERA_MODE, CapabilityState.SUPPORTED)
        }
    }

    private companion object {
        private const val DEFAULT_CAMERA_NAME = "Unknown"
        private const val TAG = "MultiCameraStreamWidgetModel"
    }
}
