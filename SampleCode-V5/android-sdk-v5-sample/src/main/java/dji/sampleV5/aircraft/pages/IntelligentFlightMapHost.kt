package dji.sampleV5.aircraft.pages

import dji.sampleV5.aircraft.R
import dji.sdk.keyvalue.value.common.LocationCoordinate3D
import dji.v5.utils.common.AndUtil
import dji.v5.ux.map.MapWidget
import dji.v5.ux.mapkit.core.models.DJIBitmapDescriptorFactory
import dji.v5.ux.mapkit.core.models.DJILatLng
import dji.v5.ux.mapkit.core.models.annotations.DJICircle
import dji.v5.ux.mapkit.core.models.annotations.DJICircleOptions
import dji.v5.ux.mapkit.core.models.annotations.DJIMarkerOptions

/** Map decorations belong to a view, never to the shared flight model. */
internal class IntelligentFlightMapHost(private val mapWidget: MapWidget) {
    private var poiCircleMarker: DJICircle? = null
    private var poiCircleStrokeMarker: DJICircle? = null
    private val normalIcon = DJIBitmapDescriptorFactory.fromResource(R.mipmap.ic_pin_map_v2)

    fun showWaypoint(position: DJILatLng) {
        mapWidget.map?.addMarker(DJIMarkerOptions().position(position).draggable(false).anchor(0.5f, 0.5f).icon(normalIcon))
    }

    fun updatePOICircleLocation(location: LocationCoordinate3D, radius: Double) {
        val position = DJILatLng(location.latitude, location.longitude)
        if (!position.isAvailable) return
        if (poiCircleStrokeMarker == null) {
            poiCircleStrokeMarker = mapWidget.map?.addSingleCircle(
                DJICircleOptions().center(position).radius(radius)
                    .strokeWidth(AndUtil.getDimension(dji.v5.ux.R.dimen.uxsdk_2_dp) + AndUtil.getDimension(dji.v5.ux.R.dimen.uxsdk_1_dp))
                    .strokeColor(AndUtil.getResColor(R.color.black_half))
            )
        }
        if (poiCircleMarker == null) {
            poiCircleMarker = mapWidget.map?.addSingleCircle(
                DJICircleOptions().center(position).radius(radius)
                    .strokeWidth(AndUtil.getDimension(dji.v5.ux.R.dimen.uxsdk_2_dp))
                    .strokeColor(AndUtil.getResColor(dji.v5.ux.R.color.uxsdk_green_in_dark))
            )
        }
        poiCircleMarker?.setCircle(position, radius)
        poiCircleMarker?.setVisible(true)
        poiCircleStrokeMarker?.setCircle(position, radius)
        poiCircleStrokeMarker?.setVisible(true)
    }

    fun clearPoiInfo() {
        poiCircleMarker?.isVisible = false
        poiCircleStrokeMarker?.isVisible = false
    }
}
