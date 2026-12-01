package dji.v5.ux.flight.waypoint

import androidx.lifecycle.MutableLiveData
import dji.sdk.keyvalue.key.DJIKey
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.sdk.keyvalue.value.common.Velocity3D
import dji.sdk.keyvalue.value.flightcontroller.FlightMode
import dji.v5.common.utils.RxUtil
import dji.v5.et.create
import dji.v5.et.get
import dji.v5.manager.KeyManager
import dji.v5.utils.common.LogUtils
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.disposables.Disposable
import kotlin.math.*

data class WaypointFlightMetrics(
    val head: Float = 0.0f,
    val height: Double = 0.0,
    val distance: Double = 0.0,
    val speed: Double = 0.0
)

data class WaypointFlightState(
    val longitude: Double = 0.0,
    val latitude: Double = 0.0,
    val metrics: WaypointFlightMetrics = WaypointFlightMetrics(),
    val homeLocation: LocationCoordinate2D = LocationCoordinate2D(0.0, 0.0)
) {
    val head: Float get() = metrics.head
    val height: Double get() = metrics.height
    val distance: Double get() = metrics.distance
    val speed: Double get() = metrics.speed
    val longtitude: Double get() = longitude
}

/** Owns telemetry key subscriptions independently of mission execution. */
class WaypointTelemetry {
    val flightControlState = MutableLiveData<WaypointFlightState>()
    var compassHeadKey: DJIKey<Double> = FlightControllerKey.KeyCompassHeading.create()
    var altitudeKey: DJIKey<Double> = FlightControllerKey.KeyAltitude.create()
    var flightSpeed: DJIKey<Velocity3D> = FlightControllerKey.KeyAircraftVelocity.create()
    var flightMode: DJIKey<FlightMode> = FlightControllerKey.KeyFlightMode.create()
    private var subscription: Disposable? = null

    @Synchronized
    fun listenFlightControlState(): Disposable {
        subscription?.takeUnless { it.isDisposed }?.let { return it }
        val listener = Flowable.combineLatest(
            RxUtil.addListener(KeyTools.createKey(FlightControllerKey.KeyHomeLocation), this),
            RxUtil.addListener(KeyTools.createKey(FlightControllerKey.KeyAircraftLocation), this)
        ) { home: LocationCoordinate2D, aircraft: LocationCoordinate2D -> home to aircraft }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ (home, aircraft) ->
                val velocity = flightSpeed.get(Velocity3D(0.0, 0.0, 0.0))
                flightControlState.value = WaypointFlightState(
                    aircraft.longitude, aircraft.latitude,
                    WaypointFlightMetrics(
                        compassHeadKey.get(0.0).toFloat(), altitudeKey.get(0.0),
                        calculateDistance(home.latitude, home.longitude, aircraft.latitude, aircraft.longitude),
                        sqrt(velocity.x * velocity.x + velocity.y * velocity.y)
                    ), home
                )
            }, { error -> LogUtils.e("WaypointTelemetry", "Telemetry subscription failed", error) })
        subscription = listener
        return listener
    }

    @Synchronized
    fun cancelListenFlightControlState() {
        subscription?.dispose()
        subscription = null
        KeyManager.getInstance().cancelListen(this)
    }

    fun getFlightMode(): FlightMode = flightMode.get(FlightMode.UNKNOWN)

    fun isLocationValid(latitude: Double, longitude: Double): Boolean =
        latitude > -90 && latitude < 90 && longitude > -180 && longitude < 180 && latitude != 0.0 && longitude != 0.0

    fun calculateDistance(latA: Double, lngA: Double, latB: Double, lngB: Double): Double {
        val radiansA = Math.toRadians(latA)
        val radiansB = Math.toRadians(latB)
        val cosine = cos(radiansA) * cos(radiansB) * cos(Math.toRadians(lngA - lngB)) + sin(radiansA) * sin(radiansB)
        return acos(cosine.coerceIn(-1.0, 1.0)) * 6371000.0
    }
}
