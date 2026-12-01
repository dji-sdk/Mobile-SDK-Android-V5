package com.dji.open.pilot.plugin.sampleitem.livestream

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
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.lib.codec.model.FrameInfo
import dji.v5.manager.datacenter.livestream.LiveStreamStatus
import dji.v5.manager.datacenter.livestream.LiveVideoBitrateMode
import dji.v5.manager.datacenter.livestream.StreamQuality
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.livestream.LiveStreamWidgetModel
import dji.v5.ux.media.livestream.config.LiveStreamConfigStore
import dji.v5.ux.media.livestream.config.LiveStreamRuntimeConfig
import dji.v5.ux.media.livestream.config.PersistedLiveStreamConfig
import dji.v5.ux.media.livestream.model.LiveStreamError
import dji.v5.ux.media.livestream.model.LiveStreamState

/**
 * 直播演示页状态与操作。
 *
 * 持有 UXSDK [LiveStreamWidgetModel]：onStart 注册监听，onStop/onDestroy 精确释放。
 * Pilot 断连时停止直播、移除已绑定 Surface 并禁用操作；重连只恢复监听，不自动开始直播。
 * 密码 / token 只出现在运行期配置弹窗与 [LiveStreamRuntimeConfig] 内存对象中，不落盘、不打印。
 */
class LiveStreamDemoViewModel internal constructor(
    private val model: LiveStreamWidgetModel,
    private val serverStateSource: ServerConnectionStateSource,
    private val configStore: LiveStreamConfigStore
) : ViewModel() {

    val state: LiveData<LiveStreamState> = model.state

    val status: LiveData<LiveStreamStatus?> = model.status

    val error: LiveData<LiveStreamError?> = model.error

    val availableCameras: LiveData<List<ComponentIndexType>> = model.availableCameras

    private val _isConnected = MutableLiveData(false)
    val isConnected: LiveData<Boolean> = _isConnected

    private val _isOperationsEnabled = MutableLiveData(false)
    val isOperationsEnabled: LiveData<Boolean> = _isOperationsEnabled

    private val _messageEvent = MutableLiveData<Event<Int>>()
    val messageEvent: LiveData<Event<Int>> = _messageEvent

    private var started = false
    private var connected = false
    private var observersRegistered = false

    private val serverStateObserver = Observer<ServerState> { state ->
        onServerStateChanged(state == ServerState.CONNECTED)
    }

    init {
        registerObservers()
    }

    fun onStart() {
        registerObservers()
        if (started) {
            return
        }
        started = true
        model.setup()
        refreshOperationsEnabled()
    }

    fun onStop() {
        if (!started) {
            return
        }
        started = false
        model.cleanup()
        refreshOperationsEnabled()
    }

    fun onDestroy() {
        started = false
        model.cleanup()
    }

    override fun onCleared() {
        super.onCleared()
        model.cleanup()
        releaseObservers()
    }

    fun startStream(config: LiveStreamRuntimeConfig) {
        if (!ensureOperational()) {
            return
        }
        model.applyRuntimeConfig(config)
        model.startStream(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                postMessage(R.string.module_livestream_start_success)
            }

            override fun onFailure(error: IDJIError) {
                postMessage(R.string.module_livestream_start_failed)
            }
        })
    }

    fun stopStream() {
        if (!ensureOperational()) {
            return
        }
        model.stopStream(null)
    }

    fun setCameraIndex(cameraIndex: ComponentIndexType) {
        if (!ensureOperational()) {
            return
        }
        model.setCameraIndex(cameraIndex)
    }

    fun setQuality(quality: StreamQuality) {
        if (!ensureOperational()) {
            return
        }
        model.setQuality(quality)
    }

    fun setCameraStreamScaleType(scaleType: ICameraStreamManager.ScaleType) {
        if (!ensureOperational()) {
            return
        }
        model.setCameraStreamScaleType(scaleType)
    }

    fun setLiveStreamScaleType(scaleType: ICameraStreamManager.ScaleType) {
        if (!ensureOperational()) {
            return
        }
        model.setLiveStreamScaleType(scaleType)
    }

    fun setBitrateMode(mode: LiveVideoBitrateMode) {
        if (!ensureOperational()) {
            return
        }
        model.setBitrateMode(mode)
    }

    fun setBitrate(bitrate: Int) {
        if (!ensureOperational()) {
            return
        }
        model.setBitrate(bitrate)
    }

    fun putCameraStreamSurface(surface: Surface, width: Int, height: Int) {
        if (!ensureOperational()) {
            return
        }
        model.putCameraStreamSurface(surface, width, height)
    }

    fun removeCameraStreamSurface(surface: Surface) {
        model.removeCameraStreamSurface(surface)
    }

    fun getAircraftStreamFrameInfo(cameraIndex: ComponentIndexType): FrameInfo? =
        model.getAircraftStreamFrameInfo(cameraIndex)

    fun isStreaming(): Boolean = model.isStreaming()

    fun loadPersistedConfig(): PersistedLiveStreamConfig = configStore.load()

    fun persistConfig(config: PersistedLiveStreamConfig) {
        configStore.save(config)
    }

    fun onServerStateChanged(isConnected: Boolean) {
        val wasConnected = connected
        connected = isConnected
        _isConnected.postValue(isConnected)
        if (!isConnected) {
            if (wasConnected) {
                // 断连：停止直播并移除 Surface，禁用后续操作
                model.cleanup()
            }
        } else if (!wasConnected && started) {
            // 重连：仅恢复监听，不自动开始直播
            model.setup()
        }
        refreshOperationsEnabled()
    }

    private fun ensureOperational(): Boolean = _isOperationsEnabled.value == true

    private fun refreshOperationsEnabled() {
        _isOperationsEnabled.postValue(started && connected)
    }

    private fun registerObservers() {
        if (observersRegistered) {
            return
        }
        observersRegistered = true
        serverStateSource.serverState.observeForever(serverStateObserver)
    }

    private fun releaseObservers() {
        if (!observersRegistered) {
            return
        }
        observersRegistered = false
        serverStateSource.serverState.removeObserver(serverStateObserver)
    }

    private fun postMessage(@StringRes messageRes: Int) {
        _messageEvent.postValue(Event(messageRes))
    }

    companion object {
        fun factory(
            mainViewModel: MainViewModel,
            configStore: LiveStreamConfigStore
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                LiveStreamDemoViewModel(
                    LiveStreamWidgetModel(),
                    MainViewModelServerConnectionStateSource(mainViewModel),
                    configStore
                ) as T
        }
    }
}
