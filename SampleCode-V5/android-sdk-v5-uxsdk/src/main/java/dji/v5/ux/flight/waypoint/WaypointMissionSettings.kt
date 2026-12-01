package dji.v5.ux.flight.waypoint

import dji.sdk.wpmz.value.mission.WaylineExitOnRCLostAction
import dji.sdk.wpmz.value.mission.WaylineFinishedAction

data class WaypointMissionSettings(
    var globalSpeed: Double = 5.0,
    var finishAction: WaylineFinishedAction = WaylineFinishedAction.GO_HOME,
    var lostAction: WaylineExitOnRCLostAction = WaylineExitOnRCLostAction.GO_BACK
) {
    companion object {
        fun transStringToFinishAction(textStr: String): WaylineFinishedAction =
            WaylineFinishedAction.values().firstOrNull { it.name == textStr } ?: WaylineFinishedAction.UNKNOWN

        fun transStringToLostAction(textStr: String): WaylineExitOnRCLostAction =
            WaylineExitOnRCLostAction.values().firstOrNull { it.name == textStr } ?: WaylineExitOnRCLostAction.UNKNOWN

        fun transFinishActionToIndex(finishAction: WaylineFinishedAction): Int = finishAction.value()
    }
}
