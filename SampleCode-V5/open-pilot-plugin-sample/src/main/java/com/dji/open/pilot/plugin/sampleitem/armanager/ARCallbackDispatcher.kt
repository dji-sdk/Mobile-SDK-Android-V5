package com.dji.open.pilot.plugin.sampleitem.armanager

import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError

/** 将 SDK 回调收敛到业务线程，并隔离已结束的插件会话。 */
internal class ARCallbackDispatcher(
    private val dispatch: (() -> Unit) -> Unit,
    private val session: () -> Int?
) {
    fun wrap(callback: CommonCallbacks.CompletionCallback, onFinished: () -> Unit = {}): CommonCallbacks.CompletionCallback {
        val generation = session()
        return object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() = deliver(generation) { callback.onSuccess(); onFinished() }
            override fun onFailure(error: IDJIError) = deliver(generation) { callback.onFailure(error); onFinished() }
        }
    }

    fun <T> wrap(callback: CommonCallbacks.CompletionCallbackWithParam<T>, onFinished: () -> Unit = {}):
        CommonCallbacks.CompletionCallbackWithParam<T> {
        val generation = session()
        return object : CommonCallbacks.CompletionCallbackWithParam<T> {
            override fun onSuccess(value: T?) = deliver(generation) { callback.onSuccess(value); onFinished() }
            override fun onFailure(error: IDJIError) = deliver(generation) { callback.onFailure(error); onFinished() }
        }
    }

    private fun deliver(generation: Int?, action: () -> Unit) {
        dispatch {
            if (generation != null && generation == session()) action()
        }
    }
}
