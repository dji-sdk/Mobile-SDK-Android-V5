package com.dji.open.pilot.plugin.sampleitem.camerastream

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dji.open.pilot.plugin.common.MainViewModelServerConnectionStateSource
import com.dji.open.pilot.plugin.common.ServerConnectionStateSource
import com.dji.open.pilot.plugin.main.MainViewModel
import dji.open.pilot.client.manager.ServerState
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.ux.media.camerastream.multicamera.MultiCameraStreamWidgetModel

/**
 * 多路视频解码页的**列表** ViewModel，对齐 sample 的 `CameraStreamListVM`。
 *
 * 职责只有两件：暴露可用相机列表、暴露 Pilot 连接状态。
 * 单个相机的预览与全部控制操作由 [CameraStreamCellViewModel] 承担（每相机一个实例）。
 *
 * 这里持有的 model 与各 cell 的 model 是不同实例：本实例只用于监听相机列表，
 * 与 sample 的「List 1 个 + 每 Detail 1 个」结构一致。
 */
class MultiCameraStreamDemoViewModel internal constructor(
    private val model: MultiCameraStreamWidgetModel,
    private val serverStateSource: ServerConnectionStateSource
) : ViewModel() {

    val availableCameras: LiveData<List<ComponentIndexType>> = model.availableCameras

    private val _isConnected = MutableLiveData(false)
    val isConnected: LiveData<Boolean> = _isConnected

    /** model 当前是否处于已 setup 状态，避免首次连接时重复 setup、断连后漏 setup */
    private var isModelSetUp = false

    private val serverStateObserver = Observer<ServerState> { state ->
        onServerStateChanged(state == ServerState.CONNECTED)
    }

    init {
        model.setup()
        isModelSetUp = true
        serverStateSource.serverState.observeForever(serverStateObserver)
    }

    override fun onCleared() {
        super.onCleared()
        serverStateSource.serverState.removeObserver(serverStateObserver)
        model.cleanup()
    }

    internal fun onServerStateChanged(isConnected: Boolean) {
        _isConnected.postValue(isConnected)
        if (!isConnected) {
            if (isModelSetUp) {
                // 断连：释放相机列表监听，避免残留跨进程回调
                model.cleanup()
                isModelSetUp = false
            }
        } else if (!isModelSetUp) {
            model.setup()
            isModelSetUp = true
        }
    }

    companion object {
        fun factory(mainViewModel: MainViewModel): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MultiCameraStreamDemoViewModel(
                        MultiCameraStreamWidgetModel(),
                        MainViewModelServerConnectionStateSource(mainViewModel)
                    ) as T
            }
    }
}
