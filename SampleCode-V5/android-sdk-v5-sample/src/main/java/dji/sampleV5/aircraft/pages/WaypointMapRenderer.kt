package dji.sampleV5.aircraft.pages

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import dji.sampleV5.aircraft.R
import dji.sdk.wpmz.value.mission.WaylineExecuteWaypoint
import dji.v5.utils.common.AndUtil
import dji.v5.ux.map.MapWidget
import dji.v5.ux.mapkit.core.models.DJIBitmapDescriptor
import dji.v5.ux.mapkit.core.models.DJIBitmapDescriptorFactory
import dji.v5.ux.mapkit.core.models.DJILatLng
import dji.v5.ux.mapkit.core.models.annotations.DJIMarker
import dji.v5.ux.mapkit.core.models.annotations.DJIMarkerOptions
import dji.v5.ux.mapkit.core.models.annotations.DJIPolylineOptions

/** Sample map styling and overlays; contains no mission construction or parsing. */
internal class WaypointMapRenderer(private val activity: FragmentActivity, private val mapWidget: MapWidget) {
    private val draftMarkers = mutableListOf<DJIMarker>()

    fun markWaypoint(location: DJILatLng, index: Int): DJIMarker? = addMarker(location, index.toString())
    fun markPoiWaypoint(location: DJILatLng): DJIMarker? = addMarker(location, "POI")

    fun markDraft(location: DJILatLng, index: Int) {
        markWaypoint(location, index)?.let { draftMarkers.add(it) }
    }

    fun markDraftPoi(location: DJILatLng) {
        markPoiWaypoint(location)?.let { draftMarkers.add(it) }
    }

    private fun addMarker(location: DJILatLng, title: String): DJIMarker? {
        val options = DJIMarkerOptions().apply {
            position(location)
            icon(getMarkerRes(title, 0f))
            title(title)
            isInfoWindowEnable = true
        }
        return mapWidget.map?.addMarker(options)
    }

    fun markLine(waypoints: List<WaylineExecuteWaypoint>) {
        val options = DJIPolylineOptions().apply {
            width(5f)
            color(Color.GREEN)
            addAll(waypoints.map { DJILatLng(it.location.latitude, it.location.longitude) })
        }
        mapWidget.map?.addPolyline(options)
    }

    @SuppressLint("InflateParams")
    fun getMarkerBitmap(index: String, rotation: Float): Bitmap? {
        val marker = LayoutInflater.from(activity).inflate(R.layout.waypoint_marker_style_layout, null)
        marker.findViewById<TextView>(R.id.image_text).apply {
            text = index
            setTextColor(AndUtil.getResColor(R.color.blue))
            textSize = AndUtil.getDimension(R.dimen.mission_waypoint_index_text_large_size)
        }
        marker.findViewById<ImageView>(R.id.image_content).apply {
            setImageResource(R.mipmap.mission_edit_waypoint_normal)
            this.rotation = rotation
        }
        marker.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        marker.layout(0, 0, marker.measuredWidth, marker.measuredHeight)
        marker.isDrawingCacheEnabled = true
        return marker.getDrawingCache(true)
    }

    private fun getMarkerRes(index: String, rotation: Float): DJIBitmapDescriptor? =
        DJIBitmapDescriptorFactory.fromBitmap(getMarkerBitmap(index, rotation))

    fun clearDrafts() {
        draftMarkers.forEach { it.remove() }
        draftMarkers.clear()
    }
}
