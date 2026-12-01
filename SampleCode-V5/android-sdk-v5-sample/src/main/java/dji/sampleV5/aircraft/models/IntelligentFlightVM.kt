package dji.sampleV5.aircraft.models

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import dji.sampleV5.aircraft.data.DJIToastResult
import dji.sdk.keyvalue.value.common.DoubleRect
import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.sdk.keyvalue.value.flightcontroller.FlyToMode
import dji.v5.common.error.IDJIError
import dji.v5.manager.intelligent.AutoSensingInfo
import dji.v5.manager.intelligent.AutoSensingTarget
import dji.v5.manager.intelligent.IntelligentFlightInfo
import dji.v5.manager.intelligent.IntelligentModel
import dji.v5.manager.intelligent.flyto.FlyToInfo
import dji.v5.manager.intelligent.flyto.FlyToTarget
import dji.v5.manager.intelligent.poi.POICapability
import dji.v5.manager.intelligent.poi.POIInfo
import dji.v5.manager.intelligent.poi.POITarget
import dji.v5.manager.intelligent.smarttrack.SmartTrackInfo
import dji.v5.manager.intelligent.smarttrack.SmartTrackTarget
import dji.v5.manager.intelligent.spotlight.SpotLightInfo
import dji.v5.manager.intelligent.spotlight.SpotLightTarget
import dji.v5.ux.flight.intelligent.IntelligentFlightModel
import dji.v5.ux.flight.intelligent.IntelligentFlightOperationResult

/** Sample compatibility facade. SDK parameter construction and listener ownership live in UXSDK. */
class IntelligentFlightVM : DJIViewModel() {
    private val model = IntelligentFlightModel(onOperationResult = ::publishToast)
    private val mirrorSubscriptions = mutableListOf<MirrorSubscription<*>>()

    val aircraftHeight: MutableLiveData<Double> = mirror(model.aircraftHeight)
    val aircraftLocation: MutableLiveData<LocationCoordinate2D> = mirror(model.aircraftLocation)
    val intelligentFlightInfo: MutableLiveData<IntelligentFlightInfo> = mirror(model.intelligentFlightInfo)
    val autoSensingInfo: MutableLiveData<AutoSensingInfo> = mirror(model.autoSensingInfo)
    val intelligentModels: MutableLiveData<List<IntelligentModel>> = mirror(model.intelligentModels)
    val runningModelIndex: MutableLiveData<Int> = mirror(model.runningModelIndex)
    val poiInfo: MutableLiveData<POIInfo> = mirror(model.poiInfo)
    val poiTarget: MutableLiveData<POITarget> = mirror(model.poiTarget)
    val flyToInfo: MutableLiveData<FlyToInfo> = mirror(model.flyToInfo)
    val flyToTarget: MutableLiveData<FlyToTarget> = mirror(model.flyToTarget)
    val spotLightInfo: MutableLiveData<SpotLightInfo> = mirror(model.spotLightInfo)
    val spotLightTarget: MutableLiveData<SpotLightTarget> = mirror(model.spotLightTarget)
    val smartTrackInfo: MutableLiveData<SmartTrackInfo> = mirror(model.smartTrackInfo)
    val smartTrackTarget: MutableLiveData<SmartTrackTarget> = mirror(model.smartTrackTarget)
    val trackingTarget: MutableLiveData<AutoSensingTarget> = mirror(model.trackingTarget)
    val intelligentFlightError: MutableLiveData<IDJIError> = mirror(model.intelligentFlightError)
    val poiCapability: MutableLiveData<POICapability> = mirror(model.poiCapability)

    // Keep .value current even when the Sample has no observer for a target/state field.
    private fun <T> mirror(source: LiveData<T>): MutableLiveData<T> {
        val destination = MutableLiveData<T>()
        val observer = Observer<T> { destination.value = it }
        mirrorSubscriptions.add(MirrorSubscription(source, observer))
        source.observeForever(observer)
        return destination
    }

    private class MirrorSubscription<T>(private val source: LiveData<T>, private val observer: Observer<T>) {
        fun remove() {
            source.removeObserver(observer)
        }
    }

    private fun publishToast(operationResult: IntelligentFlightOperationResult) {
        val toast = if (operationResult.isSuccess) {
            DJIToastResult.success(operationResult.successLabel)
        } else {
            DJIToastResult.failed("${operationResult.operationLabel},${operationResult.error}")
        }
        toastResult?.postValue(toast)
    }

    fun initListener() = model.initListener()
    fun cleanListener() = model.cleanListener()
    fun startAutoSensing() = model.autoSensing.startAutoSensing()
    fun stopAutoSensing() = model.autoSensing.stopAutoSensing()
    fun selectIntelligentModel(model: Int) = this.model.autoSensing.selectIntelligentModel(model)
    fun startPOIMission(target: POITarget) = model.poi.startPOIMission(target)
    fun stopPOIMission() = model.poi.stopPOIMission()
    fun updatePOIMissionTarget(target: POITarget) = model.poi.updatePOIMissionTarget(target)
    fun updatePOICircleSpeed(speed: Double) = model.poi.updatePOICircleSpeed(speed)
    fun lockCircularVelocity(lock: Boolean) = model.poi.lockCircularVelocity(lock)
    fun lockGimbalPitch(lock: Boolean) = model.poi.lockGimbalPitch(lock)
    fun startFlyTo(target: FlyToTarget) = model.flyTo.startFlyTo(target)
    fun stopFlyTo() = model.flyTo.stopFlyTo()
    fun updateFlyToTarget(target: FlyToTarget) = model.flyTo.updateFlyToTarget(target)
    fun setFlyToMode(mode: FlyToMode) = model.flyTo.setFlyToMode(mode)
    fun setFlyToHeight(height: Int) = model.flyTo.setFlyToHeight(height)
    fun enterSpotLightMode() = model.spotlight.enterSpotLightMode()
    fun exitSpotLightMode() = model.spotlight.exitSpotLightMode()
    fun startSpotlight() = model.spotlight.startSpotlight()
    fun selectAutoTarget(index: Int) = model.spotlight.selectAutoTarget(index)
    fun selectManualTarget(bound: DoubleRect) = model.spotlight.selectManualTarget(bound)
    fun confirmTarget() = model.spotlight.confirmTarget()
    fun stopSpotlight() = model.spotlight.stopSpotlight()
    fun startSmartTrack() = model.smartTrack.startSmartTrack()
    fun stopSmartTrack() = model.smartTrack.stopSmartTrack()
    fun selectTrackingTarget(index: Int) = model.smartTrack.selectTrackingTarget(index)

    override fun onCleared() {
        model.cleanListener()
        mirrorSubscriptions.forEach { it.remove() }
        mirrorSubscriptions.clear()
        super.onCleared()
    }
}
