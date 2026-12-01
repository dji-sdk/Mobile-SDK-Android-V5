package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.databinding.ActivityIntelligentFlightDemoBinding
import com.dji.open.pilot.plugin.main.MainViewModel
import dji.v5.ux.mapkit.core.maps.DJIMap
import dji.v5.ux.mapkit.core.models.DJILatLng

class IntelligentFlightDemoActivity : BaseDemoActivity() {
    private val vm: IntelligentFlightDemoViewModel by viewModels()
    private val connectionSource: MainViewModel by globalViewModels()
    private lateinit var binding: ActivityIntelligentFlightDemoBinding
    private lateinit var dialogs: IntelligentFlightDialogs
    private lateinit var camera: IntelligentFlightCameraHost
    private lateinit var map: IntelligentFlightMapHost
    private lateinit var controls: IntelligentFlightPageControls
    private var isHostStarted = false
    private var isHostDestroyed = false
    private var hasMapCreated = false
    private var messageToast: Toast? = null
    private val mapClickListener = DJIMap.OnMapClickListener { point ->
        if (!isHostDestroyed && binding.waypointAdd.isChecked) map.addPoint(point)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityIntelligentFlightDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        dialogs = IntelligentFlightDialogs(this)
        camera = IntelligentFlightCameraHost(binding.svCamera)
        map = IntelligentFlightMapHost(binding.mapWidget)
        controls = IntelligentFlightPageControls(binding, vm, dialogs, map, camera)
        vm.bindConnection(connectionSource.serverState)
        controls.bind()
        binding.tvBack.setOnClickListener { finish() }
        IntelligentFlightTargetGesture(binding.overLayerView).bind(binding.svCamera) { bound ->
            vm.execute { vm.model.spotlight.selectManualTarget(bound) }
        }
        IntelligentFlightStatusHost(binding.intelligentFlightInfoTv, vm.model).bind(this)
        observe()
        createMap(savedInstanceState)
        if (savedInstanceState?.getBoolean(KEY_SHOW_MAP, true) == false) controls.showFpv()
        binding.waypointAdd.isChecked = savedInstanceState?.getBoolean(KEY_ADD_POINT, false) ?: false
        if (savedInstanceState?.getBoolean(KEY_SHOW_MESSAGE, true) == false) binding.btnHideMsg.performClick()
    }

    private fun createMap(savedInstanceState: Bundle?) {
        try {
            binding.mapWidget.initMapLibreMap(this) { readyMap ->
                if (isHostDestroyed) return@initMapLibreMap
                readyMap.setMapType(DJIMap.MapType.NORMAL)
                readyMap.setOnMapClickListener(mapClickListener)
                val points = (savedInstanceState?.getDoubleArray(KEY_POINTS) ?: doubleArrayOf()).toList().chunked(3)
                map.restorePoints(points.filter { it.size == 3 }.map { DJILatLng(it[0], it[1], it[2]) })
                updatePoi()
            }
            binding.mapWidget.onCreate(savedInstanceState)
            hasMapCreated = true
        } catch (error: RuntimeException) {
            android.util.Log.e(TAG, "Map initialization failed", error)
            binding.root.post { if (!isHostDestroyed) dialogs.notify(R.string.if_map_error) }
        }
    }

    private fun observe() {
        vm.canOperate.observe(this) {
            controls.renderConnection()
            updatePreviewLifecycle()
            if (it == false) binding.overLayerView.clear()
        }
        vm.model.autoSensingInfo.observe(this) { sensing ->
            if (isHostStarted && vm.canOperate.value != false) {
                binding.overLayerView.updateTargets(sensing.targets.orEmpty(), sensing.parsingMask)
            }
        }
        vm.model.poiInfo.observe(this) { updatePoi() }
        vm.model.poiTarget.observe(this) { updatePoi() }
        vm.messages.observe(this) { event ->
            val operationResult = event.getContentIfNotHandled() ?: return@observe
            if (!isHostStarted || isHostDestroyed || isFinishing) return@observe
            val label = if (operationResult.isSuccess) operationResult.successLabel else operationResult.operationLabel
            val text = if (operationResult.isSuccess) getString(R.string.if_operation_success, label)
                else getString(R.string.if_operation_error, label, operationResult.error.toString())
            messageToast?.cancel()
            messageToast = Toast.makeText(this, text, Toast.LENGTH_SHORT).also { it.show() }
        }
        camera.model.currentLens.observe(this) { if (isHostStarted) camera.updatePreview() }
    }

    private fun updatePoi() {
        val poiInfo = vm.model.poiInfo.value
        map.updatePoi(vm.model.poiTarget.value?.targetLocation, poiInfo?.radius ?: 0.0, poiInfo?.isRunning == true)
    }

    private fun updatePreviewLifecycle() {
        if (isHostStarted && vm.canOperate.value != false) camera.start() else camera.stop()
    }

    override fun onStart() {
        super.onStart()
        isHostStarted = true
        vm.onStart()
        controls.renderConnection()
        updatePreviewLifecycle()
        vm.model.autoSensingInfo.value?.let { if (vm.canOperate.value != false) binding.overLayerView.updateTargets(it.targets.orEmpty(), it.parsingMask) }
    }

    override fun onStop() {
        isHostStarted = false
        vm.onStop()
        camera.stop()
        dialogs.dismiss()
        binding.overLayerView.clear()
        messageToast?.cancel()
        messageToast = null
        super.onStop()
    }

    override fun onResume() { super.onResume(); if (hasMapCreated) binding.mapWidget.onResume() }
    override fun onPause() { if (hasMapCreated) binding.mapWidget.onPause(); super.onPause() }
    override fun onLowMemory() { super.onLowMemory(); if (hasMapCreated) binding.mapWidget.onLowMemory() }

    override fun onSaveInstanceState(outState: Bundle) {
        if (hasMapCreated) binding.mapWidget.onSaveInstanceState(outState)
        outState.putDoubleArray(KEY_POINTS, map.pinPoints.flatMap { listOf(it.latitude, it.longitude, it.altitude) }.toDoubleArray())
        outState.putBoolean(KEY_SHOW_MAP, controls.isMapVisible)
        outState.putBoolean(KEY_ADD_POINT, binding.waypointAdd.isChecked)
        outState.putBoolean(KEY_SHOW_MESSAGE, binding.intelligentFlightInfoTv.visibility == android.view.View.VISIBLE)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        isHostDestroyed = true
        dialogs.dismiss()
        camera.destroy()
        binding.svCamera.setOnTouchListener(null)
        binding.mapWidget.map?.removeOnMapClickListener(mapClickListener)
        map.destroy()
        if (hasMapCreated) binding.mapWidget.onDestroy()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "IntelligentFlightDemo"
        private const val KEY_POINTS = "intelligent_points"
        private const val KEY_SHOW_MAP = "intelligent_show_map"
        private const val KEY_ADD_POINT = "intelligent_add_point"
        private const val KEY_SHOW_MESSAGE = "intelligent_show_message"
    }
}
