package dji.v5.ux.flight.intelligent

import dji.sdk.keyvalue.value.flightcontroller.FlyToMode
import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.intelligent.flyto.FlyToParam
import dji.v5.manager.intelligent.flyto.FlyToTarget
import dji.v5.manager.intelligent.flyto.IFlyToMissionManager

class FlyToController internal constructor(
    private val manager: IFlyToMissionManager,
    private val operations: IntelligentFlightOperations
) {
    @JvmOverloads
    fun startFlyTo(target: FlyToTarget, completion: CommonCallbacks.CompletionCallback? = null) {
        manager.startMission(IntelligentFlightSnapshots.flyToTarget(target), null, operations.callback("startFlyTo", completion))
    }

    @JvmOverloads
    fun stopFlyTo(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.stopMission(operations.callback("stopFlyTo", completion))
    }

    @JvmOverloads
    fun updateFlyToTarget(target: FlyToTarget, completion: CommonCallbacks.CompletionCallback? = null) {
        manager.updateMissionTarget(IntelligentFlightSnapshots.flyToTarget(target), operations.callback("updateFlyToTarget", completion))
    }

    @JvmOverloads
    fun setFlyToMode(mode: FlyToMode, completion: CommonCallbacks.CompletionCallback? = null) {
        val param = FlyToParam().apply { flyToMode = mode }
        manager.updateMissionParam(param, operations.callback("setFlyToMode:$mode", completion))
    }

    @JvmOverloads
    fun setFlyToHeight(height: Int, completion: CommonCallbacks.CompletionCallback? = null) {
        val param = FlyToParam().apply { this.height = height }
        // Keep the historical Sample toast label (including its setFlyToMode spelling).
        manager.updateMissionParam(param, operations.callback("setFlyToMode:$height", completion))
    }
}
