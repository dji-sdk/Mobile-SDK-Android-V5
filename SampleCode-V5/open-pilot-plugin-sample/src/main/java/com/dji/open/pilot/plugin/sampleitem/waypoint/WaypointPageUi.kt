package com.dji.open.pilot.plugin.sampleitem.waypoint

import android.app.AlertDialog
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.databinding.ActivityWaypointDemoBinding
import dji.v5.manager.aircraft.waypoint3.model.RecoverActionType
import dji.v5.ux.flight.waypoint.WaypointInputMapper
import java.util.Locale

/** Sample-style controls and status overlays. */
internal class WaypointPageUi(
    private val activity: FragmentActivity,
    private val binding: ActivityWaypointDemoBinding,
    private val vm: WaypointDemoViewModel
) {
    private var idsDialog: AlertDialog? = null

    init {
        styleSpinner(binding.resumeType, R.array.wp_sample_resume_type)
        styleSpinner(binding.heightmode, R.array.wp_sample_height_mode)
    }

    private fun styleSpinner(cell: dji.v5.ux.accessory.DescSpinnerCell, entriesRes: Int) {
        val spinner = cell.findViewById<Spinner>(dji.v5.ux.R.id.spinner)
        val entries = activity.resources.getStringArray(entriesRes)
        val selectedPosition = cell.getSelectPosition()
        val adapter = object : ArrayAdapter<String>(activity, R.layout.item_spinner_antd, entries) {
            override fun getDropDownView(
                position: Int,
                convertView: View?,
                parent: ViewGroup
            ): View {
                val view = super.getDropDownView(position, convertView, parent) as TextView
                val isSelected = spinner.selectedItemPosition == position
                if (isSelected) view.setBackgroundColor(android.graphics.Color.parseColor("#E6F7FF"))
                else view.setBackgroundResource(R.drawable.bg_spinner_item_selector)
                view.setTextColor(
                    ContextCompat.getColor(
                        activity,
                        if (isSelected) R.color.uxsdk_blue_2 else R.color.top_bar_title
                    )
                )
                return view
            }
        }
        adapter.setDropDownViewResource(R.layout.item_spinner_dropdown_antd)
        spinner.setBackgroundResource(R.drawable.bg_spinner_antd_selector)
        spinner.setPopupBackgroundResource(R.drawable.bg_spinner_popup_antd)
        spinner.layoutParams = spinner.layoutParams.apply {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = (32 * activity.resources.displayMetrics.density).toInt()
        }
        spinner.adapter = adapter
        spinner.setSelection(selectedPosition)
    }

    fun guarded(action: () -> Unit) {
        try {
            action()
        } catch (error: IllegalArgumentException) {
            vm.fileStatus.value =
                WaypointMessage(R.string.wp_failure, listOf(error.message.orEmpty()))
        }
    }

    fun collectBreakpoint() = WaypointInputMapper.breakPoint(
        binding.wpBreakIndex.text.toString(), binding.wpBreakProgress.text.toString(),
        listOf(
            RecoverActionType.GoBackToRecordPoint, RecoverActionType.GoBackToNextPoint,
            RecoverActionType.GoBackToNextNextPoint
        )[binding.resumeType.getSelectPosition()]
    )

    fun restartOverride() =
        if (binding.wpBreakIndex.text.isNotEmpty() && binding.wpBreakProgress.text.isNotEmpty()) {
            collectBreakpoint()
        } else null

    fun selectIDs(request: Pair<WaypointFileSnapshot, List<Int>>) {
        if (!vm.canEdit() || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
            activity.isFinishing || activity.isDestroyed
        ) return
        val (snapshot, ids) = request
        if (ids.isEmpty()) {
            vm.fileStatus.value = WaypointMessage(R.string.wp_no_waylines)
            return
        }
        dismiss()
        val checked = BooleanArray(ids.size)
        idsDialog = AlertDialog.Builder(activity).setTitle(R.string.wp_select_ids)
            .setMultiChoiceItems(
                ids.map(Int::toString).toTypedArray(),
                checked
            ) { _, index, isChecked ->
                checked[index] = isChecked
                vm.setIDs(ids.filterIndexed { position, _ -> checked[position] }, snapshot)
            }.setPositiveButton(android.R.string.ok, null).create().also { it.show() }
    }

    fun render() {
        renderControls()
        renderMissionState()
        renderAircraftUpload()
        renderExecution()
        renderActions()
        renderTelemetry()
        renderFileStatus()
    }

    fun renderMissionState() {
        val unknown = activity.getString(R.string.wp_unknown)
        updateText(binding.missionExecuteStateTv,
            "Mission Execute State : ${vm.controls.missionState.value?.name ?: unknown}")
    }

    fun renderAircraftUpload() {
        updateText(binding.missionUploadStateTv,
            "Upload State: ${vm.controls.aircraftUploadStatus.value?.render(activity).orEmpty()}")
    }

    fun renderExecution() {
        val controls = vm.controls
        val executionInfo =
            "Wayline Execute Info: ${controls.executingStatus.value?.render(activity).orEmpty()}"
        val interruption = controls.interruptionStatus.value
        val executionText = if (interruption == null) executionInfo else
            "$executionInfo\n${
                activity.getString(
                    R.string.wp_interruption_reason,
                    interruption.render(activity)
                )
            }"
        updateText(binding.waylineExecuteStateTv, executionText)
    }

    fun renderActions() {
        updateText(binding.waypintActionStateTv,
            "Waypoint Action State: ${vm.controls.actionStatus.value?.render(activity).orEmpty()}")
    }

    fun renderTelemetry() {
        val aircraft = vm.model.flightControlState.value
        updateText(binding.waylineAircraftHeight,
            "Aircraft Height: ${formatTelemetry(aircraft?.height, "m")}")
        updateText(binding.waylineAircraftDistance,
            "Aircraft Distance: ${formatTelemetry(aircraft?.distance, "m")}")
        updateText(binding.waylineAircraftSpeed,
            "Aircraft Speed: ${formatTelemetry(aircraft?.speed, "m/s")}")
    }

    fun renderFileStatus() {
        val controls = vm.controls
        val fileText = listOf(
            vm.selectedFile.value?.name.orEmpty(),
            vm.fileStatus.value?.render(activity).orEmpty(),
            activity.getString(R.string.wp_pilot_import_status,
                controls.pilotImportStatus.value?.render(activity).orEmpty()),
            "IDs: ${vm.selectedIDs.joinToString()}",
            controls.taskStatus.value?.render(activity).orEmpty()
        ).joinToString("\n")
        updateText(binding.fileStatusTv, fileText)
    }

    fun renderControls() {
        val canEdit = vm.canEdit()
        val hasFile = vm.selectedFile.value != null
        val hasDrafts = vm.drafts.value.orEmpty().isNotEmpty()
        listOf(
            binding.kmzBtn, binding.waypointsClear, binding.waypointAdd, binding.waypointInterest,
            binding.heightmode, binding.resumeType, binding.wpBreakIndex, binding.wpBreakProgress
        ).forEach { enable(it, canEdit) }
        enable(binding.btnEditKmz, canEdit && hasFile)
        enable(binding.importPilot, vm.canImportToPilot())
        enable(binding.kmzSave, canEdit && hasDrafts)
        enable(binding.btnWaylineSelect, canEdit && hasFile)
        listOf(
            binding.btnMissionPause,
            binding.btnMissionResume,
            binding.btnMissionResumeWithBp
        ).forEach { enable(it, canEdit) }
        enable(binding.btnMissionQuery, canEdit && hasFile)
        enable(
            binding.btnMissionUpload,
            canEdit && (hasFile || hasDrafts) && vm.controls.canUploadAircraft()
        )
        enable(binding.btnMissionStart, canEdit && hasFile && vm.controls.canStartMission())
        enable(binding.btnBreakpointResume, canEdit && hasFile && vm.controls.canStartMission())
        enable(binding.btnMissionStop, canEdit && hasFile && vm.controls.canStopMission())
    }

    private fun formatTelemetry(value: Double?, unit: String): String =
        if (value == null || !value.isFinite()) "—" else String.format(
            Locale.getDefault(),
            "%.1f %s",
            value,
            unit
        )

    private fun enable(view: View, canUse: Boolean) {
        if (view.isEnabled != canUse) view.isEnabled = canUse
    }

    private fun updateText(view: TextView, text: String) {
        if (view.text.toString() != text) view.text = text
    }

    fun dismiss() {
        idsDialog?.dismiss(); idsDialog = null
    }
}
