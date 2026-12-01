package dji.v5.ux.flight.intelligent

import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.interfaces.IIntelligentFlightManager

class AutoSensingController internal constructor(
    private val manager: IIntelligentFlightManager,
    private val operations: IntelligentFlightOperations
) {
    @JvmOverloads
    fun startAutoSensing(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.startAutoSensing(operations.callback("startAutoSensing", completion))
    }

    @JvmOverloads
    fun stopAutoSensing(completion: CommonCallbacks.CompletionCallback? = null) {
        manager.stopAutoSensing(operations.callback("stopAutoSensing", completion))
    }

    @JvmOverloads
    fun selectIntelligentModel(model: Int, completion: CommonCallbacks.CompletionCallback? = null) {
        manager.selectIntelligentModel(model, operations.callback("selectIntelligentModel", completion, "selectIntelligentModel,$model"))
    }
}
