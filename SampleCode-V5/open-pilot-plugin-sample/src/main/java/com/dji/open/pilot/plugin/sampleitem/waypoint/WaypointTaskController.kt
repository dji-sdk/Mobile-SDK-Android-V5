package com.dji.open.pilot.plugin.sampleitem.waypoint

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.MutableLiveData
import com.dji.open.pilot.plugin.R
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.flightcontroller.FlightMode
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.KeyManager
import dji.v5.manager.aircraft.waypoint3.*
import dji.v5.manager.aircraft.waypoint3.model.BreakPointInfo
import dji.v5.manager.aircraft.waypoint3.model.WaylineExecutingInfo
import dji.v5.manager.aircraft.waypoint3.model.WaypointMissionExecuteState
import dji.v5.ux.flight.waypoint.WaypointMissionModel
import java.io.File

/** Foreground subscriptions are independent from in-flight SDK operation callbacks. */
class WaypointTaskController(private val model: WaypointMissionModel) {
    val isPilotConnected = MutableLiveData(false)
    val isBusy = MutableLiveData(false)
    val missionState = MutableLiveData<WaypointMissionExecuteState?>()
    val flightMode = MutableLiveData<FlightMode?>()
    val executingStatus = MutableLiveData(WaypointMessage(R.string.wp_unknown))
    val actionStatus = MutableLiveData(WaypointMessage(R.string.wp_unknown))
    val interruptionStatus = MutableLiveData<WaypointMessage?>()
    val taskStatus = MutableLiveData(WaypointMessage(R.string.wp_unknown))
    val taskResult = MutableLiveData<Pair<Int, WaypointMessage>?>()
    val aircraftUploadStatus = MutableLiveData(WaypointMessage(R.string.wp_unknown))
    val pilotImportStatus = MutableLiveData(WaypointMessage(R.string.wp_unknown))
    private val mainHandler = Handler(Looper.getMainLooper())
    private var generation = 0L
    private var isConnected = false
    private var hasFlightModeEvent = false
    private var isAttached = false
    private var observationGeneration = 0L
    private var operationTimeout: Runnable? = null
    private val stateListener = WaypointMissionExecuteStateListener { state -> missionState.value = state }
    private val executingListener = object : WaylineExecutingInfoListener {
        override fun onWaylineExecutingInfoUpdate(executingInfo: WaylineExecutingInfo) {
            executingStatus.value = WaypointMessage(R.string.wp_executing,
                listOf(executingInfo.missionFileName, executingInfo.waylineID, executingInfo.currentWaypointIndex))
        }
        override fun onWaylineExecutingInterruptReasonUpdate(error: IDJIError?) {
            interruptionStatus.value = error?.let(::failure)
        }
    }
    private val actionListener = object : WaypointActionListener {
        override fun onExecutionStart(actionId: Int) = action(-1, actionId, true, null)
        override fun onExecutionStart(actionGroup: Int, actionId: Int) = action(actionGroup, actionId, true, null)
        override fun onExecutionFinish(actionId: Int, error: IDJIError?) = action(-1, actionId, false, error)
        override fun onExecutionFinish(actionGroup: Int, actionId: Int, error: IDJIError?) = action(actionGroup, actionId, false, error)
    }

    fun connect(shouldConnect: Boolean) {
        if (isConnected == shouldConnect) return
        detach()
        generation++
        isConnected = shouldConnect
        isPilotConnected.value = shouldConnect
        finishOperation()
        missionState.value = null
        flightMode.value = null
        executingStatus.value = WaypointMessage(R.string.wp_unknown)
        actionStatus.value = WaypointMessage(R.string.wp_unknown)
        interruptionStatus.value = null
        model.flightControlState.value = null
        model.cleanup()
        KeyManager.getInstance().cancelListen(this)
        if (!shouldConnect) {
            taskStatus.value = WaypointMessage(R.string.wp_disconnected)
            pilotImportStatus.value = WaypointMessage(R.string.wp_disconnected)
            return
        }
    }

    fun attach() {
        if (!isConnected || isAttached) return
        isAttached = true
        observationGeneration++
        try {
            model.gateway.addMissionStateListener(stateListener)
            model.gateway.addWaylineExecutingInfoListener(executingListener)
            model.gateway.addWaypointActionListener(actionListener)
            observeFlightMode()
            model.telemetry.listenFlightControlState()
        } catch (error: Exception) {
            detach()
            taskStatus.value = WaypointMessage(R.string.wp_failure, listOf(error.message.orEmpty()))
        }
    }

    fun detach() {
        isAttached = false
        observationGeneration++
        model.gateway.removeMissionStateListener(stateListener)
        model.gateway.removeWaylineExecutingInfoListener(executingListener)
        model.gateway.removeWaypointActionListener(actionListener)
        model.telemetry.cancelListenFlightControlState()
        KeyManager.getInstance().cancelListen(this)
    }

    private fun observeFlightMode() {
        val expected = observationGeneration
        hasFlightModeEvent = false
        val key = KeyTools.createKey(FlightControllerKey.KeyFlightMode)
        KeyManager.getInstance().listen(key, this) { _, mode ->
            mainHandler.post {
                if (isObservationCurrent(expected)) { hasFlightModeEvent = true; flightMode.value = mode }
            }
        }
        KeyManager.getInstance().getValue(key, object : CommonCallbacks.CompletionCallbackWithParam<FlightMode> {
            override fun onSuccess(mode: FlightMode?) {
                mainHandler.post { if (isObservationCurrent(expected) && !hasFlightModeEvent) flightMode.value = mode }
            }
            override fun onFailure(error: IDJIError) {
                mainHandler.post { if (isObservationCurrent(expected)) taskStatus.value = failure(error) }
            }
        })
    }

    fun operationGeneration(): Long = generation
    fun isOperationCurrent(expected: Long): Boolean = isCurrent(expected)

    private fun isUploadStateAllowed(): Boolean = missionState.value == null ||
        missionState.value == WaypointMissionExecuteState.READY

    fun canUploadAircraft(): Boolean = isBusy.value != true && isUploadStateAllowed()
    fun canStartMission(): Boolean = isBusy.value != true && !isStartModeBlocked(flightMode.value)
    fun canStopMission(): Boolean = isBusy.value != true && missionState.value != WaypointMissionExecuteState.READY

    private fun isStartModeBlocked(mode: FlightMode?) = mode == FlightMode.GO_HOME || mode == FlightMode.AUTO_LANDING

    fun checkAircraftUpload(): Boolean {
        if (!canOperate()) return false
        if (isUploadStateAllowed()) return true
        aircraftUploadStatus.value = WaypointMessage(R.string.wp_upload_blocked, listOf(missionState.value.toString()))
        return false
    }

    private fun checkStart(): Boolean {
        val mode = try {
            model.telemetry.getFlightMode().takeUnless { it == FlightMode.UNKNOWN } ?: flightMode.value
        } catch (error: Exception) {
            publishTaskResult(R.string.wp_start, exceptionMessage(error))
            return false
        }
        flightMode.value = mode
        if (!isStartModeBlocked(mode)) return true
        publishTaskResult(R.string.wp_start, WaypointMessage(R.string.wp_start_blocked, listOf(mode.toString())))
        return false
    }

    private fun action(group: Int, id: Int, isStarting: Boolean, error: IDJIError?) {
        actionStatus.value = WaypointMessage(if (isStarting) R.string.wp_action_start else R.string.wp_action_finish,
            listOf(group, id, error?.let { "${it.errorCode()}: ${it.description()}" }.orEmpty()))
    }

    private fun isCurrent(expected: Long) = isConnected && expected == generation
    private fun isObservationCurrent(expected: Long) = isConnected && isAttached && expected == observationGeneration
    private fun failure(error: IDJIError) = WaypointMessage(R.string.wp_sdk_error, listOf(error.errorCode(), error.description().orEmpty()))

    fun upload(file: File) {
        if (!checkAircraftUpload()) return
        transfer(file, false)
    }

    fun importToPilot(file: File) {
        if (!canOperate()) return
        transfer(file, true)
    }

    private fun transfer(file: File, isPilot: Boolean) {
        val target = if (isPilot) pilotImportStatus else aircraftUploadStatus
        beginOperation(UPLOAD_TIMEOUT_MS, target)
        val expected = generation
        target.value = WaypointMessage(R.string.wp_working)
        fun completeTransfer(message: WaypointMessage) {
            finishOperation()
            target.value = message
            if (isPilot) taskResult.value = R.string.wp_import_pilot to message
        }
        val callback = object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
            override fun onProgressUpdate(progress: Double) {
                if (isCurrent(expected)) {
                    armTimeout(UPLOAD_TIMEOUT_MS, target)
                    target.value = WaypointMessage(R.string.wp_progress, listOf(if (isPilot) progress * 100 else progress))
                }
            }
            override fun onSuccess() {
                if (isCurrent(expected)) {
                    completeTransfer(WaypointMessage(
                        if (isPilot) R.string.wp_pilot_import_success else R.string.wp_file_success,
                        listOf(file.name)
                    ))
                }
            }
            override fun onFailure(error: IDJIError) {
                if (isCurrent(expected)) completeTransfer(failure(error))
            }
        }
        try {
            if (isPilot) model.gateway.pushKMZFileToRemote(file.path, callback)
            else model.gateway.pushKMZFileToAircraft(file.path, callback)
        } catch (error: Exception) {
            if (isCurrent(expected)) completeTransfer(exceptionMessage(error))
        }
    }

    fun execute(operation: WaypointTask, file: File, ids: List<Int>, breakpoint: BreakPointInfo?) {
        if (!canOperate()) return
        if (operation == WaypointTask.START && !checkStart()) return
        val label = when (operation) {
            WaypointTask.START -> R.string.wp_start
            WaypointTask.PAUSE -> R.string.wp_pause
            WaypointTask.RESUME -> R.string.wp_resume
            WaypointTask.STOP -> R.string.wp_stop
            WaypointTask.RESUME_WITH_BP -> R.string.wp_resume_bp
        }
        if (operation == WaypointTask.STOP && missionState.value == WaypointMissionExecuteState.READY) {
            publishTaskResult(label, WaypointMessage(R.string.wp_stop_ready))
            return
        }
        perform(label) {
            val callback = completion(observationGeneration, label)
            when (operation) {
                WaypointTask.START -> {
                    val missionId = model.gateway.missionId(file.path)
                    if (ids.isEmpty()) model.gateway.startMission(missionId, callback)
                    else model.gateway.startMission(missionId, ids, callback)
                }
                WaypointTask.PAUSE -> model.gateway.pauseMission(callback)
                WaypointTask.RESUME -> model.gateway.resumeMission(callback)
                WaypointTask.STOP -> model.gateway.stopMission(model.gateway.missionId(file.path), callback)
                WaypointTask.RESUME_WITH_BP -> model.gateway.resumeMission(requireNotNull(breakpoint), callback)
            }
        }
    }

    fun query(file: File, shouldRestart: Boolean, override: BreakPointInfo?, canRestart: () -> Boolean) {
        if (!canOperate()) return
        if (shouldRestart && !checkStart()) return
        val label = if (shouldRestart) R.string.wp_restart_bp else R.string.wp_query_bp
        perform(label) {
            // Freeze mission identity and optional form values before the asynchronous query.
            val missionId = model.gateway.missionId(file.path)
            val expected = observationGeneration
            val overrideWaypointID = override?.waypointID
            val overrideProgress = override?.segmentProgress
            model.gateway.queryBreakPointInfoFromAircraft(missionId, object : CommonCallbacks.CompletionCallbackWithParam<BreakPointInfo> {
                override fun onSuccess(breakpoint: BreakPointInfo?) {
                    if (!isObservationCurrent(expected)) return
                    if (breakpoint == null) {
                        publishTaskResult(label, WaypointMessage(R.string.wp_no_breakpoint))
                        return
                    }
                    val queryMessage = WaypointMessage(R.string.wp_breakpoint_result,
                        listOf(missionId, breakpoint.waypointID, breakpoint.segmentProgress, breakpoint.location.toString()))
                    if (!shouldRestart) { publishTaskResult(label, queryMessage); return }
                    taskStatus.value = queryMessage
                    if (!canRestart() || !checkStart()) return
                    if (overrideWaypointID != null && overrideProgress != null) {
                        breakpoint.waypointID = overrideWaypointID
                        breakpoint.segmentProgress = overrideProgress
                    }
                    try {
                        model.gateway.startMission(missionId, breakpoint, completion(expected, label))
                    } catch (error: Exception) { publishTaskResult(label, exceptionMessage(error)) }
                }
                override fun onFailure(error: IDJIError) {
                    if (isObservationCurrent(expected)) publishTaskResult(label, failure(error))
                }
            })
        }
    }

    private fun canOperate(): Boolean {
        if (!isConnected) {
            taskStatus.value = WaypointMessage(R.string.wp_disconnected)
            return false
        }
        return isBusy.value != true
    }

    private fun perform(label: Int, operation: () -> Unit) {
        // Match the original Sample: each click sends an independent SDK command.
        try { operation() } catch (error: Exception) { publishTaskResult(label, exceptionMessage(error)) }
    }

    private fun exceptionMessage(error: Exception) =
        WaypointMessage(R.string.wp_failure, listOf(error.message.orEmpty()))

    private fun publishTaskResult(label: Int, message: WaypointMessage) {
        taskStatus.value = message
        taskResult.value = label to message
    }

    private fun completion(expected: Long, label: Int) = object : CommonCallbacks.CompletionCallback {
        override fun onSuccess() {
            if (isObservationCurrent(expected)) publishTaskResult(label, WaypointMessage(R.string.wp_success))
        }
        override fun onFailure(error: IDJIError) {
            if (isObservationCurrent(expected)) publishTaskResult(label, failure(error))
        }
    }

    fun close() {
        connect(false)
        detach()
        finishOperation()
        model.cleanup()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun beginOperation(timeoutMs: Long, target: MutableLiveData<WaypointMessage> = taskStatus) {
        generation++
        isBusy.value = true
        armTimeout(timeoutMs, target)
    }

    private fun armTimeout(timeoutMs: Long, target: MutableLiveData<WaypointMessage> = taskStatus) {
        operationTimeout?.let(mainHandler::removeCallbacks)
        val expected = generation
        operationTimeout = Runnable {
            if (isCurrent(expected)) {
                // A notification deadline cannot cancel SDK work or release its operation lock.
                operationTimeout = null
                target.value = WaypointMessage(R.string.wp_operation_waiting)
            }
        }.also { mainHandler.postDelayed(it, timeoutMs) }
    }

    private fun finishOperation() {
        operationTimeout?.let(mainHandler::removeCallbacks)
        operationTimeout = null
        generation++
        isBusy.value = false
    }

    private companion object {
        const val UPLOAD_TIMEOUT_MS = 120_000L
    }
}
