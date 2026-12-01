package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.appcompat.content.res.AppCompatResources
import com.dji.open.pilot.plugin.R
import dji.sdk.keyvalue.value.common.LocationCoordinate3D
import dji.v5.ux.map.MapWidget
import dji.v5.ux.mapkit.core.models.DJIBitmapDescriptorFactory
import dji.v5.ux.mapkit.core.models.DJILatLng
import dji.v5.ux.mapkit.core.models.annotations.DJICircle
import dji.v5.ux.mapkit.core.models.annotations.DJICircleOptions
import dji.v5.ux.mapkit.core.models.annotations.DJIMarker
import dji.v5.ux.mapkit.core.models.annotations.DJIMarkerOptions
import kotlin.math.abs

/** All handles here belong to this page, including the map-click listener. */
internal class IntelligentFlightMapHost(private val widget: MapWidget) {
    val pinPoints = mutableListOf<DJILatLng>()
    private val markers = mutableListOf<DJIMarker>()
    private var poiCircle: DJICircle? = null
    private var poiStroke: DJICircle? = null
    private var lastLocation: LocationCoordinate3D? = null
    private var lastRadius = Double.NaN
    private val icon by lazy {
        val drawable = requireNotNull(AppCompatResources.getDrawable(widget.context, R.drawable.if_map_pin))
        val bitmap = Bitmap.createBitmap(drawable.intrinsicWidth, drawable.intrinsicHeight, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, bitmap.width, bitmap.height)
        drawable.draw(Canvas(bitmap))
        DJIBitmapDescriptorFactory.fromBitmap(bitmap)
    }

    fun addPoint(position: DJILatLng) {
        if (!position.isAvailable) return
        val point = DJILatLng(position.latitude, position.longitude, position.altitude)
        pinPoints.add(point)
        widget.map?.addMarker(DJIMarkerOptions().position(point).draggable(false)
            .anchor(0.5f, 0.5f).icon(icon))?.let(markers::add)
    }

    fun restorePoints(points: List<DJILatLng>) = points.forEach(::addPoint)

    fun updatePoi(location: LocationCoordinate3D?, radius: Double, isRunning: Boolean) {
        if (!isRunning || location == null) {
            hidePoi()
            return
        }
        val position = DJILatLng(location.latitude, location.longitude)
        if (!position.isAvailable || !radius.isFinite() || radius < 0) {
            hidePoi()
            return
        }
        val density = widget.resources.displayMetrics.density
        if (poiStroke == null) {
            poiStroke = widget.map?.addSingleCircle(DJICircleOptions().center(position).radius(radius)
                .strokeWidth(3f * density).strokeColor(Color.argb(128, 0, 0, 0)))
        }
        if (poiCircle == null) {
            poiCircle = widget.map?.addSingleCircle(DJICircleOptions().center(position).radius(radius)
                .strokeWidth(2f * density).strokeColor(widget.resources.getColor(dji.v5.ux.R.color.uxsdk_green_in_dark, null)))
        }
        val previous = lastLocation
        if (previous == null || previous.latitude != location.latitude || previous.longitude != location.longitude ||
            !lastRadius.isFinite() || abs(lastRadius - radius) > 0.1) {
            poiStroke?.setCircle(position, radius)
            poiCircle?.setCircle(position, radius)
            lastLocation = LocationCoordinate3D(location.latitude, location.longitude, location.altitude)
            lastRadius = radius
        }
        poiStroke?.setVisible(true)
        poiCircle?.setVisible(true)
    }

    fun hidePoi() {
        poiStroke?.setVisible(false)
        poiCircle?.setVisible(false)
    }

    fun destroy() {
        markers.forEach { it.remove() }
        markers.clear()
        pinPoints.clear()
        poiStroke?.remove()
        poiCircle?.remove()
        poiStroke = null
        poiCircle = null
    }
}
