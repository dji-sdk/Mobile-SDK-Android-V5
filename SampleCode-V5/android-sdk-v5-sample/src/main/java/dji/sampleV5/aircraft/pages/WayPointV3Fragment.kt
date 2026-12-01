package dji.sampleV5.aircraft.pages

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.activityViewModels
import com.dji.wpmzsdk.common.data.HeightMode
import dji.sampleV5.aircraft.databinding.FragWaypointv3PageBinding
import dji.sampleV5.aircraft.models.MissionGlobalModel
import dji.sampleV5.aircraft.models.WayPointV3VM
import dji.sampleV5.aircraft.util.DialogUtil
import dji.sampleV5.aircraft.utils.wpml.WaypointInfoModel
import dji.sdk.keyvalue.key.FlightControllerKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.common.LocationCoordinate2D
import dji.sdk.keyvalue.value.flightcontroller.FlightMode
import dji.sdk.wpmz.value.mission.WaylineLocationCoordinate3D
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.common.utils.GpsUtils
import dji.v5.manager.KeyManager
import dji.v5.manager.aircraft.simulator.SimulatorManager
import dji.v5.manager.aircraft.waypoint3.*
import dji.v5.manager.aircraft.waypoint3.model.*
import dji.v5.utils.common.ContextUtil
import dji.v5.utils.common.DiskUtil
import dji.v5.utils.common.FileUtils
import dji.v5.utils.common.LogPath
import dji.v5.utils.common.LogUtils
import dji.v5.ux.flight.waypoint.WaypointInputMapper
import dji.sampleV5.aircraft.data.MissionUploadStateInfo
import dji.v5.ux.map.MapWidget
import dji.v5.ux.mapkit.core.maps.DJIMap
import dji.v5.ux.mapkit.core.models.DJILatLng
import dji.v5.ux.util.ToastUtils
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import java.io.File
import java.util.UUID

/** Sample UI; mission operations and file/waypoint business are delegated to UXSDK. */
class WayPointV3Fragment : DJIFragment() {
    private val wayPointV3VM: WayPointV3VM by activityViewModels()
    private var binding: FragWaypointv3PageBinding? = null
    private val picker = WaypointFilePicker(this) {
        if (!isSaveBusy) { curMissionPath = it; checkPath() }
    }
    private var mapRenderer: WaypointMapRenderer? = null
    private var editorDialogs: WaypointEditorDialogs? = null
    private val viewSubscriptions = CompositeDisposable()
    private val missionGlobalModel = MissionGlobalModel()
    private val showWaypoints = arrayListOf<WaypointInfoModel>()
    private val interestPoint = WaylineLocationCoordinate3D()
    private var viewGeneration = 0L
    private var selectionGeneration = 0L
    private var isSaveBusy = false
    var curMissionPath = ""
        set(value) {
            if (field != value) selectionGeneration++
            field = value
        }
    val rootDir = File(DiskUtil.getExternalCacheDirPath(ContextUtil.getContext(), "waypoint/"),
        "session-${UUID.randomUUID()}").path
    var curMissionExecuteState: WaypointMissionExecuteState? = null
    var selectWaylines = arrayListOf<Int>()
    private val missionStateListener = WaypointMissionExecuteStateListener { state ->
        binding?.missionExecuteStateTv?.text = "Mission Execute State : ${state.name}"
        curMissionExecuteState = state
        updateSaveBtn()
        if (state == WaypointMissionExecuteState.FINISHED) ToastUtils.showToast("Mission Finished")
        LogUtils.i(LogPath.SAMPLE, "State is ${state.name}")
    }
    private val executingListener = object : WaylineExecutingInfoListener {
        override fun onWaylineExecutingInfoUpdate(executingInfo: WaylineExecutingInfo) {
            binding?.waylineExecuteStateTv?.text = "Wayline Execute Info WaylineID:${executingInfo.waylineID} \n" +
                "WaypointIndex:${executingInfo.currentWaypointIndex} \nMissionName : ${executingInfo.missionFileName}"
        }
        override fun onWaylineExecutingInterruptReasonUpdate(error: IDJIError?) {
            if (error != null) binding?.waylineExecuteStateTv?.text =
                "${binding?.missionExecuteStateTv?.text}\n InterruptReason:${error.errorCode()}"
            LogUtils.e(LogPath.SAMPLE, "interrupt error:${error?.errorCode()}")
        }
    }
    private val actionListener = object : WaypointActionListener {
        override fun onExecutionStart(actionId: Int) { binding?.waypintActionStateTv?.text = "onExecutionStart: $actionId " }
        override fun onExecutionStart(actionGroup: Int, actionId: Int) {
            binding?.waypintActionStateTv?.text = "onExecutionStart:$actionGroup: $actionId "
        }
        override fun onExecutionFinish(actionId: Int, error: IDJIError?) {
            binding?.waypintActionStateTv?.text = "onExecutionFinish: $actionId "
        }
        override fun onExecutionFinish(actionGroup: Int, actionId: Int, error: IDJIError?) {
            binding?.waypintActionStateTv?.text = "onExecutionFinish:$actionGroup: $actionId "
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val viewBinding = FragWaypointv3PageBinding.inflate(inflater, container, false)
        viewGeneration++
        binding = viewBinding
        return viewBinding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prepareMissionData()
        wayPointV3VM.files.initialize(requireContext())
        binding?.let { mapRenderer = WaypointMapRenderer(requireActivity(), it.mapWidget) }
        editorDialogs = WaypointEditorDialogs(requireActivity())
        initMissionButtons()
        initFileButtons()
        initBreakpointButtons()
        initMap(savedInstanceState)
        observeState()
        addListener()
    }

    private fun prepareMissionData() {
        File(rootDir).mkdirs()
        val destination = File(rootDir, "waypointsample.kmz")
        if (!destination.exists()) FileUtils.copyAssetsFile(ContextUtil.getContext(), destination.name, destination.path)
    }

    private fun initMissionButtons() {
        binding?.btnMissionUpload?.setOnClickListener {
            if (isSaveBusy) return@setOnClickListener
            if (showWaypoints.isNotEmpty()) saveKmz(false, true) else uploadMission()
        }
        binding?.btnMissionStart?.setOnClickListener {
            val selectedId = selectedMissionId() ?: return@setOnClickListener
            val mode = wayPointV3VM.getFlightMode()
            if (mode == FlightMode.GO_HOME || mode == FlightMode.AUTO_LANDING) ToastUtils.showToast("Please exit ${mode.name} mode")
            else wayPointV3VM.startMission(selectedId, selectWaylines, completion("startMission"))
        }
        binding?.btnMissionPause?.setOnClickListener { wayPointV3VM.pauseMission(completion("pauseMission")) }
        binding?.btnMissionResume?.setOnClickListener { wayPointV3VM.resumeMission(completion("resumeMission")) }
        binding?.btnMissionStop?.setOnClickListener {
            when {
                curMissionExecuteState == WaypointMissionExecuteState.READY -> ToastUtils.showToast("Mission not start")
                curMissionPath.isEmpty() -> ToastUtils.showToast("curMissionPath is Empty")
                else -> {
                    val selectedId = selectedMissionId() ?: return@setOnClickListener
                    wayPointV3VM.stopMission(selectedId, completion("stopMission"))
                }
            }
        }
        binding?.btnWaylineSelect?.setOnClickListener {
            selectWaylines.clear()
            val ids = wayPointV3VM.getAvailableWaylineIDs(curMissionPath)
            if (ids.isEmpty()) ToastUtils.showToast("No waylines found, please select a KMZ file first")
            else showMultiChoiceDialog(ids)
        }
    }

    private fun initFileButtons() {
        binding?.kmzBtn?.setOnClickListener { picker.show() }
        binding?.btnEditKmz?.setOnClickListener { showEditDialog() }
        binding?.kmzSave?.setOnClickListener { saveKmz(true) }
        binding?.waypointsClear?.setOnClickListener {
            if (isSaveBusy) return@setOnClickListener
            showWaypoints.clear()
            mapRenderer?.clearDrafts()
            updateSaveBtn()
        }
        updateSaveBtn()
    }

    private fun initBreakpointButtons() {
        binding?.btnMissionQuery?.setOnClickListener {
            queryBreakpoint { _, breakpoint ->
                ToastUtils.showLongToast("BreakPointInfo : waypointID-${breakpoint.waypointID} " +
                    "progress:${breakpoint.segmentProgress}  location:${breakpoint.location}")
            }
        }
        binding?.btnBreakpointResume?.setOnClickListener {
            queryBreakpoint { queriedMissionId, breakpoint -> resumeFromBreakPoint(queriedMissionId, breakpoint) }
        }
        binding?.btnMissionResumeWithBp?.setOnClickListener {
            try {
                val breakpoint = WaypointInputMapper.breakPoint(
                    binding?.wpBreakIndex?.text.toString(), binding?.wpBreakProgress?.text.toString(), getResumeType())
                wayPointV3VM.resumeMission(breakpoint, completion("resumeMission with BreakInfo"))
            } catch (error: IllegalArgumentException) { ToastUtils.showToast(error.message ?: "Invalid breakpoint") }
        }
    }

    private fun queryBreakpoint(onSuccess: (String, BreakPointInfo) -> Unit) {
        val generation = viewGeneration
        val queriedMissionId = selectedMissionId() ?: return
        wayPointV3VM.queryBreakPointInfoFromAircraft(queriedMissionId, object : CommonCallbacks.CompletionCallbackWithParam<BreakPointInfo> {
            override fun onSuccess(breakPointInfo: BreakPointInfo?) {
                if (isCurrentView(generation)) breakPointInfo?.let { onSuccess(queriedMissionId, it) }
            }
            override fun onFailure(error: IDJIError) {
                if (isCurrentView(generation)) ToastUtils.showToast("queryBreakPointInfo error $error")
            }
        })
    }

    private fun resumeFromBreakPoint(missionName: String, breakPointInfo: BreakPointInfo) {
        try {
            val index = binding?.wpBreakIndex?.text.toString()
            val progress = binding?.wpBreakProgress?.text.toString()
            if (index.isNotBlank() && progress.isNotBlank()) {
                val override = WaypointInputMapper.breakPoint(index, progress, getResumeType())
                breakPointInfo.waypointID = override.waypointID
                breakPointInfo.segmentProgress = override.segmentProgress
            }
            wayPointV3VM.startMission(missionName, breakPointInfo, completion("resume"))
        } catch (error: IllegalArgumentException) { ToastUtils.showToast(error.message ?: "Invalid breakpoint") }
    }

    private fun selectedMissionId(): String? {
        val path = curMissionPath
        if (!File(path).isFile) {
            ToastUtils.showToast("Please select file")
            return null
        }
        return try {
            wayPointV3VM.missionModel.gateway.missionId(path)
        } catch (error: IllegalArgumentException) {
            // The file can be deleted between validation and SDK filename lookup.
            ToastUtils.showToast("Mission file not found!")
            null
        }
    }
    private fun completion(operation: String) = object : CommonCallbacks.CompletionCallback {
        override fun onSuccess() { ToastUtils.showToast("$operation Success") }
        override fun onFailure(error: IDJIError) { ToastUtils.showToast("$operation Failed ${getErroMsg(error)}") }
    }

    private fun uploadMission() {
        if (!File(curMissionPath).isFile) { ToastUtils.showToast("Mission file not found!"); return }
        if (isSaveBusy) return
        isSaveBusy = true
        updateSaveBtn()
        uploadSavedMission(curMissionPath, viewGeneration)
    }

    private fun saveKmz(shouldShowToast: Boolean, shouldUpload: Boolean = false) {
        if (isSaveBusy || binding == null) return
        isSaveBusy = true
        editorDialogs?.dismiss()
        binding?.waypointAdd?.isChecked = false
        binding?.waypointInterest?.isChecked = false
        updateSaveBtn()
        val generation = viewGeneration
        val selection = selectionGeneration
        val output = File(rootDir, "generate_test.kmz").path
        val drafts = showWaypoints.toList()
        val settings = missionGlobalModel.toSharedSettings()
        // Retain completion across view destruction: do not release busy while the IO write still runs.
        Single.fromCallable { wayPointV3VM.files.generate(output, settings, drafts); output }
            .subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe({ path ->
                if (!isCurrentView(generation) || selection != selectionGeneration) {
                    finishSave()
                    return@subscribe
                }
                curMissionPath = path
                if (shouldShowToast) ToastUtils.showToast("Save Kmz Success Path is : $path")
                if (shouldUpload) uploadSavedMission(path, generation) else finishSave()
            }, { error ->
                finishSave()
                LogUtils.e(LogPath.SAMPLE, "Save mission failed: ${error.message}")
                if (isCurrentView(generation)) ToastUtils.showToast(error.message ?: "Save mission failed")
            })
    }

    private fun uploadSavedMission(path: String, generation: Long) {
        wayPointV3VM.missionModel.gateway.pushKMZFileToAircraft(path,
            object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
                override fun onProgressUpdate(progress: Double) {
                    if (isCurrentView(generation)) wayPointV3VM.missionUploadState.value = MissionUploadStateInfo(updateProgress = progress)
                }
                override fun onSuccess() {
                    finishSave()
                    if (isCurrentView(generation)) wayPointV3VM.missionUploadState.value = MissionUploadStateInfo(tips = "Mission Upload Success")
                }
                override fun onFailure(error: IDJIError) {
                    finishSave()
                    if (isCurrentView(generation)) wayPointV3VM.missionUploadState.value = MissionUploadStateInfo(error = error)
                }
            })
        markWaypoints()
    }

    private fun finishSave() {
        isSaveBusy = false; updateSaveBtn()
    }

    private fun showEditDialog() {
        if (isSaveBusy) return
        val generation = viewGeneration
        if (!File(curMissionPath).isFile) { ToastUtils.showToast("Please upload kmz file"); return }
        val path = curMissionPath
        runFileOperation({ wayPointV3VM.files.readWPML(path) }) { content ->
            DialogUtil.showInputDialog(requireActivity(), "", content, "", false,
                object : CommonCallbacks.CompletionCallbackWithParam<String> {
                    override fun onSuccess(newContent: String?) {
                        if (!isCurrentView(generation) || isSaveBusy) return
                        newContent?.let { replacement ->
                            writeWPML(path, replacement, generation)
                        }
                    }
                    override fun onFailure(error: IDJIError) { LogUtils.e(LogPath.SAMPLE, "show input Dialog Failed ${error.description()}") }
                })
        }
    }

    private fun writeWPML(path: String, content: String, generation: Long) {
        isSaveBusy = true
        editorDialogs?.dismiss()
        updateSaveBtn()
        Single.fromCallable { wayPointV3VM.files.writeWPML(path, content) }
            .subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe({
                finishSave()
                if (isCurrentView(generation)) ToastUtils.showToast("WPML saved")
            }, { error ->
                finishSave()
                LogUtils.e(LogPath.SAMPLE, "WPML write failed: ${error.message}")
                if (isCurrentView(generation)) ToastUtils.showToast(error.message ?: "WPML write failed")
            })
    }

    private fun <T : Any> runFileOperation(operation: () -> T, onSuccess: (T) -> Unit) {
        val generation = viewGeneration
        viewSubscriptions.add(Single.fromCallable(operation).subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread()).subscribe({ if (isCurrentView(generation)) onSuccess(it) }, { error ->
                LogUtils.e(LogPath.SAMPLE, "Waypoint file operation failed: ${error.message}")
                if (isCurrentView(generation)) ToastUtils.showToast(error.message ?: "Waypoint file operation failed")
            }))
    }

    fun checkPath() {
        val selection = ++selectionGeneration
        val path = curMissionPath
        when (File(path).extension.lowercase()) {
            "kml" -> {
                picker.requestWritePermission(path)
                val mode = getHeightMode()
                val output = Environment.getExternalStorageDirectory().toString() +
                    "/DJI/${requireContext().packageName}/KMZ/OutPath/${getName(path)}.kmz"
                runFileOperation({ wayPointV3VM.files.convertKML(path, "", mode) }) { isConverted ->
                    if (selection != selectionGeneration || curMissionPath != path) return@runFileOperation
                    if (isConverted) { curMissionPath = output; ToastUtils.showToast("Trans kml success $output") }
                    else ToastUtils.showToast("Trans kml failed!")
                }
            }
            "kmz" -> { picker.requestWritePermission(path); ToastUtils.showToast("KMZ file path:$path"); markWaypoints() }
            else -> ToastUtils.showToast("Please choose KMZ/KML file")
        }
    }

    fun getName(path: String): String = File(path).nameWithoutExtension
    fun showPermisssionDucument() = picker.requestWritePermission(curMissionPath)

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        picker.onActivityResult(requestCode, if (resultCode == android.app.Activity.RESULT_OK) data else null)
    }

    private fun initMap(savedInstanceState: Bundle?) {
        binding?.spMapSwitch?.adapter = wayPointV3VM.getMapSpinnerAdapter()
        binding?.spMapSwitch?.setSelection(wayPointV3VM.getMapType(context))
        binding?.mapLocate?.setOnClickListener { binding?.mapWidget?.setMapCenterLock(MapWidget.MapCenterLock.AIRCRAFT) }
        binding?.mapWidget?.initMapLibreMap(requireContext()) { it.setMapType(DJIMap.MapType.NORMAL) }
        binding?.mapWidget?.onCreate(savedInstanceState)
        binding?.waypointAdd?.setOnCheckedChangeListener { _, isOpen ->
            if (isOpen) {
                binding?.waypointInterest?.isChecked = false
                binding?.mapWidget?.map?.setOnMapClickListener { location -> showWaypointDialog(location) }
            } else binding?.mapWidget?.map?.removeAllOnMapClickListener()
        }
        binding?.waypointInterest?.setOnCheckedChangeListener { _, isOpen ->
            if (isOpen) {
                binding?.waypointAdd?.isChecked = false
                binding?.mapWidget?.map?.setOnMapClickListener { location ->
                    if (isSaveBusy) return@setOnMapClickListener
                    editorDialogs?.showPoi(location, interestPoint) { mapRenderer?.markDraftPoi(location) }
                    binding?.waypointInterest?.isChecked = false
                }
            } else binding?.mapWidget?.map?.removeAllOnMapClickListener()
        }
        val location = KeyManager.getInstance().getValue(KeyTools.createKey(FlightControllerKey.KeyAircraftLocation), LocationCoordinate2D(0.0, 0.0))
        if (!GpsUtils.isLocationValid(location) && !SimulatorManager.getInstance().isSimulatorEnabled) ToastUtils.showToast("please open simulator")
    }

    private fun showWaypointDialog(location: DJILatLng) {
        if (isSaveBusy) return
        editorDialogs?.showWaypoint(
            WaypointEditorDialogs.EditorState(getCurWaypointIndex(), location, missionGlobalModel, interestPoint)) { waypoint ->
            showWaypoints.add(waypoint)
            showWaypoints()
            updateSaveBtn()
            ToastUtils.showToast("lat${location.latitude} lng${location.longitude}")
        }
    }

    private fun observeState() {
        wayPointV3VM.missionUploadState.observe(viewLifecycleOwner) { upload ->
            val uploadError = upload.error
            binding?.missionUploadStateTv?.text = when {
                uploadError != null -> "Upload State: error:${getErroMsg(uploadError)} "
                upload.tips.isNotEmpty() -> upload.tips
                else -> "Upload State: progress:${upload.updateProgress} "
            }
        }
        viewSubscriptions.add(wayPointV3VM.listenFlightControlState())
        wayPointV3VM.flightControlState.observe(viewLifecycleOwner) { aircraft ->
            binding?.waylineAircraftHeight?.text = String.format("Aircraft Height: %.2f", aircraft.height)
            binding?.waylineAircraftDistance?.text = String.format("Aircraft Distance: %.2f", aircraft.distance)
            binding?.waylineAircraftSpeed?.text = String.format("Aircraft Speed: %.2f", aircraft.speed)
        }
    }

    private fun addListener() {
        wayPointV3VM.addMissionStateListener(missionStateListener)
        wayPointV3VM.addWaylineExecutingInfoListener(executingListener)
        wayPointV3VM.addWaypointActionListener(actionListener)
    }

    private fun isCurrentView(generation: Long) = binding != null && viewGeneration == generation

    fun updateSaveBtn() {
        binding?.kmzSave?.isEnabled = !isSaveBusy && showWaypoints.isNotEmpty()
        binding?.btnMissionUpload?.isEnabled = !isSaveBusy &&
            (curMissionExecuteState == null || curMissionExecuteState == WaypointMissionExecuteState.READY)
        binding?.kmzBtn?.isEnabled = !isSaveBusy
        binding?.btnEditKmz?.isEnabled = !isSaveBusy
        binding?.waypointsClear?.isEnabled = !isSaveBusy
        binding?.waypointAdd?.isEnabled = !isSaveBusy
        binding?.waypointInterest?.isEnabled = !isSaveBusy
    }
    fun getCurWaypointIndex(): Int = showWaypoints.size
    fun showWaypoints() {
        showWaypoints.lastOrNull()?.waylineWaypoint?.location?.let {
            mapRenderer?.markDraft(DJILatLng(it.latitude, it.longitude), getCurWaypointIndex())
        }
    }

    fun showMultiChoiceDialog(waylineids: List<Int>) {
        val ids = waylineids.filter { it >= 0 }
        AlertDialog.Builder(requireActivity()).setTitle("Select Wayline").setPositiveButton("OK", null)
            .setMultiChoiceItems(ids.map { it.toString() }.toTypedArray(), null) { _, index, isSelected ->
                if (isSelected) selectWaylines.add(ids[index]) else selectWaylines.remove(ids[index])
            }.show()
    }

    fun markWaypoints() {
        val selection = selectionGeneration
        val path = curMissionPath
        runFileOperation({ wayPointV3VM.files.parseWaylines(path) }) { waylines ->
            if (selection != selectionGeneration || curMissionPath != path) return@runFileOperation
            waylines.forEach { wayline ->
                mapRenderer?.markLine(wayline.waypoints)
                if (wayPointV3VM.files.containsSpecialActions(wayline)) LogUtils.i(LogPath.WAYPOINT, "kmz contains megaphone or light")
                wayline.waypoints.forEach { waypoint ->
                    mapRenderer?.markWaypoint(DJILatLng(waypoint.location.latitude, waypoint.location.longitude), waypoint.waypointIndex)
                }
            }
        }
    }

    private fun getHeightMode(): HeightMode = when (binding?.heightmode?.getSelectPosition()) {
        1 -> HeightMode.EGM96; 2 -> HeightMode.RELATIVE; else -> HeightMode.WGS84
    }

    private fun getResumeType(): RecoverActionType = when (binding?.resumeType?.getSelectPosition()) {
        1 -> RecoverActionType.GoBackToNextPoint
        2 -> RecoverActionType.GoBackToNextNextPoint
        else -> RecoverActionType.GoBackToRecordPoint
    }

    fun getErroMsg(error: IDJIError): String = error.description().takeUnless { it.isNullOrEmpty() } ?: error.errorCode()
    override fun onPause() { super.onPause(); binding?.mapWidget?.onPause() }
    override fun onResume() { super.onResume(); binding?.mapWidget?.onResume() }

    override fun onDestroyView() {
        viewGeneration++
        wayPointV3VM.removeMissionStateListener(missionStateListener)
        wayPointV3VM.removeWaylineExecutingInfoListener(executingListener)
        wayPointV3VM.removeWaypointActionListener(actionListener)
        viewSubscriptions.clear()
        editorDialogs?.dismiss()
        editorDialogs = null
        wayPointV3VM.cancelListenFlightControlState()
        binding?.mapWidget?.map?.removeAllOnMapClickListener()
        binding?.mapWidget?.onDestroy()
        mapRenderer = null
        binding = null
        super.onDestroyView()
    }
}
