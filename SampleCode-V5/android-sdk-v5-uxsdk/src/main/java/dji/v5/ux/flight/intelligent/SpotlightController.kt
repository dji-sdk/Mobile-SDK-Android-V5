package dji.v5.ux.flight.intelligent

import dji.sdk.keyvalue.value.common.DoubleRect
import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.intelligent.TargetType
import dji.v5.manager.intelligent.spotlight.ISpotLightManager
import dji.v5.manager.intelligent.spotlight.SpotLightTarget

class SpotlightController internal constructor(
    private val manager: ISpotLightManager,
    private val operations: IntelligentFlightOperations
) {
    @JvmOverloads
    fun enterSpotLightMode(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.enterSpotLightMode(operations.callback("enterSpotLightMode", completion))
    }

    @JvmOverloads
    fun exitSpotLightMode(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.exitSpotLightMode(operations.callback("exitSpotLightMode", completion))
    }

    @JvmOverloads
    fun startSpotlight(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.startMission(null, null, operations.callback("startSpotlight", completion))
    }

    @JvmOverloads
    fun selectAutoTarget(index: Int, completion: CommonCallbacks.CompletionCallback? = null) {
        val target = SpotLightTarget().apply { targetIndex = index; targetType = TargetType.INDEX }
        manager.updateMissionTarget(target, operations.callback("selectAutoTarget:$index", completion))
    }

    @JvmOverloads
    fun selectManualTarget(bound: DoubleRect, completion: CommonCallbacks.CompletionCallback? = null) {
        val target = SpotLightTarget().apply {
            targetRect = IntelligentFlightSnapshots.rect(bound)
            targetType = TargetType.RECT
        }
        manager.updateMissionTarget(target, operations.callback("selectManualTarget:$bound", completion))
    }

    @JvmOverloads
    fun confirmTarget(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.confirmTarget(operations.callback("confirmTarget", completion))
    }

    @JvmOverloads
    fun stopSpotlight(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.stopMission(operations.callback("stopSpotlight", completion))
    }
}
