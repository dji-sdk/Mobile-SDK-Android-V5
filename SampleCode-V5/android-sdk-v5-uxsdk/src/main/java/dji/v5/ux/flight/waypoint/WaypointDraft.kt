package dji.v5.ux.flight.waypoint

import dji.sdk.wpmz.value.mission.WaylineActionInfo
import dji.sdk.wpmz.value.mission.WaylineWaypoint

/** A template waypoint and its ordered reach-point actions. */
open class WaypointDraft {
    var waylineWaypoint: WaylineWaypoint = WaylineWaypoint()
    var actionInfos: List<WaylineActionInfo> = emptyList()
}
