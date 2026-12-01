package dji.sampleV5.aircraft.models

import androidx.lifecycle.LiveData
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.ux.media.camerastream.multicamera.MultiCameraStreamWidgetModel

class CameraStreamListVM internal constructor(
    private val streamModel: MultiCameraStreamWidgetModel
) : DJIViewModel() {

    constructor() : this(MultiCameraStreamWidgetModel())

    init {
        streamModel.setup()
    }

    override fun onCleared() {
        super.onCleared()
        streamModel.cleanup()
    }

    val availableCameraListData: LiveData<List<ComponentIndexType>>
        get() = streamModel.availableCameras
}
