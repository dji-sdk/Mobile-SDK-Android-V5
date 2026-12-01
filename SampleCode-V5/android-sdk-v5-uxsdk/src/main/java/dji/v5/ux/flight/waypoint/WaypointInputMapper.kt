package dji.v5.ux.flight.waypoint

import com.dji.wpmzsdk.common.utils.kml.model.WaypointActionType
import dji.sdk.wpmz.value.mission.*
import dji.v5.manager.aircraft.waypoint3.model.BreakPointInfo
import dji.v5.manager.aircraft.waypoint3.model.RecoverActionType

/** Validates form strings before constructing SDK objects. Invalid input throws IllegalArgumentException. */
object WaypointInputMapper {
    fun number(text: String, field: String): Double {
        val number = text.trim().toDoubleOrNull()
        require(number != null && number.isFinite()) { "$field must be a finite number" }
        return number
    }

    fun map(input: WaypointFormInput): WaypointDraft {
        val position = input.position
        require(position.index >= 0) { "Waypoint index must be non-negative" }
        require(position.latitude.isFinite() && position.latitude in -90.0..90.0) { "Invalid latitude" }
        require(position.longitude.isFinite() && position.longitude in -180.0..180.0) { "Invalid longitude" }
        val waypoint = WaylineWaypoint().apply {
            waypointIndex = position.index
            location = WaylineLocationCoordinate2D(position.latitude, position.longitude)
            height = number(position.height, "Height")
            ellipsoidHeight = height
            speed = number(position.speed, "Speed").also { require(it > 0) { "Speed must be positive" } }
            useGlobalTurnParam = true
            gimbalPitchAngle = number(input.gimbal.pitch, "Gimbal pitch")
            yawParam = createHeading(input.heading)
            useGlobalYawParam = false
            isWaylineWaypointYawParamSet = true
            gimbalHeadingParam = WaylineWaypointGimbalHeadingParam().apply {
                headingMode = input.gimbal.mode
                pitchAngle = gimbalPitchAngle
            }
            isWaylineWaypointGimbalHeadingParamSet = true
        }
        mapSettings(input.settings)
        return WaypointDraft().apply {
            waylineWaypoint = waypoint
            actionInfos = input.actions.map { createAction(it) }
        }
    }

    fun mapSettings(input: WaypointSettingsInput): WaypointMissionSettings = WaypointMissionSettings(
        number(input.globalSpeed, "Global speed").also { require(it > 0) { "Global speed must be positive" } },
        input.finishAction,
        input.lostAction
    )

    private fun createHeading(input: WaypointHeadingInput): WaylineWaypointYawParam {
        val latitude = number(input.poiLatitude, "POI latitude")
        val longitude = number(input.poiLongitude, "POI longitude")
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Invalid POI coordinates" }
        return WaylineWaypointYawParam().apply {
            enableYawAngle = input.mode == WaylineWaypointYawMode.SMOOTH_TRANSITION
            yawAngle = number(input.angle, "Heading angle")
            yawMode = input.mode
            yawPathMode = WaylineWaypointYawPathMode.FOLLOW_BAD_ARC
            poiLocation = WaylineLocationCoordinate3D(latitude, longitude, number(input.poiHeight, "POI height"))
        }
    }

    private fun createAction(input: WaypointActionInput): WaylineActionInfo {
        require(input.type != WaypointActionType.ROTATE_AIRCRAFT) { "ROTATE_AIRCRAFT is not supported" }
        val needsValue = input.type == WaypointActionType.STAY || input.type == WaypointActionType.CAMERA_ZOOM
        val actionValue = if (needsValue) {
            requireNotNull(input.value.trim().toIntOrNull()) { "Action value must be an integer" }.also {
                require(if (input.type == WaypointActionType.STAY) it >= 0 else it > 0) { "Invalid action value" }
            }
        } else 0
        return WaypointTemplateBuilder.createActionInfo(input.type, actionValue)
    }

    fun breakPoint(index: String, progress: String, recoverAction: RecoverActionType): BreakPointInfo {
        val waypointIndex = requireNotNull(index.trim().toIntOrNull()) { "Breakpoint index must be an integer" }
        require(waypointIndex >= 0) { "Breakpoint index must be non-negative" }
        val segmentProgress = number(progress, "Breakpoint progress")
        require(segmentProgress in 0.0..1.0) { "Breakpoint progress must be between 0 and 1" }
        return BreakPointInfo(0, waypointIndex, segmentProgress, null, recoverAction)
    }
}
