package dji.sampleV5.aircraft.models

import dji.sdk.wpmz.value.mission.WaylineExitOnRCLostAction
import dji.sdk.wpmz.value.mission.WaylineFinishedAction
import dji.v5.ux.flight.waypoint.WaypointMissionSettings

/** Original Sample JVM contract; converts settings at the shared business boundary. */
data class MissionGlobalModel(
    var globalSpeed: Double = 5.0,
    var finishAction: WaylineFinishedAction = WaylineFinishedAction.GO_HOME,
    var lostAction: WaylineExitOnRCLostAction = WaylineExitOnRCLostAction.GO_BACK
) {
    fun toSharedSettings(): WaypointMissionSettings = WaypointMissionSettings(globalSpeed, finishAction, lostAction)

    companion object {
        fun transStringToFinishAction(textStr: String): WaylineFinishedAction =
            WaypointMissionSettings.transStringToFinishAction(textStr)

        fun transStringToLostAction(textStr: String): WaylineExitOnRCLostAction =
            WaypointMissionSettings.transStringToLostAction(textStr)

        fun transFinishActionToIndex(finishAction: WaylineFinishedAction): Int =
            WaypointMissionSettings.transFinishActionToIndex(finishAction)
    }
}
