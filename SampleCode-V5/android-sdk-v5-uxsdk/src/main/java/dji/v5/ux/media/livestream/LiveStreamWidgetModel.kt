package dji.v5.ux.media.livestream

import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.DJILiveStreamError
import dji.v5.common.error.IDJIError
import dji.v5.common.utils.CallbackUtils
import dji.v5.lib.codec.model.FrameInfo
import dji.v5.manager.datacenter.livestream.LiveStreamSettings
import dji.v5.manager.datacenter.livestream.LiveStreamStatus
import dji.v5.manager.datacenter.livestream.LiveStreamStatusListener
import dji.v5.manager.datacenter.livestream.LiveVideoBitrateMode
import dji.v5.manager.datacenter.livestream.StreamQuality
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.livestream.config.LiveStreamRuntimeConfig
import dji.v5.ux.media.livestream.internal.DefaultLiveStreamGateway
import dji.v5.ux.media.livestream.internal.LiveStreamGateway
import dji.v5.ux.media.livestream.model.LiveStreamError
import dji.v5.ux.media.livestream.model.LiveStreamState
import dji.v5.utils.common.LogUtils

/**
 * 直播只读状态与操作的 WidgetModel。
 *
 * 生命周期：`setup()` / `cleanup()` 幂等，`cleanup()` 会停止直播并按原 Sample 的
 * onDestroyView 语义移除已绑定的 Surface。start/stop 使用 operation generation 防止过期
 * 回调覆盖新状态。当前相机失效时回退到首个可用相机，无可用相机时停止直播。
 *
 * 新增：所有 state/status/error 变更统一调度到串行执行上下文（生产为主线程 Handler，
 * 测试可注入调度器）；事件在执行时校验 setup 状态、监听器身份与 operation generation，
 * 迟到回调不会污染新会话。运行期中断（网络不可用/连接丢失）在保留会话的前提下进入
 * ERROR，可随后续有效统计恢复。
 */
open class LiveStreamWidgetModel internal constructor(
    private val gateway: LiveStreamGateway,
    private val dispatcher: Dispatcher = MainThreadDispatcher
) {

    constructor() : this(DefaultLiveStreamGateway)

    private val _state = MutableLiveData(LiveStreamState.IDLE)
    open val state: LiveData<LiveStreamState> get() = _state

    private val _status = MutableLiveData<LiveStreamStatus?>()
    open val status: LiveData<LiveStreamStatus?> get() = _status

    private val _error = MutableLiveData<LiveStreamError?>()
    open val error: LiveData<LiveStreamError?> get() = _error

    private val _availableCameras = MutableLiveData<List<ComponentIndexType>>()
    open val availableCameras: LiveData<List<ComponentIndexType>> get() = _availableCameras

    var currentCameraIndex: ComponentIndexType = ComponentIndexType.LEFT_OR_MAIN
        private set

    var quality: StreamQuality = StreamQuality.HD
        private set

    var bitrateMode: LiveVideoBitrateMode = LiveVideoBitrateMode.AUTO
        private set

    var cameraStreamScaleType: ICameraStreamManager.ScaleType =
        ICameraStreamManager.ScaleType.CENTER_INSIDE
        private set

    var liveStreamScaleType: ICameraStreamManager.ScaleType =
        ICameraStreamManager.ScaleType.CENTER_CROP
        private set

    private val boundSurfaces = mutableSetOf<Surface>()
    private var statusListener: LiveStreamStatusListener? = null
    private var cameraListener: ICameraStreamManager.AvailableCameraUpdatedListener? = null
    private var isSetup = false
    private var generation = 0
    private var currentState = LiveStreamState.IDLE
    private var recoverableInterruption = false

    open fun setup() {
        if (isSetup) {
            return
        }
        isSetup = true
        gateway.setCameraIndex(currentCameraIndex)

        val listener = object : LiveStreamStatusListener {
            override fun onLiveStreamStatusUpdate(status: LiveStreamStatus?) {
                dispatcher.dispatch {
                    if (!isSetup || this !== statusListener) {
                        return@dispatch
                    }
                    onStatusUpdate(status)
                }
            }

            override fun onError(error: IDJIError?) {
                dispatcher.dispatch {
                    if (!isSetup || this !== statusListener) {
                        return@dispatch
                    }
                    onRuntimeError(error)
                }
            }
        }
        statusListener = listener
        gateway.addStatusListener(listener)

        val cameras = object : ICameraStreamManager.AvailableCameraUpdatedListener {
            override fun onAvailableCameraUpdated(availableCameraList: List<ComponentIndexType>) {
                onAvailableCamerasChanged(availableCameraList)
            }

            override fun onCameraStreamEnableUpdate(
                cameraStreamEnableMap: Map<ComponentIndexType, Boolean>
            ) = Unit
        }
        cameraListener = cameras
        gateway.addAvailableCameraListener(cameras)
    }

    open fun cleanup() {
        if (!isSetup) {
            return
        }
        isSetup = false
        generation++

        statusListener?.let { gateway.removeStatusListener(it) }
        statusListener = null
        cameraListener?.let { gateway.removeAvailableCameraListener(it) }
        cameraListener = null

        if (gateway.isStreaming()) {
            gateway.stopStream(null)
        }
        boundSurfaces.toList().forEach { gateway.removeCameraStreamSurface(it) }
        boundSurfaces.clear()
        dispatcher.dispatch {
            resetErrorAndStatus()
            recoverableInterruption = false
            updateState(LiveStreamState.IDLE)
        }
    }

    open fun startStream(callback: CommonCallbacks.CompletionCallback?) {
        val operation = ++generation
        dispatcher.dispatch {
            resetErrorAndStatus()
            recoverableInterruption = false
            updateState(LiveStreamState.STARTING)
        }
        gateway.startStream(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                dispatcher.dispatch {
                    if (operation != generation) {
                        CallbackUtils.onSuccess(callback)
                        return@dispatch
                    }
                    // 启动成功只表示启动条件通过，不抹掉已到达的真实错误或有效统计。
                    if (currentState != LiveStreamState.ERROR) {
                        updateState(LiveStreamState.STREAMING)
                    }
                    CallbackUtils.onSuccess(callback)
                }
            }

            override fun onFailure(error: IDJIError) {
                dispatcher.dispatch {
                    if (operation != generation) {
                        CallbackUtils.onFailure(callback, error)
                        return@dispatch
                    }
                    applyOperationFailure(error)
                    CallbackUtils.onFailure(callback, error)
                }
            }
        })
    }

    open fun stopStream(callback: CommonCallbacks.CompletionCallback?) {
        val operation = ++generation
        dispatcher.dispatch {
            updateState(LiveStreamState.STOPPING)
        }
        gateway.stopStream(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                dispatcher.dispatch {
                    if (operation != generation) {
                        CallbackUtils.onSuccess(callback)
                        return@dispatch
                    }
                    resetErrorAndStatus()
                    recoverableInterruption = false
                    updateState(LiveStreamState.IDLE)
                    CallbackUtils.onSuccess(callback)
                }
            }

            override fun onFailure(error: IDJIError) {
                dispatcher.dispatch {
                    if (operation != generation) {
                        CallbackUtils.onFailure(callback, error)
                        return@dispatch
                    }
                    applyOperationFailure(error)
                    CallbackUtils.onFailure(callback, error)
                }
            }
        })
    }

    open fun isStreaming(): Boolean = gateway.isStreaming()

    open fun setCameraIndex(cameraIndex: ComponentIndexType) {
        currentCameraIndex = cameraIndex
        gateway.setCameraIndex(cameraIndex)
    }

    open fun setQuality(quality: StreamQuality) {
        this.quality = quality
        gateway.setQuality(quality)
    }

    open fun setLiveStreamScaleType(scaleType: ICameraStreamManager.ScaleType) {
        liveStreamScaleType = scaleType
        gateway.setLiveStreamScaleType(scaleType)
    }

    open fun setCameraStreamScaleType(scaleType: ICameraStreamManager.ScaleType) {
        cameraStreamScaleType = scaleType
    }

    open fun setBitrateMode(mode: LiveVideoBitrateMode) {
        bitrateMode = mode
        gateway.setBitrateMode(mode)
    }

    open fun setBitrate(bitrate: Int) {
        gateway.setBitrate(bitrate)
    }

    open fun applyRuntimeConfig(config: LiveStreamRuntimeConfig) {
        gateway.applySettings(gateway.buildSettings(config))
    }

    open fun applySettings(settings: LiveStreamSettings) {
        gateway.applySettings(settings)
    }

    open fun putCameraStreamSurface(surface: Surface, width: Int, height: Int) {
        if (currentCameraIndex == ComponentIndexType.UNKNOWN) {
            return
        }
        try {
            gateway.putCameraStreamSurface(
                currentCameraIndex,
                surface,
                width,
                height,
                cameraStreamScaleType
            )
            boundSurfaces.add(surface)
        } catch (e: Exception) {
            LogUtils.e(TAG, "putCameraStreamSurface failed", e)
        }
    }

    open fun removeCameraStreamSurface(surface: Surface) {
        boundSurfaces.remove(surface)
        gateway.removeCameraStreamSurface(surface)
    }

    open fun getAircraftStreamFrameInfo(cameraIndex: ComponentIndexType): FrameInfo? =
        gateway.getAircraftStreamFrameInfo(cameraIndex)

    private fun onStatusUpdate(status: LiveStreamStatus?) {
        if (status == null) {
            _status.postValue(null)
            return
        }
        if (!status.isStreaming) {
            // 无效快照：活动会话中断。清除可显示统计并进入 ERROR（不是完全停止的 IDLE），
            // 具体原因随后由 onError 替换；没有活动会话的无效快照不改状态。
            _status.postValue(null)
            if (currentState == LiveStreamState.STREAMING || currentState == LiveStreamState.STARTING) {
                _error.postValue(LiveStreamError(detail = UNKNOWN_INTERRUPTION_DETAIL))
                recoverableInterruption = true
                updateState(LiveStreamState.ERROR)
            }
            return
        }
        if (currentState == LiveStreamState.IDLE || currentState == LiveStreamState.STOPPING) {
            return
        }
        if (currentState == LiveStreamState.ERROR && !recoverableInterruption) {
            // 普通启动/停止操作错误不被任意有效统计清除。
            return
        }
        if (recoverableInterruption) {
            _error.postValue(null)
            recoverableInterruption = false
        }
        _status.postValue(status)
        updateState(LiveStreamState.STREAMING)
    }

    private fun onRuntimeError(error: IDJIError?) {
        if (currentState == LiveStreamState.IDLE || currentState == LiveStreamState.STOPPING) {
            return
        }
        _status.postValue(null)
        _error.postValue(LiveStreamError(error))
        recoverableInterruption = isRecoverableInterruption(error)
        updateState(LiveStreamState.ERROR)
    }

    private fun applyOperationFailure(error: IDJIError) {
        _status.postValue(null)
        _error.postValue(LiveStreamError(error))
        recoverableInterruption = false
        updateState(LiveStreamState.ERROR)
    }

    private fun isRecoverableInterruption(error: IDJIError?): Boolean {
        val code = error?.errorCode() ?: return false
        return code == DJILiveStreamError.LIVE_STREAM_NETWORK_UNAVAILABLE ||
            code == DJILiveStreamError.LIVE_STREAM_CONNECTION_LOST
    }

    private fun onAvailableCamerasChanged(cameras: List<ComponentIndexType>) {
        _availableCameras.postValue(cameras)
        if (cameras.isEmpty()) {
            stopLiveIfStreaming()
            return
        }
        if (!cameras.contains(currentCameraIndex)) {
            setCameraIndex(cameras.first())
        }
    }

    private fun stopLiveIfStreaming() {
        if (!gateway.isStreaming()) {
            return
        }
        generation++
        gateway.stopStream(null)
        dispatcher.dispatch {
            resetErrorAndStatus()
            recoverableInterruption = false
            updateState(LiveStreamState.IDLE)
        }
    }

    private fun resetErrorAndStatus() {
        _error.postValue(null)
        _status.postValue(null)
    }

    private fun updateState(next: LiveStreamState) {
        currentState = next
        _state.postValue(next)
    }

    private companion object {
        private const val TAG = "LiveStreamWidgetModel"
        private const val UNKNOWN_INTERRUPTION_DETAIL = "live stream interrupted"
    }
}

/**
 * 串行执行器：保证 WidgetModel 内 state/status/error 变更在一致上下文内完成。
 * 生产环境使用主线程，测试可注入同步或排队实现。
 */
internal interface Dispatcher {
    fun dispatch(block: () -> Unit)
}

/** 生产实现：延迟创建主线程 Handler，避免纯 JVM 构造依赖真实 Looper。 */
private object MainThreadDispatcher : Dispatcher {
    private val handler: Handler by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Handler(Looper.getMainLooper())
    }

    override fun dispatch(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            handler.post(block)
        }
    }
}
