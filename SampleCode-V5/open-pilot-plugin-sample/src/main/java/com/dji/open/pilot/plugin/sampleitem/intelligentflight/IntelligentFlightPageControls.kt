package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.view.View
import android.widget.Button
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.databinding.ActivityIntelligentFlightDemoBinding
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.common.LocationCoordinate3D
import dji.sdk.keyvalue.value.flightcontroller.FlyToMode
import dji.v5.manager.intelligent.flyto.FlyToTarget
import dji.v5.manager.intelligent.poi.POITarget
import dji.v5.ux.flight.intelligent.IntelligentFlightInputMapper
import java.util.Locale

/** UI input selection only; uses every public mission controller without duplicating SDK parameters. */
internal class IntelligentFlightPageControls(
    private val binding: ActivityIntelligentFlightDemoBinding,
    private val vm: IntelligentFlightDemoViewModel,
    private val dialogs: IntelligentFlightDialogs,
    private val map: IntelligentFlightMapHost,
    private val camera: IntelligentFlightCameraHost
) {
    private val operationButtons = mutableListOf<Button>()
    var isMapVisible = true
        private set
    private var isMessageVisible = true

    fun bind() {
        bindCommon()
        bindSpotlight()
        bindPoi()
        bindFlyTo()
        bindSmartTrack()
    }

    private fun bindCommon() {
        binding.btnShowMap.setOnClickListener { showMap() }
        binding.btnShowFpv.setOnClickListener { showFpv() }
        binding.btnHideMsg.setOnClickListener {
            isMessageVisible = !isMessageVisible
            binding.intelligentFlightInfoTv.visibility = if (isMessageVisible) View.VISIBLE else View.INVISIBLE
        }
        bindOperation(binding.btnStartAutoSensing) { vm.model.autoSensing.startAutoSensing() }
        bindOperation(binding.btnStopAutoSensing) { vm.model.autoSensing.stopAutoSensing() }
        bindOperation(binding.btnSelectIntelligentModel) {
            choose(R.string.if_select_model, vm.model.intelligentModels.value.orEmpty().map { it.modelIndex }) {
                vm.model.autoSensing.selectIntelligentModel(it)
            }
        }
        bindOperation(binding.btnSelectCamera) {
            choose(R.string.if_select_camera, listOf(ComponentIndexType.LEFT_OR_MAIN, ComponentIndexType.RIGHT,
                ComponentIndexType.UP, ComponentIndexType.FPV), camera::selectCamera)
        }
        bindOperation(binding.btnSelectLens) {
            choose(R.string.if_select_lens, listOf(CameraVideoStreamSourceType.WIDE_CAMERA,
                CameraVideoStreamSourceType.ZOOM_CAMERA, CameraVideoStreamSourceType.INFRARED_CAMERA), camera::selectLens)
        }
    }

    private fun bindSpotlight() {
        bindOperation(binding.btnStartSpotlightForIndustry) { selectAutoTarget() }
        bindOperation(binding.btnEnterSpotlightMode) { vm.model.spotlight.enterSpotLightMode() }
        bindOperation(binding.btnExitSpotlightMode) { vm.model.spotlight.exitSpotLightMode() }
        bindOperation(binding.btnStartSpotlightForConsume) { vm.model.spotlight.startSpotlight() }
        bindOperation(binding.btnStopSpotlight) { vm.model.spotlight.stopSpotlight() }
        bindOperation(binding.btnSelectAutoTarget) { selectAutoTarget() }
        bindOperation(binding.btnConfirmTarget) { vm.model.spotlight.confirmTarget() }
    }

    private fun selectAutoTarget() {
        choose(R.string.if_select_auto_target, targetIndexes()) { vm.model.spotlight.selectAutoTarget(it) }
    }

    private fun bindPoi() {
        bindOperation(binding.btnStartPoiMissionForIndustry) {
            selectPoint { location -> vm.model.poi.startPOIMission(POITarget().apply { targetLocation = location }) }
        }
        bindOperation(binding.btnStartPoiMissionForConsume) { vm.model.poi.startPOIMission(POITarget()) }
        bindOperation(binding.btnStopPoiMission) { vm.model.poi.stopPOIMission() }
        bindOperation(binding.btnUpdatePoiMissionTarget) {
            choose(R.string.if_update_poi, targetIndexes()) { index ->
                vm.model.poi.updatePOIMissionTarget(POITarget().apply { this.index = index })
            }
        }
        bindOperation(binding.btnLockPoiCircularVelocity) {
            choose(R.string.if_lock_velocity, listOf(true, false)) { vm.model.poi.lockCircularVelocity(it) }
        }
        bindOperation(binding.btnLockPoiGimbalPitch) {
            choose(R.string.if_lock_pitch, listOf(true, false)) { vm.model.poi.lockGimbalPitch(it) }
        }
        bindOperation(binding.btnSetPoiCircleSpeed) {
            choose(R.string.if_circle_speed, IntelligentFlightInputMapper.circleSpeeds) { vm.model.poi.updatePOICircleSpeed(it) }
        }
    }

    private fun bindFlyTo() {
        bindOperation(binding.btnStartFlyToMission) { selectFlyToTarget { vm.model.flyTo.startFlyTo(it) } }
        bindOperation(binding.btnStopFlyToMission) { vm.model.flyTo.stopFlyTo() }
        bindOperation(binding.btnUpdateFlyToMission) { selectFlyToTarget { vm.model.flyTo.updateFlyToTarget(it) } }
        bindOperation(binding.btnSetFlyToMode) {
            choose(R.string.if_fly_to_mode, listOf(FlyToMode.SET_HEIGHT, FlyToMode.SMART_HEIGHT)) { vm.model.flyTo.setFlyToMode(it) }
        }
        bindOperation(binding.btnSetFlyToHeight) {
            dialogs.input(R.string.if_fly_to_height, "50") { text ->
                val height = text.trim().toIntOrNull()
                if (height == null) false else { vm.execute { vm.model.flyTo.setFlyToHeight(height) }; true }
            }
        }
    }

    private fun bindSmartTrack() {
        bindOperation(binding.btnStartSmartTrack) { vm.model.smartTrack.startSmartTrack() }
        bindOperation(binding.btnStopSmartTrack) { vm.model.smartTrack.stopSmartTrack() }
        bindOperation(binding.btnSelectSmartTrackIndex) {
            choose(R.string.if_track_index, targetIndexes()) { vm.model.smartTrack.selectTrackingTarget(it) }
        }
    }

    private fun targetIndexes() = vm.model.autoSensingInfo.value?.targets.orEmpty().map { it.targetIndex }

    private fun selectPoint(onConfirm: (LocationCoordinate3D) -> Unit) {
        val points = map.pinPoints.toList()
        if (points.isEmpty()) { dialogs.notify(R.string.if_no_point); return }
        val labels = points.mapIndexed { index, point ->
            String.format(Locale.US, "%d: lat:%.3f\nlng:%.3f", index + 1, point.latitude, point.longitude)
        }
        dialogs.choose(R.string.if_select_point, labels.indices.toList().map { PointChoice(it, labels[it]) }) { choice ->
            vm.execute {
                val point = points[choice.index]
                onConfirm(LocationCoordinate3D(point.latitude, point.longitude, point.altitude))
            }
        }
    }

    private fun selectFlyToTarget(onConfirm: (FlyToTarget) -> Unit) {
        selectPoint { location ->
            dialogs.input(R.string.if_fly_to_input, IntelligentFlightInputMapper.DEFAULT_FLY_TO_INPUT) { text ->
                val input = IntelligentFlightInputMapper.parseFlyToInput(text)
                if (input == null) false else {
                    vm.execute { onConfirm(IntelligentFlightInputMapper.createFlyToTarget(location, input)) }
                    true
                }
            }
        }
    }

    private fun <T> choose(title: Int, choices: List<T>, onConfirm: (T) -> Unit) {
        dialogs.choose(title, choices) { selection -> vm.execute { onConfirm(selection) } }
    }

    private fun bindOperation(button: Button, operation: () -> Unit) {
        operationButtons.add(button)
        button.setOnClickListener { vm.execute(operation) }
    }

    fun renderConnection() {
        val canOperate = vm.canOperate.value != false
        operationButtons.forEach { button -> button.isEnabled = canOperate; button.alpha = if (canOperate) 1f else 0.5f }
        if (!canOperate) dialogs.dismiss()
    }

    fun showMap() {
        isMapVisible = true
        binding.mapWidget.visibility = View.VISIBLE
        binding.svCamera.visibility = View.INVISIBLE
        binding.overLayerView.visibility = View.INVISIBLE
        binding.waypointAdd.visibility = View.VISIBLE
    }

    fun showFpv() {
        isMapVisible = false
        binding.mapWidget.visibility = View.INVISIBLE
        binding.svCamera.visibility = View.VISIBLE
        binding.overLayerView.visibility = View.VISIBLE
        binding.waypointAdd.visibility = View.INVISIBLE
        camera.updatePreview()
    }

    private data class PointChoice(val index: Int, val label: String) {
        override fun toString() = label
    }
}
