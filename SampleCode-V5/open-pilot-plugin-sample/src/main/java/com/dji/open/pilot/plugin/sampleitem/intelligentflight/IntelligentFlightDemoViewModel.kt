package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import com.dji.open.pilot.plugin.common.Event
import dji.open.pilot.client.manager.ServerState
import dji.v5.common.error.IDJIError
import dji.v5.ux.flight.intelligent.IntelligentFlightModel
import dji.v5.ux.flight.intelligent.IntelligentFlightOperationResult

/** Page lifecycle and result delivery; all SDK mission parameters stay in the public controllers. */
class IntelligentFlightDemoViewModel : ViewModel() {
    val model = IntelligentFlightModel(onOperationResult = ::deliverOperation)
    private val mutableMessages = MutableLiveData<Event<IntelligentFlightOperationResult>>()
    val messages: LiveData<Event<IntelligentFlightOperationResult>> = mutableMessages
    private val mutableCanOperate = MutableLiveData(true)
    val canOperate: LiveData<Boolean> = mutableCanOperate
    private var connectionState: LiveData<ServerState>? = null
    private var isStarted = false
    private var isCleared = false
    private val connectionObserver = Observer<ServerState> { state ->
        mutableCanOperate.value = state == ServerState.CONNECTED
        updateListeners()
    }
    private val errorObserver = Observer<IDJIError> { error ->
        deliverOperation(IntelligentFlightOperationResult("intelligentFlightError", error))
    }

    init {
        model.intelligentFlightError.observeForever(errorObserver)
    }

    fun bindConnection(source: LiveData<ServerState>) {
        if (connectionState === source) return
        connectionState?.removeObserver(connectionObserver)
        connectionState = source
        mutableCanOperate.value = source.value == null || source.value == ServerState.CONNECTED
        source.observeForever(connectionObserver)
    }

    fun onStart() {
        isStarted = true
        updateListeners()
    }

    fun onStop() {
        isStarted = false
        model.cleanListener()
        mutableMessages.value?.getContentIfNotHandled()
    }

    fun execute(operation: () -> Unit) {
        if (isStarted && !isCleared && canOperate.value != false) operation()
    }

    private fun updateListeners() {
        if (isStarted && canOperate.value != false) model.initListener() else model.cleanListener()
    }

    private fun deliverOperation(operationResult: IntelligentFlightOperationResult) {
        if (!isStarted || isCleared) return
        mutableMessages.value = Event(operationResult)
    }

    override fun onCleared() {
        isCleared = true
        isStarted = false
        model.cleanListener()
        model.intelligentFlightError.removeObserver(errorObserver)
        connectionState?.removeObserver(connectionObserver)
        connectionState = null
        super.onCleared()
    }
}
