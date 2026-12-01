package dji.sampleV5.aircraft.models

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.datacenter.livestream.LiveStreamSettings
import dji.v5.manager.datacenter.livestream.LiveStreamStatus
import dji.v5.manager.datacenter.livestream.LiveVideoBitrateMode
import dji.v5.manager.datacenter.livestream.StreamQuality
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.livestream.LiveStreamWidgetModel
import dji.v5.ux.media.livestream.config.LiveStreamRuntimeConfig
import dji.v5.ux.media.livestream.model.LiveStreamError
import dji.v5.ux.media.livestream.model.LiveStreamState

/**
 * ClassName : LiveStreamVM
 * Description : 直播VM，保留原公开 API，内部委托 [LiveStreamWidgetModel]；
 * 非敏感配置沿用原 SharedPreferences 键与拼接格式，保证 LiveFragment 零改动。
 * Author : daniel.chen
 * CreateDate : 2022/3/23 11:04 上午
 * Copyright : ©2022 DJI All Rights Reserved.
 */
class LiveStreamVM internal constructor(
    private val widgetModel: LiveStreamWidgetModel,
    private val legacyStore: LiveStreamLegacyStore
) : DJIViewModel() {

    constructor() : this(LiveStreamWidgetModel(), SharedPrefsLiveStreamLegacyStore())

    val liveStreamStatus = MutableLiveData<LiveStreamStatus?>()
    val liveStreamError = MutableLiveData<IDJIError?>()
    val liveStreamState = MutableLiveData<LiveStreamState>()
    val availableCameraList = MutableLiveData<List<ComponentIndexType>>()

    private val statusObserver = Observer<LiveStreamStatus?> { liveStreamStatus.postValue(it) }

    private val errorObserver = Observer<LiveStreamError?> {
        liveStreamError.postValue(it?.sdkError)
    }

    private val stateObserver = Observer<LiveStreamState> { liveStreamState.postValue(it) }

    private val camerasObserver = Observer<List<ComponentIndexType>> {
        availableCameraList.postValue(it)
    }

    init {
        widgetModel.state.observeForever(stateObserver)
        widgetModel.status.observeForever(statusObserver)
        widgetModel.error.observeForever(errorObserver)
        widgetModel.availableCameras.observeForever(camerasObserver)
        addListener()
    }

    override fun onCleared() {
        super.onCleared()
        removeListener()
        widgetModel.state.removeObserver(stateObserver)
        widgetModel.status.removeObserver(statusObserver)
        widgetModel.error.removeObserver(errorObserver)
        widgetModel.availableCameras.removeObserver(camerasObserver)
    }

    fun startStream(callback: CommonCallbacks.CompletionCallback?) {
        widgetModel.startStream(callback)
    }

    fun stopStream(callback: CommonCallbacks.CompletionCallback?) {
        widgetModel.stopStream(callback)
    }

    fun isStreaming(): Boolean = widgetModel.isStreaming()

    fun setCameraIndex(cameraIndex: ComponentIndexType) {
        widgetModel.setCameraIndex(cameraIndex)
    }

    fun setLiveStreamConfig(liveStreamSettings: LiveStreamSettings) {
        widgetModel.applySettings(liveStreamSettings)
    }

    fun setLiveStreamQuality(liveStreamQuality: StreamQuality) {
        widgetModel.setQuality(liveStreamQuality)
    }

    fun setLiveStreamScaleType(scaleType: ICameraStreamManager.ScaleType) {
        widgetModel.setLiveStreamScaleType(scaleType)
    }

    fun setLiveVideoBitRateMode(bitRateMode: LiveVideoBitrateMode) {
        widgetModel.setBitrateMode(bitRateMode)
    }

    fun setLiveVideoBitRate(bitrate: Int) {
        widgetModel.setBitrate(bitrate)
    }

    fun setRTMPConfig(rtmpUrl: String) {
        legacyStore.putString(RTMP_KEY, rtmpUrl)
        widgetModel.applyRuntimeConfig(LiveStreamRuntimeConfig.Rtmp(rtmpUrl))
    }

    fun getRtmpUrl(): String = legacyStore.getString(RTMP_KEY, "")

    fun setRTSPConfig(userName: String, password: String, port: Int, misbEnabled: Boolean = false) {
        legacyStore.putString(
            RTSP_KEY,
            listOf(userName, password, port.toString()).joinToString(LEGACY_SEPARATOR)
        )
        widgetModel.applyRuntimeConfig(
            LiveStreamRuntimeConfig.Rtsp(userName, password, port, misbEnabled)
        )
    }

    fun getRtspSettings(): String = legacyStore.getString(RTSP_KEY, "")

    fun setGB28181(
        serverIP: String,
        serverPort: Int,
        serverID: String,
        agentID: String,
        channel: String,
        localPort: Int,
        password: String
    ) {
        legacyStore.putString(
            GB28181_KEY,
            listOf(
                serverIP,
                serverPort.toString(),
                serverID,
                agentID,
                channel,
                localPort.toString(),
                password
            ).joinToString(LEGACY_SEPARATOR)
        )
        widgetModel.applyRuntimeConfig(
            LiveStreamRuntimeConfig.Gb28181(
                serverIP,
                serverPort,
                serverID,
                agentID,
                channel,
                localPort,
                password
            )
        )
    }

    fun getGb28181Settings(): String = legacyStore.getString(GB28181_KEY, "")

    fun setAgoraConfig(channelId: String, token: String, uid: String) {
        legacyStore.putString(
            AGORA_KEY,
            listOf(channelId, token, uid).joinToString(LEGACY_SEPARATOR)
        )
        widgetModel.applyRuntimeConfig(LiveStreamRuntimeConfig.Agora(channelId, token, uid))
    }

    fun getAgoraSettings(): String = legacyStore.getString(AGORA_KEY, "")

    fun addListener() {
        widgetModel.setup()
    }

    fun removeListener() {
        widgetModel.cleanup()
    }

    fun getAircraftStreamFrameInfo(cameraIndex: ComponentIndexType) =
        widgetModel.getAircraftStreamFrameInfo(cameraIndex)

    private companion object {
        const val RTMP_KEY = "livestream-rtmp"
        const val RTSP_KEY = "livestream-rtsp"
        const val GB28181_KEY = "livestream-gb28181"
        const val AGORA_KEY = "livestream-agora"
        const val LEGACY_SEPARATOR = "^_^"
    }
}
