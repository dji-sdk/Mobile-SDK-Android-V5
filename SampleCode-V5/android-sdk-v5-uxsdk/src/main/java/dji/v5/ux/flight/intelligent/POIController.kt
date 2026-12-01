package dji.v5.ux.flight.intelligent

import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.intelligent.poi.IPOIMissionManager
import dji.v5.manager.intelligent.poi.POIParam
import dji.v5.manager.intelligent.poi.POITarget

class POIController internal constructor(
    private val manager: IPOIMissionManager,
    private val operations: IntelligentFlightOperations
) {
    @JvmOverloads
    fun startPOIMission(target: POITarget, completion: CommonCallbacks.CompletionCallback? = null) {
        manager.startMission(IntelligentFlightSnapshots.poiTarget(target), null, operations.callback("startPOIMission", completion))
    }

    @JvmOverloads
    fun stopPOIMission(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.stopMission(operations.callback("stopPOIMission", completion))
    }

    @JvmOverloads
    fun updatePOIMissionTarget(target: POITarget, completion: CommonCallbacks.CompletionCallback? = null) {
        manager.updateMissionTarget(IntelligentFlightSnapshots.poiTarget(target), operations.callback("updatePOIMissionTarget,$target", completion))
    }

    @JvmOverloads
    fun updatePOICircleSpeed(speed: Double, completion: CommonCallbacks.CompletionCallback? = null) {
        val param = POIParam().apply { circleSpeed = speed }
        manager.updateMissionParam(param, operations.callback("updatePOICircleSpeed,$param", completion))
    }

    @JvmOverloads
    fun lockCircularVelocity(isLocked: Boolean, completion: CommonCallbacks.CompletionCallback? = null) {
        manager.lockCircularVelocity(isLocked, operations.callback("lockCircularVelocity:$isLocked", completion))
    }

    @JvmOverloads
    fun lockGimbalPitch(isLocked: Boolean, completion: CommonCallbacks.CompletionCallback? = null) {
        manager.lockGimbalPitch(isLocked, operations.callback("lockGimbalPitch:$isLocked", completion))
    }
}
