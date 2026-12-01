package dji.sampleV5.aircraft.models

import android.R
import android.content.Context
import android.widget.ArrayAdapter
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import dji.sampleV5.aircraft.data.FlightControlState
import dji.sampleV5.aircraft.data.MissionUploadStateInfo
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import dji.v5.common.callback.CommonCallbacks
import dji.v5.manager.aircraft.waypoint3.WaylineExecutingInfoListener
import dji.v5.manager.aircraft.waypoint3.WaypointActionListener
import dji.v5.manager.aircraft.waypoint3.WaypointMissionExecuteStateListener
import dji.v5.manager.aircraft.waypoint3.model.BreakPointInfo
import dji.v5.manager.areacode.AreaCode
import dji.v5.manager.areacode.AreaCodeManager
import dji.v5.utils.common.ContextUtil
import dji.v5.utils.common.DjiSharedPreferencesManager
import dji.v5.ux.flight.waypoint.WaypointMissionModel

/** Sample compatibility facade. Map preferences/adapters remain Sample-owned UI concerns. */
class WayPointV3VM : DJIViewModel() {
    val missionModel = WaypointMissionModel()
    private val uploadStateMediator = MediatorLiveData<MissionUploadStateInfo>().apply {
        addSource(missionModel.missionUploadState) { upload ->
            value = upload?.let { MissionUploadStateInfo(it.tips, it.updateProgress, it.error) }
        }
    }
    private val flightStateMediator = MediatorLiveData<FlightControlState>().apply {
        addSource(missionModel.flightControlState) { aircraft ->
            value = aircraft?.let {
                FlightControlState(it.longitude, it.latitude, it.head, it.height, it.distance, it.speed, it.homeLocation)
            }
        }
    }
    val missionUploadState: MutableLiveData<MissionUploadStateInfo> = uploadStateMediator
    val flightControlState: MutableLiveData<FlightControlState> = flightStateMediator
    val files get() = missionModel.files
    val RadToDeg = 57.295779513082321
    var compassHeadKey
        get() = missionModel.telemetry.compassHeadKey
        set(value) { missionModel.telemetry.compassHeadKey = value }
    var altitudeKey
        get() = missionModel.telemetry.altitudeKey
        set(value) { missionModel.telemetry.altitudeKey = value }
    var flightSpeed
        get() = missionModel.telemetry.flightSpeed
        set(value) { missionModel.telemetry.flightSpeed = value }
    var flightMode
        get() = missionModel.telemetry.flightMode
        set(value) { missionModel.telemetry.flightMode = value }

    fun pushKMZFileToAircraft(missionPath: String) = missionModel.pushKMZFileToAircraft(missionPath)
    fun startMission(missionId: String, callback: CommonCallbacks.CompletionCallback) =
        missionModel.gateway.startMission(missionId, callback)
    fun startMission(missionId: String, waylineIDs: List<Int>, callback: CommonCallbacks.CompletionCallback) =
        missionModel.gateway.startMission(missionId, waylineIDs, callback)
    fun startMission(missionId: String, breakPointInfo: BreakPointInfo, callback: CommonCallbacks.CompletionCallback) =
        missionModel.gateway.startMission(missionId, breakPointInfo, callback)
    fun pauseMission(callback: CommonCallbacks.CompletionCallback) = missionModel.gateway.pauseMission(callback)
    fun resumeMission(callback: CommonCallbacks.CompletionCallback) = missionModel.gateway.resumeMission(callback)
    fun resumeMission(breakPointInfo: BreakPointInfo, callback: CommonCallbacks.CompletionCallback) =
        missionModel.gateway.resumeMission(breakPointInfo, callback)
    fun stopMission(missionID: String, callback: CommonCallbacks.CompletionCallback) =
        missionModel.gateway.stopMission(missionID, callback)
    fun queryBreakPointInfoFromAircraft(missionId: String, callback: CommonCallbacks.CompletionCallbackWithParam<BreakPointInfo>) =
        missionModel.gateway.queryBreakPointInfoFromAircraft(missionId, callback)
    fun addMissionStateListener(listener: WaypointMissionExecuteStateListener) = missionModel.gateway.addMissionStateListener(listener)
    fun removeMissionStateListener(listener: WaypointMissionExecuteStateListener) = missionModel.gateway.removeMissionStateListener(listener)
    fun removeAllMissionStateListener() = missionModel.gateway.removeAllMissionStateListener()
    fun addWaylineExecutingInfoListener(listener: WaylineExecutingInfoListener) = missionModel.gateway.addWaylineExecutingInfoListener(listener)
    fun removeWaylineExecutingInfoListener(listener: WaylineExecutingInfoListener) = missionModel.gateway.removeWaylineExecutingInfoListener(listener)
    fun clearAllWaylineExecutingInfoListener() = missionModel.gateway.clearAllWaylineExecutingInfoListener()
    fun addWaypointActionListener(listener: WaypointActionListener) = missionModel.gateway.addWaypointActionListener(listener)
    fun removeWaypointActionListener(listener: WaypointActionListener) = missionModel.gateway.removeWaypointActionListener(listener)
    fun clearAllWaypointActionListener() = missionModel.gateway.clearAllWaypointActionListener()
    fun listenFlightControlState() = missionModel.telemetry.listenFlightControlState()
    fun cancelListenFlightControlState() = missionModel.telemetry.cancelListenFlightControlState()
    fun getAvailableWaylineIDs(missionPath: String) = missionModel.gateway.getAvailableWaylineIDs(missionPath)
    fun isLocationValid(latitude: Double, longitude: Double) = missionModel.telemetry.isLocationValid(latitude, longitude)
    fun calculateDistance(latA: Double, lngA: Double, latB: Double, lngB: Double) =
        missionModel.telemetry.calculateDistance(latA, lngA, latB, lngB)
    fun getFlightMode() = missionModel.telemetry.getFlightMode()

    override fun onCleared() {
        uploadStateMediator.removeSource(missionModel.missionUploadState)
        flightStateMediator.removeSource(missionModel.flightControlState)
        missionModel.cleanup()
        super.onCleared()
    }

    fun isInMainlandChina() = AreaCodeManager.getInstance().areaCode.areaCodeEnum == AreaCode.CHINA
    fun isMacau() = AreaCodeManager.getInstance().areaCode.areaCodeEnum == AreaCode.MACAU
    fun isHongKong() = AreaCodeManager.getInstance().areaCode.areaCodeEnum == AreaCode.HONG_KONG
    fun getMapType(context: Context?) = DjiSharedPreferencesManager.getInt(context, "map_selection", 0)
    fun saveMapType(context: Context?, pos: Int) {
        DjiSharedPreferencesManager.putInt(context, "map_selection", pos)
    }

    fun getMapSpinnerAdapter(): ArrayAdapter<String> = ArrayAdapter(
        ContextUtil.getContext(), R.layout.simple_spinner_dropdown_item,
        ContextUtil.getContext().resources.getStringArray(
            if (isGoogleMapsSupported()) dji.sampleV5.aircraft.R.array.maps_array_all else dji.sampleV5.aircraft.R.array.maps_array
        )
    )

    fun isGoogleMapsSupported(): Boolean = GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(ContextUtil.getContext()) == ConnectionResult.SUCCESS
}
