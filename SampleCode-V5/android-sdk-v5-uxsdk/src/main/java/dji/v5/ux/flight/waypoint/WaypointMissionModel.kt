package dji.v5.ux.flight.waypoint

import androidx.lifecycle.MutableLiveData
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import java.util.concurrent.atomic.AtomicLong

data class WaypointUploadState(
    val tips: String = "",
    val updateProgress: Double = 0.0,
    val error: IDJIError? = null
)

/** UI-independent mission facade shared by SDK Sample and Pilot plugins. */
class WaypointMissionModel {
    val gateway = WaypointMissionGateway()
    val telemetry = WaypointTelemetry()
    val files = WaypointMissionFileService()
    val missionUploadState = MutableLiveData<WaypointUploadState>()
    val flightControlState get() = telemetry.flightControlState
    private val uploadGeneration = AtomicLong()

    fun pushKMZFileToAircraft(missionPath: String) {
        val generation = uploadGeneration.incrementAndGet()
        gateway.pushKMZFileToAircraft(missionPath, object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
            override fun onProgressUpdate(progress: Double) {
                if (uploadGeneration.get() == generation) missionUploadState.value = WaypointUploadState(updateProgress = progress)
            }
            override fun onSuccess() {
                if (uploadGeneration.get() == generation) missionUploadState.value = WaypointUploadState(tips = "Mission Upload Success")
            }
            override fun onFailure(error: IDJIError) {
                if (uploadGeneration.get() == generation) missionUploadState.value = WaypointUploadState(error = error)
            }
        })
    }

    fun cleanup() {
        uploadGeneration.incrementAndGet()
        gateway.cleanup()
        telemetry.cancelListenFlightControlState()
    }
}
