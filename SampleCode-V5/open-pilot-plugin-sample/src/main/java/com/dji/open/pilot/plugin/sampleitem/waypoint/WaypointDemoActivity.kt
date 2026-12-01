package com.dji.open.pilot.plugin.sampleitem.waypoint

import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.databinding.ActivityWaypointDemoBinding
import com.dji.open.pilot.plugin.main.MainViewModel
import com.dji.wpmzsdk.common.data.HeightMode
import dji.v5.ux.map.MapWidget
import dji.v5.ux.mapkit.core.models.DJILatLng
import dji.v5.ux.util.ToastUtils

/** Owns the plugin host lifecycle; forms and control rendering stay in UI helpers. */
class WaypointDemoActivity : BaseDemoActivity() {
    private val vm: WaypointDemoViewModel by viewModels()
    private val connectionSource: MainViewModel by globalViewModels()
    private lateinit var binding: ActivityWaypointDemoBinding
    private lateinit var editor: WaypointEditorDialogs
    private lateinit var page: WaypointPageUi
    private lateinit var renderer: WaypointMapRenderer
    private var isMapReady = false
    private var hasMapCreated = false
    private var isHostDestroyed = false
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.selectUri(uri,
            listOf(HeightMode.WGS84, HeightMode.EGM96, HeightMode.RELATIVE)[binding.heightmode.getSelectPosition()])
    }
    private val pilotPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.onPilotFileSelected(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWaypointDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        editor = WaypointEditorDialogs(this, vm)
        page = WaypointPageUi(this, binding, vm)
        renderer = WaypointMapRenderer(binding.mapWidget)
        vm.bindServerState(connectionSource.serverState)
        bindControls()
        observe()
        try {
            binding.mapWidget.initMapLibreMap(this) { map ->
                if (!isHostDestroyed) {
                    map.setOnMapClickListener(::onMapTap)
                    isMapReady = true
                    renderMap()
                }
            }
            binding.mapWidget.onCreate(savedInstanceState)
            hasMapCreated = true
        } catch (error: Exception) {
            vm.fileStatus.value = WaypointMessage(R.string.wp_map_error, listOf(error.message.orEmpty()))
        }
    }

    private fun bindControls() {
        binding.tvBack.setOnClickListener { finish() }
        binding.kmzBtn.setOnClickListener { picker.launch(arrayOf("*/*")) }
        binding.btnEditKmz.setOnClickListener { vm.readText() }
        binding.kmzSave.setOnClickListener { page.guarded { vm.saveDrafts() } }
        binding.waypointsClear.setOnClickListener { vm.clearDrafts() }
        binding.importPilot.setOnClickListener {
            val heightMode = listOf(HeightMode.WGS84, HeightMode.EGM96, HeightMode.RELATIVE)[binding.heightmode.getSelectPosition()]
            if (vm.beginPilotImport(heightMode)) {
                try {
                    pilotPicker.launch(arrayOf("*/*"))
                } catch (error: Exception) {
                    vm.onPilotPickerFailure(error)
                }
            }
        }
        binding.btnMissionUpload.setOnClickListener { page.guarded { vm.upload() } }
        binding.btnWaylineSelect.setOnClickListener { vm.requestIDs() }
        binding.btnMissionStart.setOnClickListener { vm.task(WaypointTask.START) }
        binding.btnMissionPause.setOnClickListener { vm.task(WaypointTask.PAUSE) }
        binding.btnMissionResume.setOnClickListener { vm.task(WaypointTask.RESUME) }
        binding.btnMissionStop.setOnClickListener { vm.task(WaypointTask.STOP) }
        binding.btnMissionQuery.setOnClickListener { vm.queryBreakpoint(false) }
        binding.btnMissionResumeWithBp.setOnClickListener {
            page.guarded { vm.task(WaypointTask.RESUME_WITH_BP, page.collectBreakpoint()) }
        }
        binding.btnBreakpointResume.setOnClickListener {
            page.guarded { vm.queryBreakpoint(true, page.restartOverride()) }
        }
        binding.waypointAdd.setOnCheckedChangeListener { _, isOpen ->
            if (isOpen) binding.waypointInterest.isChecked = false
        }
        binding.waypointInterest.setOnCheckedChangeListener { _, isOpen ->
            if (isOpen) binding.waypointAdd.isChecked = false
        }
        binding.mapLocate.setOnClickListener { binding.mapWidget.setMapCenterLock(MapWidget.MapCenterLock.AIRCRAFT) }
    }

    private fun onMapTap(location: DJILatLng) {
        if (!vm.canEdit()) return
        when {
            binding.waypointAdd.isChecked -> editor.waypoint(location)
            binding.waypointInterest.isChecked -> {
                binding.waypointInterest.isChecked = false
                editor.poi(location)
            }
        }
    }

    private fun observe() {
        connectionSource.serverState.observe(this) { state ->
            if (state != null && state != dji.open.pilot.client.manager.ServerState.CONNECTED) {
                editor.dismiss()
                page.dismiss()
            }
            page.renderControls()
        }
        vm.workspace.isBusy.observe(this) { page.renderControls() }
        vm.controls.isBusy.observe(this) { isBusy ->
            page.renderControls()
            if (!isBusy) binding.root.post { vm.onOperationsIdle() }
        }
        vm.isPreparingUpload.observe(this) { page.renderControls() }
        vm.isPreparingPilotImport.observe(this) { page.renderControls() }
        vm.controls.flightMode.observe(this) { page.renderControls() }
        vm.controls.isPilotConnected.observe(this) { page.renderControls() }
        vm.selectedFile.observe(this) { page.renderControls(); page.renderFileStatus() }
        vm.drafts.observe(this) { renderMap(); page.renderControls() }
        vm.poi.observe(this) { renderMap() }
        vm.preview.observe(this) { renderMap() }
        vm.fileStatus.observe(this) { page.renderFileStatus() }
        vm.controls.missionState.observe(this) { page.renderControls(); page.renderMissionState() }
        vm.controls.executingStatus.observe(this) { page.renderExecution() }
        vm.controls.actionStatus.observe(this) { page.renderActions() }
        vm.controls.interruptionStatus.observe(this) { page.renderExecution() }
        vm.controls.taskStatus.observe(this) { page.renderFileStatus() }
        vm.controls.taskResult.observe(this) { result ->
            if (result != null) {
                vm.controls.taskResult.value = null
                val (label, message) = result
                ToastUtils.showToast("${getString(label)}: ${message.render(this)}")
            }
        }
        vm.controls.aircraftUploadStatus.observe(this) { page.renderAircraftUpload() }
        vm.controls.pilotImportStatus.observe(this) { page.renderFileStatus() }
        vm.model.flightControlState.observe(this) { page.renderTelemetry() }
        vm.wpml.observe(this) { document ->
            if (document != null) { vm.consumeText(); editor.wpml(document) }
        }
        vm.idsRequest.observe(this) { request ->
            if (request != null) { vm.idsRequest.value = null; page.selectIDs(request) }
        }
        vm.shouldExitAddMode.observe(this) { shouldExit ->
            if (shouldExit) { binding.waypointAdd.isChecked = false; vm.shouldExitAddMode.value = false }
        }
    }

    private fun renderMap() {
        if (!isMapReady || isHostDestroyed) return
        renderer.drafts(vm.drafts.value.orEmpty().map { input ->
            WaypointMapPoint(input.position.latitude, input.position.longitude, (input.position.index + 1).toString())
        }, vm.poi.value ?: WaypointPoi())
        renderer.preview(vm.preview.value ?: WaypointPreview())
    }

    override fun onStart() {
        super.onStart()
        vm.onStart()
        page.render()
    }

    override fun onStop() {
        vm.onStop()
        editor.dismiss()
        page.dismiss()
        super.onStop()
    }

    override fun onResume() { super.onResume(); if (hasMapCreated) binding.mapWidget.onResume() }
    override fun onPause() { if (hasMapCreated) binding.mapWidget.onPause(); super.onPause() }
    override fun onSaveInstanceState(outState: Bundle) {
        if (hasMapCreated) binding.mapWidget.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }
    override fun onLowMemory() { super.onLowMemory(); if (hasMapCreated) binding.mapWidget.onLowMemory() }
    override fun onDestroy() {
        isHostDestroyed = true
        editor.dismiss()
        page.dismiss()
        renderer.destroy()
        binding.mapWidget.map?.removeAllOnMapClickListener()
        if (hasMapCreated) binding.mapWidget.onDestroy()
        super.onDestroy()
    }
}
