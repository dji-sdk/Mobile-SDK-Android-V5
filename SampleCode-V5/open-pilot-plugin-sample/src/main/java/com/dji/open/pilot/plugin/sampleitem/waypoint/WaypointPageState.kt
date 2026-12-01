package com.dji.open.pilot.plugin.sampleitem.waypoint

import android.content.Context
import androidx.annotation.StringRes
import java.io.File

data class WaypointMessage(@StringRes val resource: Int, val arguments: List<Any> = emptyList()) {
    fun render(context: Context): String = context.getString(resource, *arguments.toTypedArray())
}

data class WaypointFileSnapshot(val file: File, val revision: Long)
data class WaypointTextDocument(val snapshot: WaypointFileSnapshot, val content: String)
data class WaypointPoi(val latitude: Double = 0.0, val longitude: Double = 0.0, val height: Double = 0.0, val isSet: Boolean = false)
data class WaypointMapPoint(val latitude: Double, val longitude: Double, val label: String)
data class WaypointPreview(val lines: List<List<WaypointMapPoint>> = emptyList(), val ids: List<Int> = emptyList(), val hasSpecialActions: Boolean = false)
enum class WaypointTask { START, PAUSE, RESUME, STOP, RESUME_WITH_BP }
enum class WaypointTapMode { NONE, WAYPOINT, POI }
