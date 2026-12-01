package dji.v5.ux.flight.waypoint

import com.dji.wpmzsdk.common.utils.kml.model.WaypointActionType
import dji.sdk.wpmz.value.mission.*

data class WaypointActionInput(val type: WaypointActionType, val value: String = "")

data class WaypointHeadingInput(
    val mode: WaylineWaypointYawMode = WaylineWaypointYawMode.FOLLOW_WAYLINE,
    val angle: String = "5",
    val poiLatitude: String = "0",
    val poiLongitude: String = "0",
    val poiHeight: String = "0"
)

data class WaypointGimbalInput(
    val mode: WaylineWaypointGimbalHeadingMode = WaylineWaypointGimbalHeadingMode.find(0),
    val pitch: String = "5"
)

data class WaypointSettingsInput(
    val globalSpeed: String = "5.0",
    val finishAction: WaylineFinishedAction = WaylineFinishedAction.GO_HOME,
    val lostAction: WaylineExitOnRCLostAction = WaylineExitOnRCLostAction.GO_BACK
)

data class WaypointPositionInput(
    val index: Int,
    val latitude: Double,
    val longitude: Double,
    val height: String = "50",
    val speed: String = "5"
)

data class WaypointFormInput(
    val position: WaypointPositionInput,
    val heading: WaypointHeadingInput = WaypointHeadingInput(),
    val gimbal: WaypointGimbalInput = WaypointGimbalInput(),
    val settings: WaypointSettingsInput = WaypointSettingsInput(),
    val actions: List<WaypointActionInput> = listOf(WaypointActionInput(WaypointActionType.START_TAKE_PHOTO))
)
