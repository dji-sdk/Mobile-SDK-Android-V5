package dji.v5.ux.flight.waypoint

import android.os.Handler
import android.os.Looper
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.aircraft.waypoint3.*
import dji.v5.manager.aircraft.waypoint3.model.BreakPointInfo
import dji.v5.manager.aircraft.waypoint3.model.WaylineExecutingInfo
import dji.v5.utils.common.FileUtils
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicLong

/** Owns only this caller's listeners. All asynchronous delivery is on the main thread. */
class WaypointMissionGateway {
    private val manager = WaypointMissionManager.getInstance()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionGeneration = AtomicLong()
    private val stateListeners = IdentityHashMap<WaypointMissionExecuteStateListener, WaypointMissionExecuteStateListener>()
    private val executingListeners = IdentityHashMap<WaylineExecutingInfoListener, WaylineExecutingInfoListener>()
    private val actionListeners = IdentityHashMap<WaypointActionListener, WaypointActionListener>()

    private fun dispatch(delivery: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) delivery() else mainHandler.post(delivery)
    }

    private fun dispatchSession(generation: Long, delivery: () -> Unit) = dispatch {
        if (sessionGeneration.get() == generation) delivery()
    }

    private fun completion(callback: CommonCallbacks.CompletionCallback): CommonCallbacks.CompletionCallback {
        val generation = sessionGeneration.get()
        return object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() = dispatchSession(generation) { callback.onSuccess() }
            override fun onFailure(error: IDJIError) = dispatchSession(generation) { callback.onFailure(error) }
        }
    }

    private fun progress(callback: CommonCallbacks.CompletionCallbackWithProgress<Double>): CommonCallbacks.CompletionCallbackWithProgress<Double> {
        val generation = sessionGeneration.get()
        return object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
            override fun onProgressUpdate(progress: Double) = dispatchSession(generation) { callback.onProgressUpdate(progress) }
            override fun onSuccess() = dispatchSession(generation) { callback.onSuccess() }
            override fun onFailure(error: IDJIError) = dispatchSession(generation) { callback.onFailure(error) }
        }
    }

    fun pushKMZFileToAircraft(path: String, callback: CommonCallbacks.CompletionCallbackWithProgress<Double>) =
        manager.pushKMZFileToAircraft(path, progress(callback))

    /** Imports the KMZ into Pilot's mission library through the unified SDK manager. */
    fun pushKMZFileToRemote(path: String, callback: CommonCallbacks.CompletionCallbackWithProgress<Double>) =
        manager.pushKMZFileToRemote(path, progress(callback))

    fun getAvailableWaylineIDs(path: String): List<Int> = manager.getAvailableWaylineIDs(path)
    fun missionId(path: String): String = requireNotNull(FileUtils.getFileName(path, ".kmz")) {
        "Mission file does not exist: $path"
    }

    fun startMission(missionId: String, callback: CommonCallbacks.CompletionCallback) =
        manager.startMission(missionId, completion(callback))

    fun startMission(missionId: String, waylineIDs: List<Int>, callback: CommonCallbacks.CompletionCallback) =
        manager.startMission(missionId, waylineIDs, completion(callback))

    fun startMission(missionId: String, breakPointInfo: BreakPointInfo, callback: CommonCallbacks.CompletionCallback) =
        manager.startMission(missionId, breakPointInfo, completion(callback))

    fun pauseMission(callback: CommonCallbacks.CompletionCallback) = manager.pauseMission(completion(callback))
    fun resumeMission(callback: CommonCallbacks.CompletionCallback) = manager.resumeMission(completion(callback))
    fun resumeMission(breakPointInfo: BreakPointInfo, callback: CommonCallbacks.CompletionCallback) =
        manager.resumeMission(breakPointInfo, completion(callback))
    fun stopMission(missionId: String, callback: CommonCallbacks.CompletionCallback) =
        manager.stopMission(missionId, completion(callback))

    fun queryBreakPointInfoFromAircraft(missionId: String, callback: CommonCallbacks.CompletionCallbackWithParam<BreakPointInfo>) {
        val generation = sessionGeneration.get()
        manager.queryBreakPointInfoFromAircraft(missionId, object : CommonCallbacks.CompletionCallbackWithParam<BreakPointInfo> {
            override fun onSuccess(breakPointInfo: BreakPointInfo?) = dispatchSession(generation) { callback.onSuccess(breakPointInfo) }
            override fun onFailure(error: IDJIError) = dispatchSession(generation) { callback.onFailure(error) }
        })
    }

    private fun dispatchListener(isRegistered: () -> Boolean, delivery: () -> Unit) {
        // Always enqueue so synchronous SDK registration callbacks cannot invoke consumers under our lock.
        mainHandler.post {
            val shouldDeliver = synchronized(this) { isRegistered() }
            if (shouldDeliver) delivery()
        }
    }

    @Synchronized
    fun addMissionStateListener(listener: WaypointMissionExecuteStateListener) {
        if (stateListeners.containsKey(listener)) return
        lateinit var wrapper: WaypointMissionExecuteStateListener
        wrapper = WaypointMissionExecuteStateListener { state ->
            dispatchListener({ stateListeners[listener] === wrapper }) { listener.onMissionStateUpdate(state) }
        }
        stateListeners[listener] = wrapper
        manager.addWaypointMissionExecuteStateListener(wrapper)
    }

    @Synchronized
    fun removeMissionStateListener(listener: WaypointMissionExecuteStateListener) {
        stateListeners.remove(listener)?.let { manager.removeWaypointMissionExecuteStateListener(it) }
    }

    @Synchronized
    fun addWaylineExecutingInfoListener(listener: WaylineExecutingInfoListener) {
        if (executingListeners.containsKey(listener)) return
        val wrapper = object : WaylineExecutingInfoListener {
            override fun onWaylineExecutingInfoUpdate(executingInfo: WaylineExecutingInfo) =
                dispatchListener({ executingListeners[listener] === this }) {
                    listener.onWaylineExecutingInfoUpdate(executingInfo)
                }
            override fun onWaylineExecutingInterruptReasonUpdate(error: IDJIError?) =
                dispatchListener({ executingListeners[listener] === this }) {
                    listener.onWaylineExecutingInterruptReasonUpdate(error)
                }
        }
        executingListeners[listener] = wrapper
        manager.addWaylineExecutingInfoListener(wrapper)
    }

    @Synchronized
    fun removeWaylineExecutingInfoListener(listener: WaylineExecutingInfoListener) {
        executingListeners.remove(listener)?.let { manager.removeWaylineExecutingInfoListener(it) }
    }

    @Synchronized
    fun addWaypointActionListener(listener: WaypointActionListener) {
        if (actionListeners.containsKey(listener)) return
        val wrapper = object : WaypointActionListener {
            override fun onExecutionStart(actionId: Int) = deliverAction(listener, this) { it.onExecutionStart(actionId) }
            override fun onExecutionStart(actionGroup: Int, actionId: Int) =
                deliverAction(listener, this) { it.onExecutionStart(actionGroup, actionId) }
            override fun onExecutionFinish(actionId: Int, error: IDJIError?) =
                deliverAction(listener, this) { it.onExecutionFinish(actionId, error) }
            override fun onExecutionFinish(actionGroup: Int, actionId: Int, error: IDJIError?) =
                deliverAction(listener, this) { it.onExecutionFinish(actionGroup, actionId, error) }
        }
        actionListeners[listener] = wrapper
        manager.addWaypointActionListener(wrapper)
    }

    private fun deliverAction(listener: WaypointActionListener, wrapper: WaypointActionListener, delivery: (WaypointActionListener) -> Unit) =
        dispatchListener({ actionListeners[listener] === wrapper }) { delivery(listener) }

    @Synchronized
    fun removeWaypointActionListener(listener: WaypointActionListener) {
        actionListeners.remove(listener)?.let { manager.removeWaypointActionListener(it) }
    }

    @Synchronized
    fun removeAllMissionStateListener() {
        stateListeners.keys.toList().forEach { removeMissionStateListener(it) }
    }

    @Synchronized
    fun clearAllWaylineExecutingInfoListener() {
        executingListeners.keys.toList().forEach { removeWaylineExecutingInfoListener(it) }
    }

    @Synchronized
    fun clearAllWaypointActionListener() {
        actionListeners.keys.toList().forEach { removeWaypointActionListener(it) }
    }

    /** Invalidates pending operation callbacks and releases owned listeners without stopping the mission. */
    @Synchronized
    fun cleanup() {
        sessionGeneration.incrementAndGet()
        removeAllMissionStateListener()
        clearAllWaylineExecutingInfoListener()
        clearAllWaypointActionListener()
    }
}
