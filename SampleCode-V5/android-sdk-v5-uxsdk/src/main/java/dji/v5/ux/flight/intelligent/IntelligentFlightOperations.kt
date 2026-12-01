package dji.v5.ux.flight.intelligent

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import java.util.concurrent.atomic.AtomicBoolean

data class IntelligentFlightOperationResult(
    val operationLabel: String,
    val error: IDJIError? = null,
    val successLabel: String = operationLabel
) {
    val isSuccess: Boolean get() = error == null
}

/** Operations outlive telemetry subscriptions. cleanup never suppresses an in-flight completion.
 * Per-call callbacks always run on main, even with no active LiveData observer; use them to release UI busy state.
 * results is the latest completion, not a durable event queue. No global state/capability gate is imposed.
 */
class IntelligentFlightOperations internal constructor(
    private val onResult: ((IntelligentFlightOperationResult) -> Unit)?
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutableResults = MutableLiveData<IntelligentFlightOperationResult>()
    val results: LiveData<IntelligentFlightOperationResult> = mutableResults

    internal fun callback(
        operationLabel: String,
        completion: CommonCallbacks.CompletionCallback?,
        successLabel: String = operationLabel
    ): CommonCallbacks.CompletionCallback {
        val hasCompleted = AtomicBoolean(false)
        return object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() = publish(null)
            override fun onFailure(error: IDJIError) = publish(error)

            private fun publish(error: IDJIError?) {
                if (!hasCompleted.compareAndSet(false, true)) return
                mainHandler.post {
                    // Complete the caller first: presentation observers cannot leave its busy lock held.
                    if (error == null) completion?.onSuccess() else completion?.onFailure(error)
                    val operationResult = IntelligentFlightOperationResult(operationLabel, error, successLabel)
                    mutableResults.value = operationResult
                    onResult?.invoke(operationResult)
                }
            }
        }
    }
}
