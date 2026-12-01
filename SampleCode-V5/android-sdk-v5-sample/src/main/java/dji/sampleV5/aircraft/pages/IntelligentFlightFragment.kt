package dji.sampleV5.aircraft.pages

import android.annotation.SuppressLint
import android.os.Bundle
import android.text.method.ScrollingMovementMethod
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import dji.sampleV5.aircraft.R
import dji.sampleV5.aircraft.databinding.FragIntelligentFlightPageBinding
import dji.sampleV5.aircraft.keyvalue.KeyValueDialogUtil
import dji.sampleV5.aircraft.models.CameraStreamDetailVM
import dji.sampleV5.aircraft.models.IntelligentFlightVM
import dji.v5.ux.util.Helper
import dji.v5.ux.util.ToastUtils
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.common.DoubleRect
import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.sdk.keyvalue.value.common.LocationCoordinate3D
import dji.sdk.keyvalue.value.flightcontroller.FlyToMode
import dji.v5.manager.intelligent.AutoSensingInfo
import dji.v5.manager.intelligent.IntelligentFlightInfo
import dji.v5.manager.intelligent.IntelligentModel
import dji.v5.manager.intelligent.flyto.FlyToInfo
import dji.v5.manager.intelligent.flyto.FlyToTarget
import dji.v5.manager.intelligent.poi.POIInfo
import dji.v5.manager.intelligent.poi.POITarget
import dji.v5.manager.intelligent.smarttrack.SmartTrackInfo
import dji.v5.manager.intelligent.smarttrack.SmartTrackTarget
import dji.v5.manager.intelligent.spotlight.SpotLightInfo
import dji.v5.manager.intelligent.spotlight.SpotLightTarget
import dji.v5.ux.map.MapWidget
import dji.v5.ux.mapkit.core.maps.DJIMap
import dji.v5.ux.mapkit.core.models.DJILatLng
import dji.v5.ux.flight.intelligent.GestureCoordinates
import dji.v5.ux.flight.intelligent.GestureViewSize
import dji.v5.ux.flight.intelligent.IntelligentFlightInputMapper
import dji.v5.ux.flight.intelligent.TargetGesture
import kotlin.math.absoluteValue

class IntelligentFlightFragment : DJIFragment() {

    private val cameraViewModel: CameraStreamDetailVM by viewModels()
    private val cameraHost by lazy { IntelligentFlightCameraHost(cameraViewModel) }
    private var mapHost: IntelligentFlightMapHost? = null

    private var startX = 0f
    private var startY = 0f
    private var shouldSendBoundInfo = false

    private var binding: FragIntelligentFlightPageBinding? = null
    private val intelligentVM: IntelligentFlightVM by viewModels()
    private val pinPoints: MutableList<DJILatLng> = mutableListOf()

    private var intelligentFlightInfo: IntelligentFlightInfo = IntelligentFlightInfo()
    private var autoSensingInfo: AutoSensingInfo = AutoSensingInfo()
    private var runningModelIndex: Int = 0
    private var intelligentModels: List<IntelligentModel> = listOf()

    private var aircraftHeight = 0.0
    private var aircraftLocation = LocationCoordinate2D()

    private var poiInfo = POIInfo()
    private var lastPoiLocation: LocationCoordinate3D = LocationCoordinate3D()
    private var lastPoiRadius: Double = 0.0
    private var bound: DoubleRect? = null

    private var flyToInfo = FlyToInfo()
    private var spotLightInfo = SpotLightInfo()
    private var spotLightTarget: SpotLightTarget? = null
    private var spotLightTargetCount = 0
    private var smartTrackInfo = SmartTrackInfo()
    private var smartTrackTarget: SmartTrackTarget? = null
    private var smartTrackTargetCount = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        binding = FragIntelligentFlightPageBinding.inflate(inflater, container, false)
        binding?.mapWidget?.let { mapHost = IntelligentFlightMapHost(it) }
        return binding?.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initForCommon()
        initForPoi()
        initForFlyTo()
        initForSpotLight()
        initForSmartTrack()

        createMapView(savedInstanceState)
        addMapListener()
    }

    private fun initForCommon() {
        binding?.svCamera?.holder?.addCallback(cameraHost)
        binding?.intelligentFlightInfoTv?.movementMethod = ScrollingMovementMethod.getInstance()

        intelligentVM.initListener()
        intelligentVM.intelligentFlightInfo.observe(viewLifecycleOwner) {
            intelligentFlightInfo = it
            updateIntelligentFlightInfo()
        }
        intelligentVM.autoSensingInfo.observe(viewLifecycleOwner) {
            autoSensingInfo = it
            binding?.overLayerView?.onTargetChange(autoSensingInfo.targets, autoSensingInfo.parsingMask)
        }
        intelligentVM.aircraftHeight.observe(viewLifecycleOwner) {
            aircraftHeight = it
            updateIntelligentFlightInfo()
        }
        intelligentVM.aircraftLocation.observe(viewLifecycleOwner) {
            aircraftLocation = it
            updateIntelligentFlightInfo()
        }
        intelligentVM.runningModelIndex.observe(viewLifecycleOwner) {
            runningModelIndex = it
            updateIntelligentFlightInfo()
        }
        intelligentVM.intelligentModels.observe(viewLifecycleOwner) {
            intelligentModels = it
            updateIntelligentFlightInfo()
        }
        initCommonButtons()
        initTargetGesture()
    }

    private fun initCommonButtons() {
        binding?.btnSelectCamera?.setOnClickListener {
            selectCamera()
        }
        binding?.btnSelectLens?.setOnClickListener {
            selectLens()
        }
        binding?.btnHideMsg?.setOnClickListener {
            if (binding?.intelligentFlightInfoTv?.isVisible == true) {
                binding?.intelligentFlightInfoTv?.visibility = View.INVISIBLE
            } else {
                binding?.intelligentFlightInfoTv?.visibility = View.VISIBLE
                binding?.intelligentFlightInfoTv?.visibility = View.VISIBLE
            }
        }
        binding?.btnStartAutoSensing?.setOnClickListener {
            intelligentVM.startAutoSensing()
        }
        binding?.btnStopAutoSensing?.setOnClickListener {
            intelligentVM.stopAutoSensing()
        }
        binding?.btnSelectIntelligentModel?.setOnClickListener {
            val index = intelligentModels.map {
                it.modelIndex
            }
            initPopupNumberPicker(Helper.makeList(index)) {
                intelligentVM.selectIntelligentModel(index[indexChosen[0]])
                resetIndex()
            }
        }
        binding?.btnShowMap?.setOnClickListener {
            binding?.mapWidget?.visibility = View.VISIBLE
            binding?.svCamera?.visibility = View.INVISIBLE
            binding?.overLayerView?.visibility = View.INVISIBLE
            updateInfoStyle(showFpv = false)
        }
        binding?.btnShowFpv?.setOnClickListener {
            binding?.mapWidget?.visibility = View.INVISIBLE
            binding?.svCamera?.visibility = View.VISIBLE
            binding?.overLayerView?.visibility = View.VISIBLE
            updateInfoStyle(showFpv = true)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initTargetGesture() {
        binding?.svCamera?.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x
                    startY = event.y
                    binding?.overLayerView?.onSelectBoundInfo(null)
                    shouldSendBoundInfo = false
                    bound = null
                }

                MotionEvent.ACTION_MOVE -> {
                    val coordinates = GestureCoordinates(startX.toDouble(), startY.toDouble(), event.x.toDouble(), event.y.toDouble())
                    if (IntelligentFlightInputMapper.manhattanDistance(coordinates) < 20) {
                        shouldSendBoundInfo = false
                        return@setOnTouchListener true
                    }
                    bound = IntelligentFlightInputMapper.mapTargetGesture(TargetGesture(coordinates, GestureViewSize(v.width, v.height)))
                    binding?.overLayerView?.onSelectBoundInfo(bound)
                    shouldSendBoundInfo = bound != null
                }

                MotionEvent.ACTION_UP -> {
                    binding?.overLayerView?.onSelectBoundInfo(null)
                    if (shouldSendBoundInfo) {
                        bound?.let { intelligentVM.selectManualTarget(it) }
                    }
                    shouldSendBoundInfo = false
                    bound = null
                }
                MotionEvent.ACTION_CANCEL -> {
                    binding?.overLayerView?.onSelectBoundInfo(null)
                    shouldSendBoundInfo = false
                    bound = null
                }
                else -> {}
            }
            return@setOnTouchListener true
        }
    }

    private fun updateInfoStyle(showFpv: Boolean) {
        binding?.intelligentFlightInfoTv?.apply {
            val textColor = if (showFpv) R.color.white else R.color.red
            setTextColor(ContextCompat.getColor(context, textColor))
            setShadowLayer(
                if (showFpv) 6f else 0f,
                0f,
                0f,
                ContextCompat.getColor(context, android.R.color.black)
            )
        }
    }

    private fun initForPoi() {
        binding?.btnStartPoiMissionForIndustry?.setOnClickListener {
            selectPinPoints {
                val target = POITarget()
                target.targetLocation = it
                intelligentVM.startPOIMission(target)
            }
        }
        binding?.btnStartPoiMissionForConsume?.setOnClickListener {
            intelligentVM.startPOIMission(POITarget())
        }
        binding?.btnStopPoiMission?.setOnClickListener {
            intelligentVM.stopPOIMission()
        }
        binding?.btnUpdatePoiMissionTarget?.setOnClickListener {
            val index = autoSensingInfo.targets.map {
                it.targetIndex
            }
            initPopupNumberPicker(Helper.makeList(index)) {
                val target = POITarget()
                target.index = index[indexChosen[0]]
                intelligentVM.updatePOIMissionTarget(target)
                resetIndex()
            }
        }
        binding?.btnLockPoiCircularVelocity?.setOnClickListener {
            val index = arrayListOf(true, false)
            initPopupNumberPicker(Helper.makeList(index)) {
                intelligentVM.lockCircularVelocity(index[indexChosen[0]])
                resetIndex()
            }
        }
        binding?.btnLockPoiGimbalPitch?.setOnClickListener {
            val index = arrayListOf(true, false)
            initPopupNumberPicker(Helper.makeList(index)) {
                intelligentVM.lockGimbalPitch(index[indexChosen[0]])
                resetIndex()
            }
        }
        binding?.btnSetPoiCircleSpeed?.setOnClickListener {
            val index = IntelligentFlightInputMapper.circleSpeeds
            initPopupNumberPicker(Helper.makeList(index)) {
                intelligentVM.updatePOICircleSpeed(index[indexChosen[0]])
                resetIndex()
            }
        }
        intelligentVM.poiInfo.observe(viewLifecycleOwner) {
            poiInfo = it
            updateIntelligentFlightInfo()
            updatePoiMap()
        }
        intelligentVM.poiTarget.observe(viewLifecycleOwner) { updatePoiMap() }
    }

    private fun updatePoiMap() {
        if (!poiInfo.isRunning) {
            mapHost?.clearPoiInfo()
            return
        }
        intelligentVM.poiTarget.value?.targetLocation?.let { targetLocation ->
            if (lastPoiLocation != targetLocation || (lastPoiRadius - poiInfo.radius).absoluteValue > 0.1) {
                mapHost?.updatePOICircleLocation(targetLocation, poiInfo.radius)
            }
            lastPoiLocation = targetLocation
            lastPoiRadius = poiInfo.radius
        }
    }

    private fun initForFlyTo() {
        binding?.btnStartFlyToMission?.setOnClickListener {
            doOnFlyToTarget {
                intelligentVM.startFlyTo(it)
            }
        }
        binding?.btnStopFlyToMission?.setOnClickListener {
            intelligentVM.stopFlyTo()
        }
        binding?.btnUpdateFlyToMission?.setOnClickListener {
            doOnFlyToTarget {
                intelligentVM.updateFlyToTarget(it)
            }
        }
        binding?.btnSetFlyToMode?.setOnClickListener {
            val index = arrayListOf(FlyToMode.SET_HEIGHT, FlyToMode.SMART_HEIGHT)
            initPopupNumberPicker(Helper.makeList(index)) {
                intelligentVM.setFlyToMode(index[indexChosen[0]])
                resetIndex()
            }
        }
        binding?.btnSetFlyToHeight?.setOnClickListener {
            KeyValueDialogUtil.showInputDialog(
                activity, "(Height)",
                "50", "", false
            ) {
                if (it?.toIntOrNull() == null) {
                    ToastUtils.showToast("Value Parse Error")
                    return@showInputDialog
                }
                intelligentVM.setFlyToHeight(it.toInt())
            }
        }
        intelligentVM.flyToInfo.observe(viewLifecycleOwner) {
            flyToInfo = it
            updateIntelligentFlightInfo()
        }
        intelligentVM.spotLightInfo.observe(viewLifecycleOwner) {
            spotLightInfo = it
            updateIntelligentFlightInfo()
        }
        intelligentVM.spotLightTarget.observe(viewLifecycleOwner) {
            spotLightTarget = it
            spotLightTargetCount++
            updateIntelligentFlightInfo()
        }
        intelligentVM.smartTrackTarget.observe(viewLifecycleOwner) {
            smartTrackTarget = it
            smartTrackTargetCount++
            updateIntelligentFlightInfo()
        }
    }

    private fun initForSpotLight() {
        binding?.btnStartSpotlightForIndustry?.setOnClickListener {
            val index = autoSensingInfo.targets.map {
                it.targetIndex
            }
            if (index.isEmpty()) return@setOnClickListener
            initPopupNumberPicker(Helper.makeList(index)) {
                intelligentVM.selectAutoTarget(index[indexChosen[0]])
                resetIndex()
            }
        }
        binding?.btnEnterSpotlightMode?.setOnClickListener {
            intelligentVM.enterSpotLightMode()
        }
        binding?.btnExitSpotlightMode?.setOnClickListener {
            intelligentVM.exitSpotLightMode()
        }
        binding?.btnStartSpotlightForConsume?.setOnClickListener {
            intelligentVM.startSpotlight()
        }
        binding?.btnSelectAutoTarget?.setOnClickListener {
            val index = autoSensingInfo.targets.map {
                it.targetIndex
            }
            if (index.isEmpty()) return@setOnClickListener
            initPopupNumberPicker(Helper.makeList(index)) {
                intelligentVM.selectAutoTarget(index[indexChosen[0]])
                resetIndex()
            }
        }
        binding?.btnConfirmTarget?.setOnClickListener {
            intelligentVM.confirmTarget()
        }
        binding?.btnStopSpotlight?.setOnClickListener {
            intelligentVM.stopSpotlight()
        }
    }

    private fun initForSmartTrack() {
        intelligentVM.smartTrackInfo.observe(viewLifecycleOwner) {
            smartTrackInfo = it
            updateIntelligentFlightInfo()
        }
        binding?.btnStartSmartTrack?.setOnClickListener {
            intelligentVM.startSmartTrack()
        }
        binding?.btnStopSmartTrack?.setOnClickListener {
            intelligentVM.stopSmartTrack()
        }
        binding?.btnSelectSmartTrackIndex?.setOnClickListener {
            val index = autoSensingInfo.targets.map {
                it.targetIndex
            }
            if (index.isEmpty()) return@setOnClickListener
            initPopupNumberPicker(Helper.makeList(index)) {
                intelligentVM.selectTrackingTarget(index[indexChosen[0]])
                resetIndex()
            }
        }
    }

    private fun createMapView(savedInstanceState: Bundle?) {
        val onMapReadyListener = MapWidget.OnMapReadyListener { map ->
            map.setMapType(DJIMap.MapType.NORMAL)
        }

        binding?.mapWidget?.initMapLibreMap(requireContext(), onMapReadyListener)
        binding?.mapWidget?.onCreate(savedInstanceState)
    }

    private fun addMapListener() {
        binding?.waypointAdd?.setOnCheckedChangeListener { _, isOpen ->
            if (isOpen) {
                binding?.mapWidget?.map?.setOnMapClickListener {
                    pinPoints.add(it)
                    mapHost?.showWaypoint(it)
                }
            } else {
                binding?.mapWidget?.map?.removeAllOnMapClickListener()
            }
        }
    }

    private fun selectPinPoints(onAction: ((LocationCoordinate3D) -> Unit)) {
        val points = pinPoints.map {
            "lat:${String.format("%.3f", it.latitude)}\nlng:${String.format("%.3f", it.longitude)}"
        }
        if (points.isEmpty()) return
        initPopupNumberPicker(Helper.makeList(points)) {
            onAction(
                LocationCoordinate3D(
                    pinPoints[indexChosen[0]].latitude,
                    pinPoints[indexChosen[0]].longitude,
                    pinPoints[indexChosen[0]].altitude,
                )
            )
            resetIndex()
        }
    }

    private fun doOnFlyToTarget(onAction: ((FlyToTarget) -> Unit)) {
        selectPinPoints { location ->
            KeyValueDialogUtil.showInputDialog(
                activity, "(MaxSpeed,SecurityTakeoffHeight,TargetHeight)",
                IntelligentFlightInputMapper.DEFAULT_FLY_TO_INPUT, "", false
            ) {
                val input = IntelligentFlightInputMapper.parseFlyToInput(it)
                if (input == null) {
                    ToastUtils.showToast("Value Parse Error")
                    return@showInputDialog
                }
                onAction(IntelligentFlightInputMapper.createFlyToTarget(location, input))
            }
        }
    }

    private fun updateIntelligentFlightInfo() {
        binding?.intelligentFlightInfoTv?.text = IntelligentFlightStatusFormatter.format(
            IntelligentFlightStatus(
                IntelligentFlightTelemetry(aircraftLocation, aircraftHeight, intelligentFlightInfo, runningModelIndex, intelligentModels),
                IntelligentMissionStatus(poiInfo, flyToInfo, spotLightInfo, smartTrackInfo),
                IntelligentTargetStatus(spotLightTarget, spotLightTargetCount, smartTrackTarget, smartTrackTargetCount)
            )
        )
    }

    private fun selectCamera() {
        val index = arrayListOf(
            ComponentIndexType.LEFT_OR_MAIN, ComponentIndexType.RIGHT,
            ComponentIndexType.UP, ComponentIndexType.FPV
        )
        initPopupNumberPicker(Helper.makeList(index)) {
            cameraViewModel.setCameraIndex(index[indexChosen[0]])
            cameraHost.updateCameraStream()
            resetIndex()
        }
    }

    private fun selectLens() {
        val index = arrayListOf(
            CameraVideoStreamSourceType.WIDE_CAMERA, CameraVideoStreamSourceType.ZOOM_CAMERA,
            CameraVideoStreamSourceType.INFRARED_CAMERA
        )
        initPopupNumberPicker(Helper.makeList(index)) {
            cameraViewModel.changeCameraLens(index[indexChosen[0]])
            cameraHost.updateCameraStream()
            resetIndex()
        }
    }

    override fun onPause() {
        super.onPause()
        binding?.mapWidget?.onPause()
    }

    override fun onResume() {
        super.onResume()
        binding?.mapWidget?.onResume()
    }

    override fun onDestroyView() {
        intelligentVM.cleanListener()
        binding?.svCamera?.holder?.removeCallback(cameraHost)
        cameraHost.detach()
        binding?.svCamera?.setOnTouchListener(null)
        binding?.mapWidget?.map?.removeAllOnMapClickListener()
        binding?.mapWidget?.onDestroy()
        pinPoints.clear()
        mapHost = null
        bound = null
        shouldSendBoundInfo = false
        lastPoiLocation = LocationCoordinate3D()
        lastPoiRadius = 0.0
        binding = null
        super.onDestroyView()
    }
}
