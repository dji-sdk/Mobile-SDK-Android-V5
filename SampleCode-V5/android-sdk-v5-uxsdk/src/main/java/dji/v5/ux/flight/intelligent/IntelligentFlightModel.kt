package dji.v5.ux.flight.intelligent

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.v5.common.error.IDJIError
import dji.v5.et.create
import dji.v5.et.listen
import dji.v5.manager.KeyManager
import dji.v5.manager.interfaces.IIntelligentFlightManager
import dji.v5.manager.intelligent.AutoSensingInfo
import dji.v5.manager.intelligent.AutoSensingInfoListener
import dji.v5.manager.intelligent.AutoSensingTarget
import dji.v5.manager.intelligent.IMissionCapabilityListener
import dji.v5.manager.intelligent.IMissionInfoListener
import dji.v5.manager.intelligent.IntelligentFlightInfo
import dji.v5.manager.intelligent.IntelligentFlightInfoListener
import dji.v5.manager.intelligent.IntelligentFlightManager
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

/** Owns only this consumer's telemetry subscriptions. Default construction uses unified SDK/Key routing.
 * Call initListener/cleanListener with the host lifecycle. Controllers and per-operation completions
 * remain usable after cleanListener; no mission is stopped and no global SDK manager is destroyed.
 * Each setup has fresh listener identities, so queued updates from a previous setup cannot leak in.
 */
class IntelligentFlightModel @JvmOverloads constructor(
    private val manager: IIntelligentFlightManager = IntelligentFlightManager.getInstance(),
    onOperationResult: ((IntelligentFlightOperationResult) -> Unit)? = null
) {
    val operations = IntelligentFlightOperations(onOperationResult)
    val autoSensing = AutoSensingController(manager, operations)
    val poi = POIController(manager.poiMissionManager, operations)
    val flyTo = FlyToController(manager.flyToMissionManager, operations)
    val spotlight = SpotlightController(manager.spotLightManager, operations)
    val smartTrack = SmartTrackController(manager.smartTrackMissionManager, operations)

    private val mutableAircraftHeight = MutableLiveData<Double>()
    val aircraftHeight: LiveData<Double> = mutableAircraftHeight
    private val mutableAircraftLocation = MutableLiveData<LocationCoordinate2D>()
    val aircraftLocation: LiveData<LocationCoordinate2D> = mutableAircraftLocation
    private val mutableFlightInfo = MutableLiveData<IntelligentFlightInfo>()
    val intelligentFlightInfo: LiveData<IntelligentFlightInfo> = mutableFlightInfo
    private val mutableFlightError = MutableLiveData<IDJIError>()
    val intelligentFlightError: LiveData<IDJIError> = mutableFlightError
    private val mutableAutoSensingInfo = MutableLiveData<AutoSensingInfo>()
    val autoSensingInfo: LiveData<AutoSensingInfo> = mutableAutoSensingInfo
    private val mutableTrackingTarget = MutableLiveData<AutoSensingTarget>()
    val trackingTarget: LiveData<AutoSensingTarget> = mutableTrackingTarget
    private val mutableModels = MutableLiveData<List<IntelligentModel>>()
    val intelligentModels: LiveData<List<IntelligentModel>> = mutableModels
    private val mutableModelIndex = MutableLiveData<Int>()
    val runningModelIndex: LiveData<Int> = mutableModelIndex
    private val mutablePOIInfo = MutableLiveData<POIInfo>()
    val poiInfo: LiveData<POIInfo> = mutablePOIInfo
    private val mutablePOITarget = MutableLiveData<POITarget>()
    val poiTarget: LiveData<POITarget> = mutablePOITarget
    private val mutablePOICapability = MutableLiveData<POICapability>()
    val poiCapability: LiveData<POICapability> = mutablePOICapability
    private val mutableFlyToInfo = MutableLiveData<FlyToInfo>()
    val flyToInfo: LiveData<FlyToInfo> = mutableFlyToInfo
    private val mutableFlyToTarget = MutableLiveData<FlyToTarget>()
    val flyToTarget: LiveData<FlyToTarget> = mutableFlyToTarget
    private val mutableSpotlightInfo = MutableLiveData<SpotLightInfo>()
    val spotLightInfo: LiveData<SpotLightInfo> = mutableSpotlightInfo
    private val mutableSpotlightTarget = MutableLiveData<SpotLightTarget>()
    val spotLightTarget: LiveData<SpotLightTarget> = mutableSpotlightTarget
    private val mutableSmartTrackInfo = MutableLiveData<SmartTrackInfo>()
    val smartTrackInfo: LiveData<SmartTrackInfo> = mutableSmartTrackInfo
    private val mutableSmartTrackTarget = MutableLiveData<SmartTrackTarget>()
    val smartTrackTarget: LiveData<SmartTrackTarget> = mutableSmartTrackTarget

    private val mainHandler = Handler(Looper.getMainLooper())
    private var session: ListenerSession? = null

    @Synchronized
    fun initListener() {
        if (session != null) return
        val newSession = ListenerSession()
        session = newSession
        newSession.register()
    }

    @Synchronized
    fun cleanListener() {
        val oldSession = session ?: return
        oldSession.isActive = false
        oldSession.unregister()
        session = null
    }

    private inner class ListenerSession {
        @Volatile var isActive = true
        private val keyOwner = Any()
        private val flightListener = object : IntelligentFlightInfoListener {
            override fun onIntelligentFlightInfoUpdate(info: IntelligentFlightInfo) {
                publish(mutableFlightInfo, IntelligentFlightSnapshots.flight(info))
            }

            override fun onIntelligentFlightErrorUpdate(error: IDJIError) {
                publish(mutableFlightError, error)
            }
        }
        private val autoListener = object : AutoSensingInfoListener {
            override fun onAutoSensingInfoUpdate(info: AutoSensingInfo) {
                publish(mutableAutoSensingInfo, IntelligentFlightSnapshots.autoSensing(info))
            }

            override fun onTrackingTargetUpdate(target: AutoSensingTarget) {
                publish(mutableTrackingTarget, IntelligentFlightSnapshots.autoTarget(target))
            }

            override fun onIntelligentModelUpdate(models: MutableList<IntelligentModel>) {
                publish(mutableModels, models.map { IntelligentFlightSnapshots.model(it) })
            }

            override fun onRunningIntelligentModelUpdate(modelId: Int) {
                publish(mutableModelIndex, modelId)
            }
        }
        private val poiListener = object : IMissionInfoListener<POIInfo, POITarget> {
            override fun onMissionInfoUpdate(info: POIInfo) {
                publish(mutablePOIInfo, IntelligentFlightSnapshots.poi(info))
            }

            override fun onMissionTargetUpdate(target: POITarget) {
                publish(mutablePOITarget, IntelligentFlightSnapshots.poiTarget(target))
            }
        }
        private val capabilityListener = IMissionCapabilityListener<POICapability> {
            publish(mutablePOICapability, IntelligentFlightSnapshots.poiCapability(it))
        }
        private val flyToListener = object : IMissionInfoListener<FlyToInfo, FlyToTarget> {
            override fun onMissionInfoUpdate(info: FlyToInfo) {
                publish(mutableFlyToInfo, IntelligentFlightSnapshots.flyTo(info))
            }

            override fun onMissionTargetUpdate(target: FlyToTarget) {
                publish(mutableFlyToTarget, IntelligentFlightSnapshots.flyToTarget(target))
            }
        }
        private val spotlightListener = object : IMissionInfoListener<SpotLightInfo, SpotLightTarget> {
            override fun onMissionInfoUpdate(info: SpotLightInfo) {
                publish(mutableSpotlightInfo, IntelligentFlightSnapshots.spotlight(info))
            }

            override fun onMissionTargetUpdate(target: SpotLightTarget) {
                publish(mutableSpotlightTarget, IntelligentFlightSnapshots.spotlightTarget(target))
            }
        }
        private val smartTrackListener = object : IMissionInfoListener<SmartTrackInfo, SmartTrackTarget> {
            override fun onMissionInfoUpdate(info: SmartTrackInfo) {
                publish(mutableSmartTrackInfo, IntelligentFlightSnapshots.smartTrack(info))
            }

            override fun onMissionTargetUpdate(target: SmartTrackTarget) {
                publish(mutableSmartTrackTarget, IntelligentFlightSnapshots.smartTrackTarget(target))
            }
        }

        private fun <T> publish(destination: MutableLiveData<T>, snapshot: T) {
            if (!isActive) return
            mainHandler.post { if (isActive) destination.value = snapshot }
        }

        fun register() {
            manager.addIntelligentFlightInfoListener(flightListener)
            manager.addAutoSensingInfoListener(autoListener)
            manager.poiMissionManager.addMissionInfoListener(poiListener)
            manager.poiMissionManager.addMissionCapabilityListener(capabilityListener)
            manager.flyToMissionManager.addMissionInfoListener(flyToListener)
            manager.spotLightManager.addMissionInfoListener(spotlightListener)
            manager.smartTrackMissionManager.addMissionInfoListener(smartTrackListener)
            FlightControllerKey.KeyAltitude.create().listen(keyOwner) { altitude ->
                altitude?.let { publish(mutableAircraftHeight, it) }
            }
            FlightControllerKey.KeyAircraftLocation.create().listen(keyOwner) { location ->
                location?.let { publish(mutableAircraftLocation, LocationCoordinate2D(it.latitude, it.longitude)) }
            }
        }

        fun unregister() {
            manager.removeIntelligentFlightInfoListener(flightListener)
            manager.removeAutoSensingInfoListener(autoListener)
            manager.poiMissionManager.removeMissionInfoListener(poiListener)
            manager.poiMissionManager.removeMissionCapabilityListener(capabilityListener)
            manager.flyToMissionManager.removeMissionInfoListener(flyToListener)
            manager.spotLightManager.removeMissionInfoListener(spotlightListener)
            manager.smartTrackMissionManager.removeMissionInfoListener(smartTrackListener)
            KeyManager.getInstance().cancelListen(keyOwner)
        }
    }
}
