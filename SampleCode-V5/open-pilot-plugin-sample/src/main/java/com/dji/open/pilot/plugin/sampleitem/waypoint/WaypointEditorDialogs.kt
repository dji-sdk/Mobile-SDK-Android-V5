package com.dji.open.pilot.plugin.sampleitem.waypoint

import android.app.AlertDialog
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import com.dji.open.pilot.plugin.R
import com.dji.wpmzsdk.common.utils.kml.model.WaypointActionType
import dji.sdk.wpmz.value.mission.*
import dji.v5.ux.accessory.DescSpinnerCell
import dji.v5.ux.flight.waypoint.*
import dji.v5.ux.mapkit.core.models.DJILatLng

/** Uses the original Sample forms; coordinates come only from the map tap. */
internal class WaypointEditorDialogs(private val activity: FragmentActivity, private val vm: WaypointDemoViewModel) {
    private val dialogs = mutableListOf<AlertDialog>()

    fun waypoint(location: DJILatLng) {
        if (!canOpen()) return
        val view = View.inflate(activity, R.layout.dialog_add_waypoint, null)
        val dialog = create(view)
        val settings = vm.settings
        val point = vm.poi.value ?: WaypointPoi()
        view.findViewById<EditText>(R.id.global_speed).setText(settings.globalSpeed)
        view.findViewById<DescSpinnerCell>(R.id.mission_finish_type).select(settings.finishAction.value())
        view.findViewById<DescSpinnerCell>(R.id.lost_action).select(settings.lostAction.value())
        view.findViewById<EditText>(R.id.poi_longitude).setText(point.longitude.toString())
        view.findViewById<EditText>(R.id.poi_latitude).setText(point.latitude.toString())
        view.findViewById<EditText>(R.id.poi_height).setText(point.height.toString())
        bindActions(view)
        bindSave(view, dialog, R.id.btn_add) { vm.addOrReplace(collect(view, location)) }
        view.findViewById<Button>(R.id.btn_cancel).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun bindActions(view: View) {
        val primary = view.findViewById<DescSpinnerCell>(R.id.action_type)
        val primaryValue = view.findViewById<EditText>(R.id.action_value)
        val secondary = view.findViewById<DescSpinnerCell>(R.id.action_type1)
        val secondaryValue = view.findViewById<EditText>(R.id.action_value1)
        fun updatePrimary(position: Int) {
            primaryValue.visibility = if (needsValue(position)) View.VISIBLE else View.GONE
        }
        fun updateSecondary(position: Int) {
            secondaryValue.visibility = if (secondary.visibility == View.VISIBLE && needsValue(position)) View.VISIBLE else View.GONE
        }
        primary.addOnItemSelectedListener(object : DescSpinnerCell.OnItemSelectedListener {
            override fun onItemSelected(position: Int) = updatePrimary(position)
        })
        secondary.addOnItemSelectedListener(object : DescSpinnerCell.OnItemSelectedListener {
            override fun onItemSelected(position: Int) = updateSecondary(position)
        })
        view.findViewById<Button>(R.id.show_multiAction).setOnClickListener {
            secondary.visibility = if (secondary.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            updateSecondary(secondary.getSelectPosition())
        }
        updatePrimary(primary.getSelectPosition())
        updateSecondary(secondary.getSelectPosition())
    }

    private fun needsValue(position: Int): Boolean = actionType(position).let {
        it == WaypointActionType.CAMERA_ZOOM || it == WaypointActionType.STAY
    }

    private fun collect(view: View, location: DJILatLng): WaypointFormInput {
        val globalSpeed = text(view, R.id.global_speed)
        val speed = if (view.findViewById<CheckBox>(R.id.cb_use_global_speed).isChecked) globalSpeed else text(view, R.id.et_speed)
        val actions = mutableListOf(WaypointActionInput(actionType(selection(view, R.id.action_type)), text(view, R.id.action_value)))
        if (view.findViewById<DescSpinnerCell>(R.id.action_type1).visibility == View.VISIBLE) {
            actions.add(WaypointActionInput(actionType(selection(view, R.id.action_type1)), text(view, R.id.action_value1)))
        }
        return WaypointFormInput(
            WaypointPositionInput(vm.drafts.value.orEmpty().size, location.latitude, location.longitude, text(view, R.id.et_height), speed),
            WaypointHeadingInput(WaylineWaypointYawMode.find(selection(view, R.id.aircraft_heading_mode)),
                text(view, R.id.aircraft_heading_angle), text(view, R.id.poi_latitude), text(view, R.id.poi_longitude), text(view, R.id.poi_height)),
            WaypointGimbalInput(WaylineWaypointGimbalHeadingMode.find(selection(view, R.id.gimbal_heading_mode)), text(view, R.id.gimbal_heading_angle)),
            WaypointSettingsInput(globalSpeed, WaylineFinishedAction.find(selection(view, R.id.mission_finish_type)),
                WaylineExitOnRCLostAction.find(selection(view, R.id.lost_action))), actions
        )
    }

    fun poi(location: DJILatLng) {
        if (!canOpen()) return
        val view = View.inflate(activity, R.layout.dialog_add_poipoint, null)
        val dialog = create(view)
        bindSave(view, dialog, R.id.btn_add) {
            vm.updatePoi(WaypointPoi(location.latitude, location.longitude,
                WaypointInputMapper.number(text(view, R.id.poi_height), "POI height"), true))
        }
        view.findViewById<Button>(R.id.btn_cancel).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    fun wpml(document: WaypointTextDocument) {
        if (!canOpen()) return
        val view = View.inflate(activity, R.layout.dialog_param_input, null)
        view.setBackgroundColor(androidx.core.content.ContextCompat.getColor(activity, R.color.gray))
        val dialog = create(view)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setCancelable(false)
        view.findViewById<TextView>(R.id.title).text = ""
        view.findViewById<EditText>(R.id.input).setText(document.content)
        bindSave(view, dialog, R.id.confirm) { vm.writeText(document, text(view, R.id.input)) }
        view.findViewById<Button>(R.id.cancel).setOnClickListener { dialog.dismiss() }
        dialog.show()
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, activity.resources.displayMetrics.heightPixels * 4 / 5)
    }

    private fun create(view: View) = AlertDialog.Builder(activity).setView(view).create().also { dialog ->
        dialogs.add(dialog)
        dialog.setOnDismissListener { dialogs.remove(dialog) }
    }

    private fun bindSave(view: View, dialog: AlertDialog, buttonId: Int, save: () -> Unit) {
        view.findViewById<Button>(buttonId).setOnClickListener {
            if (!vm.canEdit()) return@setOnClickListener
            try { save(); dialog.dismiss() } catch (error: IllegalArgumentException) {
                vm.fileStatus.value = WaypointMessage(R.string.wp_failure, listOf(error.message.orEmpty()))
                view.findViewById<Button>(buttonId).error = error.message
            }
        }
    }

    private fun text(view: View, id: Int) = view.findViewById<EditText>(id).text.toString()
    private fun selection(view: View, id: Int) = view.findViewById<DescSpinnerCell>(id).getSelectPosition()
    private fun actionType(position: Int) = when (position) {
        1 -> WaypointActionType.START_RECORD
        2 -> WaypointActionType.STOP_RECORD
        3 -> WaypointActionType.GIMBAL_PITCH
        4 -> WaypointActionType.CAMERA_ZOOM
        5 -> WaypointActionType.STAY
        6 -> WaypointActionType.ROTATE_AIRCRAFT
        else -> WaypointActionType.START_TAKE_PHOTO
    }

    private fun canOpen() = vm.canEdit() && dialogs.isEmpty() && !activity.isFinishing && !activity.isDestroyed &&
        activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    fun dismiss() { dialogs.toList().forEach { it.dismiss() }; dialogs.clear() }
}
