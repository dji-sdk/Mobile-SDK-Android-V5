package dji.v5.ux.flight.intelligent

import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.intelligent.smarttrack.ISmartTrackMissionManager
import dji.v5.manager.intelligent.smarttrack.SmartTrackTarget

class SmartTrackController internal constructor(
    private val manager: ISmartTrackMissionManager,
    private val operations: IntelligentFlightOperations
) {
    @JvmOverloads
    fun startSmartTrack(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.startMission(null, null, operations.callback("startSmartTrack", completion))
    }

    @JvmOverloads
    fun stopSmartTrack(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.stopMission(operations.callback("stopSmartTrack", completion))
    }

    @JvmOverloads
    fun selectTrackingTarget(index: Int, completion: CommonCallbacks.CompletionCallback? = null) {
        val target = SmartTrackTarget().apply { this.index = index }
        manager.updateMissionTarget(target, operations.callback("selectTrackingTarget:$index", completion))
    }
}
