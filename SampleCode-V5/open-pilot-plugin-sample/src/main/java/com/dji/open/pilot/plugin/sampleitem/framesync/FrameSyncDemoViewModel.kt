package com.dji.open.pilot.plugin.sampleitem.framesync

import android.view.Surface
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
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.datacenter.MediaDataCenter
import dji.v5.manager.datacenter.camera.CameraRawFrameListener
import dji.v5.manager.datacenter.camera.FrameRawData
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.utils.common.LogUtils
import java.io.File

data class FrameSyncUiState(
    val isConnected: Boolean = false,
    val isPageActive: Boolean = false,
    val availableCameras: List<ComponentIndexType> = emptyList(),
    val cameraIndex: ComponentIndexType = ComponentIndexType.UNKNOWN,
    val isListening: Boolean = false,
    val frameCount: Long = 0,
    val frameSize: Int = 0,
    val aircraftTimestamp: Long = -1,
    val recording: FrameSyncRecordingState = FrameSyncRecordingState()
) {
    val canOperate: Boolean
        get() = isConnected && isPageActive && cameraIndex != ComponentIndexType.UNKNOWN
}

/** 原始帧监听、保存及同帧 AI 对象冻结；每次监听独立会话，断连或离开页面立即失效。 */
class FrameSyncDemoViewModel internal constructor(
    private val streamManager: ICameraStreamManager,
    private val serverStateSource: ServerConnectionStateSource,
    private val saveDirectory: File
) : ViewModel() {
    private val lock = Any()
    private var currentState = FrameSyncUiState()
    private val mutableState = MutableLiveData(currentState)
    val state: LiveData<FrameSyncUiState> = mutableState

    private val mutableMessageEvent = MutableLiveData<Event<Int>>()
    val messageEvent: LiveData<Event<Int>> = mutableMessageEvent

    private var currentCaptureState = FrameCaptureState()
    private val mutableCaptureState = MutableLiveData(currentCaptureState)
    val captureState: LiveData<FrameCaptureState> = mutableCaptureState
    private val captureController = FrameCaptureController(::onCaptureStateChanged, saveDirectory)

    private val recorder = FrameSyncRecorder(::onRecordingStateChanged)
    private var rawFrameListener: CameraRawFrameListener? = null
    private var availableCameraListener: ICameraStreamManager.AvailableCameraUpdatedListener? = null
    private var connectionGeneration = 0L
    private var streamSessionId = 0L
    private var isReleased = false
    private var previewSurface: Surface? = null
    private var previewWidth = 0
    private var previewHeight = 0
    private var boundSurface: Surface? = null
    private var boundCamera = ComponentIndexType.UNKNOWN
    private var boundWidth = 0
    private var boundHeight = 0

    private val serverStateObserver = Observer<ServerState> {
        onServerStateChanged(it == ServerState.CONNECTED)
    }

    init {
        serverStateSource.serverState.observeForever(serverStateObserver)
    }

    fun onStart() = synchronized(lock) {
        if (isReleased) return@synchronized
        currentState = currentState.copy(isPageActive = true)
        attachAvailableCamerasLocked()
        bindPreviewLocked()
        publishLocked()
    }

    fun onStop() = synchronized(lock) {
        currentState = currentState.copy(isPageActive = false)
        detachLocked()
        publishLocked()
    }

    fun selectCamera(cameraIndex: ComponentIndexType) = synchronized(lock) {
        if (isReleased || !currentState.availableCameras.contains(cameraIndex)
            || currentState.cameraIndex == cameraIndex) return@synchronized
        stopListeningLocked()
        removeBoundSurfaceLocked()
        currentState = currentState.copy(
            cameraIndex = cameraIndex, frameCount = 0, frameSize = 0, aircraftTimestamp = -1
        )
        bindPreviewLocked()
        publishLocked()
    }

    fun updatePreviewSurface(surface: Surface, width: Int, height: Int) = synchronized(lock) {
        if (isReleased) return@synchronized
        previewSurface = surface
        previewWidth = width
        previewHeight = height
        bindPreviewLocked()
    }

    fun clearPreviewSurface(surface: Surface) = synchronized(lock) {
        if (boundSurface === surface) removeBoundSurfaceLocked()
        if (previewSurface === surface) {
            previewSurface = null
            previewWidth = 0
            previewHeight = 0
        }
    }

    fun startListening() = synchronized(lock) {
        if (!ensureOperationalLocked() || currentState.isListening) return@synchronized
        val sessionId = ++streamSessionId
        val listener = CameraRawFrameListener { onRawFrame(sessionId, it) }
        rawFrameListener = listener
        currentState = currentState.copy(isListening = true, frameCount = 0, frameSize = 0, aircraftTimestamp = -1)
        streamManager.addCameraRawFrameListener(currentState.cameraIndex, listener)
        requestKeyFrameLocked()
        publishLocked()
    }

    fun stopListening() = synchronized(lock) {
        stopListeningLocked()
        publishLocked()
    }

    fun requestKeyFrame() = synchronized(lock) {
        if (ensureOperationalLocked()) requestKeyFrameLocked()
    }

    fun startSaving() = synchronized(lock) {
        if (!ensureOperationalLocked()) return@synchronized
        if (!currentState.isListening) {
            postMessage(R.string.frame_sync_start_first)
            return@synchronized
        }
        val file = File(saveDirectory, "${currentState.cameraIndex.name}_${System.currentTimeMillis()}_${System.nanoTime()}.raw")
        if (recorder.start(file)) requestKeyFrameLocked()
    }

    fun stopSaving() {
        recorder.stop()
    }

    fun captureNextFrame() = synchronized(lock) {
        if (!ensureOperationalLocked()) return@synchronized
        if (!currentState.isListening) {
            postMessage(R.string.frame_sync_start_first)
            return@synchronized
        }
        if (!captureController.arm(FrameCaptureRequest(currentState.cameraIndex.name, streamSessionId))) {
            postMessage(R.string.frame_capture_busy)
        }
    }

    fun exportCapturedFrame() = synchronized(lock) {
        if (isReleased || !currentState.isPageActive) return@synchronized
        if (!captureController.export()) postMessage(R.string.frame_capture_export_unavailable)
    }

    fun setVisionAssistDirection(direction: VisionAssistDirection) = synchronized(lock) {
        if (!ensureOperationalLocked() || currentState.cameraIndex != ComponentIndexType.VISION_ASSIST) {
            return@synchronized
        }
        val generation = connectionGeneration
        streamManager.setVisionAssistViewDirection(direction, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() = completeVisionDirection(generation, null)
            override fun onFailure(error: IDJIError) = completeVisionDirection(generation, error)
        })
    }

    private fun completeVisionDirection(generation: Long, error: IDJIError?) = synchronized(lock) {
        if (generation != connectionGeneration || !currentState.canOperate
            || currentState.cameraIndex != ComponentIndexType.VISION_ASSIST) return@synchronized
        if (error == null) postMessage(R.string.frame_sync_direction_success)
        else postMessage(R.string.frame_sync_direction_failed, error.toString())
    }

    private fun onServerStateChanged(isConnected: Boolean) = synchronized(lock) {
        if (isReleased || currentState.isConnected == isConnected) return@synchronized
        currentState = currentState.copy(isConnected = isConnected)
        if (!isConnected) {
            detachLocked()
            currentState = currentState.copy(
                availableCameras = emptyList(), cameraIndex = ComponentIndexType.UNKNOWN,
                frameCount = 0, frameSize = 0, aircraftTimestamp = -1
            )
        } else {
            attachAvailableCamerasLocked()
            bindPreviewLocked()
        }
        publishLocked()
    }

    private fun attachAvailableCamerasLocked() {
        if (!currentState.isConnected || !currentState.isPageActive || availableCameraListener != null) return
        val generation = connectionGeneration
        val listener = ICameraStreamManager.AvailableCameraUpdatedListener { cameras ->
            onAvailableCameras(generation, cameras)
        }
        availableCameraListener = listener
        streamManager.addAvailableCameraUpdatedListener(listener)
    }

    private fun onAvailableCameras(generation: Long, cameras: List<ComponentIndexType>) = synchronized(lock) {
        if (isReleased || generation != connectionGeneration || !currentState.isConnected
            || !currentState.isPageActive) return@synchronized
        val available = cameras.filter { it != ComponentIndexType.UNKNOWN }.distinct()
        var selected = currentState.cameraIndex
        if (!available.contains(selected)) {
            stopListeningLocked()
            removeBoundSurfaceLocked()
            selected = available.firstOrNull() ?: ComponentIndexType.UNKNOWN
            currentState = currentState.copy(frameCount = 0, frameSize = 0, aircraftTimestamp = -1)
        }
        currentState = currentState.copy(availableCameras = available, cameraIndex = selected)
        bindPreviewLocked()
        publishLocked()
    }

    private fun onRawFrame(sessionId: Long, frameData: FrameRawData) = synchronized(lock) {
        if (isReleased || sessionId != streamSessionId || !currentState.isListening
            || !currentState.canOperate) return@synchronized
        recorder.append(frameData.frame)
        captureController.offer(sessionId, currentState.frameCount + 1, frameData)
        currentState = currentState.copy(
            frameCount = currentState.frameCount + 1,
            frameSize = frameData.frame.size,
            aircraftTimestamp = frameData.aircraftTimestamp
        )
        publishLocked()
    }

    private fun stopListeningLocked() {
        streamSessionId++
        captureController.cancelPending()
        rawFrameListener?.let { streamManager.removeCameraRawFrameListener(it) }
        rawFrameListener = null
        currentState = currentState.copy(isListening = false)
        recorder.stop()
    }

    private fun detachLocked() {
        connectionGeneration++
        val listener = availableCameraListener
        availableCameraListener = null
        listener?.let { streamManager.removeAvailableCameraUpdatedListener(it) }
        stopListeningLocked()
        removeBoundSurfaceLocked()
    }

    private fun bindPreviewLocked() {
        val surface = previewSurface ?: return
        if (!currentState.canOperate || previewWidth <= 0 || previewHeight <= 0 || !surface.isValid) return
        if (boundSurface === surface && boundCamera == currentState.cameraIndex
            && boundWidth == previewWidth && boundHeight == previewHeight) return
        removeBoundSurfaceLocked()
        streamManager.putCameraStreamSurface(
            currentState.cameraIndex, surface, previewWidth, previewHeight,
            ICameraStreamManager.ScaleType.CENTER_INSIDE
        )
        boundSurface = surface
        boundCamera = currentState.cameraIndex
        boundWidth = previewWidth
        boundHeight = previewHeight
    }

    private fun removeBoundSurfaceLocked() {
        boundSurface?.let { streamManager.removeCameraStreamSurface(it) }
        boundSurface = null
        boundCamera = ComponentIndexType.UNKNOWN
    }

    private fun onRecordingStateChanged(recording: FrameSyncRecordingState) = synchronized(lock) {
        if (isReleased || recording.revision <= currentState.recording.revision) return@synchronized
        if (recording.error != null && recording.error != currentState.recording.error) {
            LogUtils.e(TAG, "原始码流保存失败：${recording.error} ${recording.errorDetail.orEmpty()}")
        }
        currentState = currentState.copy(recording = recording)
        publishLocked()
    }

    private fun onCaptureStateChanged(capture: FrameCaptureState) = synchronized(lock) {
        if (isReleased || capture.revision <= currentCaptureState.revision) return@synchronized
        currentCaptureState = capture
        mutableCaptureState.postValue(capture)
    }

    private fun ensureOperationalLocked(): Boolean {
        if (!isReleased && currentState.canOperate) return true
        postMessage(R.string.frame_sync_unavailable)
        return false
    }

    private fun requestKeyFrameLocked() {
        postMessage(
            if (streamManager.requestKeyFrame(currentState.cameraIndex)) R.string.frame_sync_key_frame_requested
            else R.string.frame_sync_key_frame_throttled
        )
    }

    private fun postMessage(messageResId: Int, vararg arguments: String) {
        mutableMessageEvent.postValue(Event(messageResId, arguments.toList()))
    }

    private fun publishLocked() {
        mutableState.postValue(currentState)
    }

    override fun onCleared() {
        synchronized(lock) {
            isReleased = true
            detachLocked()
            previewSurface = null
        }
        serverStateSource.serverState.removeObserver(serverStateObserver)
        recorder.close()
        captureController.close()
        super.onCleared()
    }

    companion object {
        private const val TAG = "FrameSyncDemo"

        fun factory(mainViewModel: MainViewModel, saveDirectory: File): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = FrameSyncDemoViewModel(
                    MediaDataCenter.getInstance().cameraStreamManager,
                    MainViewModelServerConnectionStateSource(mainViewModel), saveDirectory
                ) as T
            }
    }
}
