package com.dji.open.pilot.plugin.sampleitem.waypoint

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import dji.v5.ux.map.MapWidget
import dji.v5.ux.mapkit.core.camera.DJICameraUpdateFactory
import dji.v5.ux.mapkit.core.models.DJIBitmapDescriptorFactory
import dji.v5.ux.mapkit.core.models.DJILatLng
import dji.v5.ux.mapkit.core.models.annotations.*

/** Removes only this page's overlays, never MapWidget aircraft/home overlays. */
internal class WaypointMapRenderer(private val widget: MapWidget) {
    private val draftMarkers = mutableListOf<DJIMarker>()
    private val previewMarkers = mutableListOf<DJIMarker>()
    private val draftLines = mutableListOf<DJIPolyline>()
    private val previewLines = mutableListOf<DJIPolyline>()
    private var poiMarker: DJIMarker? = null
    private var isDestroyed = false

    fun drafts(points: List<WaypointMapPoint>, poi: WaypointPoi) {
        if (isDestroyed) return
        clear(draftMarkers, draftLines)
        points.forEach { marker(it)?.let(draftMarkers::add) }
        poiMarker?.remove()
        poiMarker = if (poi.isSet) marker(WaypointMapPoint(poi.latitude, poi.longitude, "POI")) else null
    }

    fun preview(preview: WaypointPreview) {
        if (isDestroyed) return
        clear(previewMarkers, previewLines)
        preview.lines.forEach { points ->
            points.forEach { marker(it)?.let(previewMarkers::add) }
            line(points, Color.GREEN)?.let(previewLines::add)
        }
    }

    fun locate(latitude: Double, longitude: Double) {
        if (!isDestroyed) widget.map?.moveCamera(DJICameraUpdateFactory.CameraPositionUpdate(DJILatLng(latitude, longitude), 17f, 0f, 0f))
    }

    private fun marker(point: WaypointMapPoint): DJIMarker? {
        val bitmap = Bitmap.createBitmap(80, 64, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val canvas = Canvas(bitmap)
        canvas.drawCircle(40f, 32f, 28f, paint)
        paint.color = Color.BLUE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        canvas.drawCircle(40f, 32f, 28f, paint)
        paint.style = Paint.Style.FILL
        paint.textSize = 24f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(point.label, 40f, 38f, paint)
        return widget.map?.addMarker(DJIMarkerOptions().position(DJILatLng(point.latitude, point.longitude))
            .title(point.label).icon(DJIBitmapDescriptorFactory.fromBitmap(bitmap)))
    }

    private fun line(points: List<WaypointMapPoint>, color: Int): DJIPolyline? = if (points.size < 2) null else
        widget.map?.addPolyline(DJIPolylineOptions().width(5f).color(color).addAll(points.map { DJILatLng(it.latitude, it.longitude) }))

    private fun clear(markers: MutableList<DJIMarker>, lines: MutableList<DJIPolyline>) {
        markers.forEach { it.remove() }
        markers.clear()
        lines.forEach { it.remove() }
        lines.clear()
    }

    fun destroy() {
        isDestroyed = true
        clear(draftMarkers, draftLines)
        clear(previewMarkers, previewLines)
        poiMarker?.remove()
        poiMarker = null
    }
}
