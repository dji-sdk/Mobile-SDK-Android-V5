package dji.sampleV5.aircraft.pages

import android.app.AlertDialog
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import androidx.fragment.app.FragmentActivity
import com.dji.wpmzsdk.common.utils.kml.model.WaypointActionType
import dji.sampleV5.aircraft.R
import dji.sampleV5.aircraft.models.MissionGlobalModel
import dji.sampleV5.aircraft.utils.wpml.WaypointInfoModel
import dji.sdk.wpmz.value.mission.*
import dji.v5.ux.accessory.DescSpinnerCell
import dji.v5.ux.flight.waypoint.*
import dji.v5.ux.mapkit.core.models.DJILatLng
import dji.v5.ux.util.ToastUtils

/** Sample-owned waypoint dialog rendering and form collection. */
internal class WaypointEditorDialogs(private val activity: FragmentActivity) {
    private val dialogs = mutableListOf<AlertDialog>()

    private fun createDialog(): AlertDialog = AlertDialog.Builder(activity).create().also { dialog ->
        dialogs.add(dialog)
        dialog.setOnDismissListener { dialogs.remove(dialog) }
    }

    fun dismiss() {
        dialogs.toList().forEach { it.dismiss() }
        dialogs.clear()
    }
    data class EditorState(
        val index: Int,
        val location: DJILatLng,
        val settings: MissionGlobalModel,
        val interestPoint: WaylineLocationCoordinate3D
    )

    fun showWaypoint(state: EditorState, onAdded: (WaypointInfoModel) -> Unit) {
        val dialog = createDialog()
        val view = View.inflate(activity, R.layout.dialog_add_waypoint, null)
        dialog.setView(view)
        bindActions(view)
        initializeFields(view, state)
        view.findViewById<Button>(R.id.btn_add).setOnClickListener {
            try {
                val input = collectInput(view, state)
                val draft = WaypointInputMapper.map(input)
                val settings = WaypointInputMapper.mapSettings(input.settings)
                state.settings.globalSpeed = settings.globalSpeed
                state.settings.finishAction = settings.finishAction
                state.settings.lostAction = settings.lostAction
                onAdded(WaypointInfoModel().apply {
                    waylineWaypoint = draft.waylineWaypoint
                    actionInfos = draft.actionInfos
                })
                dialog.dismiss()
            } catch (error: IllegalArgumentException) {
                ToastUtils.showToast(error.message ?: "Invalid waypoint input")
            }
        }
        view.findViewById<Button>(R.id.btn_cancel).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun initializeFields(view: View, state: EditorState) {
        view.findViewById<EditText>(R.id.global_speed).setText(state.settings.globalSpeed.toString())
        view.findViewById<DescSpinnerCell>(R.id.mission_finish_type).select(state.settings.finishAction.value())
        view.findViewById<DescSpinnerCell>(R.id.lost_action).select(state.settings.lostAction.value())
        view.findViewById<EditText>(R.id.poi_longitude).setText(state.interestPoint.longitude.toString())
        view.findViewById<EditText>(R.id.poi_latitude).setText(state.interestPoint.latitude.toString())
        view.findViewById<EditText>(R.id.poi_height).setText(state.interestPoint.altitude.toString())
    }

    private fun bindActions(view: View) {
        bindActionValue(view.findViewById(R.id.action_type), view.findViewById(R.id.action_value))
        val secondary = view.findViewById<DescSpinnerCell>(R.id.action_type1)
        bindActionValue(secondary, view.findViewById(R.id.action_value1))
        view.findViewById<Button>(R.id.show_multiAction).setOnClickListener {
            secondary.visibility = if (secondary.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
    }

    private fun bindActionValue(spinner: DescSpinnerCell, value: EditText) {
        spinner.addOnItemSelectedListener(object : DescSpinnerCell.OnItemSelectedListener {
            override fun onItemSelected(position: Int) {
                val action = actionType(position)
                value.visibility = if (action == WaypointActionType.CAMERA_ZOOM || action == WaypointActionType.STAY) {
                    View.VISIBLE
                } else View.GONE
            }
        })
    }

    private fun text(view: View, id: Int): String = view.findViewById<EditText>(id).text.toString()
    private fun selection(view: View, id: Int): Int = view.findViewById<DescSpinnerCell>(id).getSelectPosition()

    private fun collectInput(view: View, state: EditorState): WaypointFormInput {
        val globalSpeed = text(view, R.id.global_speed)
        val actions = mutableListOf(WaypointActionInput(actionType(selection(view, R.id.action_type)), text(view, R.id.action_value)))
        if (view.findViewById<DescSpinnerCell>(R.id.action_type1).visibility == View.VISIBLE) {
            actions.add(WaypointActionInput(actionType(selection(view, R.id.action_type1)), text(view, R.id.action_value1)))
        }
        val speed = if (view.findViewById<CheckBox>(R.id.cb_use_global_speed).isChecked) globalSpeed else text(view, R.id.et_speed)
        return WaypointFormInput(
            WaypointPositionInput(state.index, state.location.latitude, state.location.longitude, text(view, R.id.et_height), speed),
            WaypointHeadingInput(
                WaylineWaypointYawMode.find(selection(view, R.id.aircraft_heading_mode)),
                text(view, R.id.aircraft_heading_angle), text(view, R.id.poi_latitude),
                text(view, R.id.poi_longitude), text(view, R.id.poi_height)
            ),
            WaypointGimbalInput(WaylineWaypointGimbalHeadingMode.find(selection(view, R.id.gimbal_heading_mode)), text(view, R.id.gimbal_heading_angle)),
            WaypointSettingsInput(globalSpeed, WaylineFinishedAction.find(selection(view, R.id.mission_finish_type)),
                WaylineExitOnRCLostAction.find(selection(view, R.id.lost_action))),
            actions
        )
    }

    private fun actionType(position: Int): WaypointActionType = when (position) {
        1 -> WaypointActionType.START_RECORD
        2 -> WaypointActionType.STOP_RECORD
        3 -> WaypointActionType.GIMBAL_PITCH
        4 -> WaypointActionType.CAMERA_ZOOM
        5 -> WaypointActionType.STAY
        6 -> WaypointActionType.ROTATE_AIRCRAFT
        else -> WaypointActionType.START_TAKE_PHOTO
    }

    fun showPoi(location: DJILatLng, interestPoint: WaylineLocationCoordinate3D, onAdded: () -> Unit) {
        val dialog = createDialog()
        val view = View.inflate(activity, R.layout.dialog_add_poipoint, null)
        dialog.setView(view)
        view.findViewById<Button>(R.id.btn_add).setOnClickListener {
            try {
                val height = WaypointInputMapper.number(text(view, R.id.poi_height), "POI height")
                interestPoint.longitude = location.longitude
                interestPoint.latitude = location.latitude
                interestPoint.altitude = height
                onAdded()
                dialog.dismiss()
            } catch (error: IllegalArgumentException) {
                ToastUtils.showToast(error.message ?: "Invalid POI height")
            }
        }
        view.findViewById<Button>(R.id.btn_cancel).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
}
