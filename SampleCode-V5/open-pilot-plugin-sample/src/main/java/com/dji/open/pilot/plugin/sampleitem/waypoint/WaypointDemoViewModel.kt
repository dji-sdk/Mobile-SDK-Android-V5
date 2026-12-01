package com.dji.open.pilot.plugin.sampleitem.waypoint

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import dji.open.pilot.client.manager.ServerState
import dji.v5.ux.flight.waypoint.*
import com.dji.open.pilot.plugin.R
import com.dji.wpmzsdk.common.data.HeightMode
import dji.v5.manager.aircraft.waypoint3.model.BreakPointInfo
import java.io.File

/** Page-owned state. No Activity, map or view is retained across recreation. */
class WaypointDemoViewModel(application: Application) : AndroidViewModel(application) {
    val model = WaypointMissionModel()
    val controls = WaypointTaskController(model)
    val workspace = WaypointWorkspace(application, model)
    val selectedFile = MutableLiveData<File?>()
    val preview = MutableLiveData(WaypointPreview())
    val drafts = MutableLiveData<List<WaypointFormInput>>(emptyList())
    val poi = MutableLiveData(WaypointPoi())
    val fileStatus = MutableLiveData(WaypointMessage(R.string.wp_select_hint))
    val wpml = MutableLiveData<WaypointTextDocument?>()
    val idsRequest = MutableLiveData<Pair<WaypointFileSnapshot, List<Int>>?>()
    val shouldExitAddMode = MutableLiveData(false)
    val isPreparingUpload = MutableLiveData(false)
    val isPreparingPilotImport = MutableLiveData(false)
    var settings = WaypointSettingsInput()
        private set
    var selectedIDs = emptyList<Int>()
        private set
    private var fileRevision = 0L
    private var pageGeneration = 0L
    private var isStarted = false
    private var serverState: ServerState? = null
    private var pendingDocument: Pair<android.net.Uri, HeightMode>? = null
    private var pendingFileDelivery: (() -> Unit)? = null
    private var pilotImportRequest: PilotImportRequest? = null
    private var connectionSource: LiveData<ServerState>? = null
    private val connectionObserver = Observer<ServerState> { onServerState(it) }

    fun bindServerState(source: LiveData<ServerState>) {
        // Actual Pilot disconnects must invalidate operations even while the Activity is stopped.
        if (connectionSource === source) return
        connectionSource?.removeObserver(connectionObserver)
        connectionSource = source
        source.observeForever(connectionObserver)
    }

    fun onStart() {
        if (isStarted) return
        isStarted = true
        pageGeneration++
        controls.connect(serverState == null || serverState == ServerState.CONNECTED)
        controls.attach()
        pendingFileDelivery?.let { delivery ->
            pendingFileDelivery = null
            delivery()
        }
        drainPilotImport()
        drainPendingDocument()
    }

    fun onServerState(state: ServerState?) {
        if (state != serverState) pageGeneration++
        serverState = state
        controls.connect(state == null || state == ServerState.CONNECTED)
        pilotImportRequest?.let { request ->
            if (!controls.isOperationCurrent(request.connectionGeneration)) {
                finishPilotPreparation(WaypointMessage(R.string.wp_disconnected))
            }
        }
        if (isStarted) controls.attach()
    }

    fun onStop() {
        isStarted = false
        pageGeneration++
        controls.detach()
        wpml.value = null
        idsRequest.value = null
    }

    fun canEdit(): Boolean = isStarted && workspace.isBusy.value != true && controls.isBusy.value != true &&
        isPreparingUpload.value != true && isPreparingPilotImport.value != true

    fun canImportToPilot(): Boolean = canEdit() && serverState == ServerState.CONNECTED

    fun addOrReplace(input: WaypointFormInput) {
        if (!canEdit()) return
        WaypointInputMapper.map(input)
        settings = input.settings
        val updated = drafts.value.orEmpty().toMutableList()
        updated.add(input)
        drafts.value = updated.toList()
    }

    fun updatePoi(point: WaypointPoi) {
        if (!canEdit()) return
        require(point.latitude in -90.0..90.0 && point.longitude in -180.0..180.0 && point.height.isFinite())
        poi.value = point
    }

    fun clearDrafts() {
        if (!canEdit()) return
        drafts.value = emptyList()
        poi.value = WaypointPoi()
    }

    fun setIDs(ids: List<Int>, snapshot: WaypointFileSnapshot) {
        if (canEdit() && isCurrent(snapshot)) {
            selectedIDs = ids.toList()
            fileStatus.value = WaypointMessage(R.string.wp_ids_selected, listOf(selectedIDs.joinToString()))
        }
    }

    fun requestIDs() {
        val snapshot = snapshot() ?: return
        runFile({ model.gateway.getAvailableWaylineIDs(snapshot.file.path).filter { it >= 0 } }) { ids ->
            if (isCurrent(snapshot)) {
                selectedIDs = emptyList()
                fileStatus.value = WaypointMessage(R.string.wp_select_ids)
                idsRequest.value = snapshot to ids
            }
        }
    }

    fun selectUri(uri: android.net.Uri, mode: HeightMode) {
        if (!canEdit()) { pendingDocument = uri to mode; return }
        runFile({
            val file = workspace.importUri(uri, mode)
            file to parseFile(file)
        }) { (file, parsed) -> select(file, parsed) }
    }

    fun saveDrafts() {
        val inputs = drafts.value.orEmpty().toList()
        val missionSettings = WaypointInputMapper.mapSettings(settings)
        require(inputs.isNotEmpty()) { getApplication<Application>().getString(R.string.wp_no_drafts) }
        runFile({
            val output = workspace.newVersion("generate_test.kmz")
            model.files.generate(output.path, missionSettings, inputs.map(WaypointInputMapper::map))
            output to parseFile(output)
        }) { (file, parsed) -> select(file, parsed); shouldExitAddMode.value = true }
    }

    private fun select(file: File, parsed: WaypointPreview) {
        fileRevision++
        selectedIDs = emptyList()
        selectedFile.value = file
        preview.value = parsed
        wpml.value = null
        fileStatus.value = WaypointMessage(R.string.wp_file_selected, listOf(file.name))
    }

    private fun parseFile(file: File): WaypointPreview {
        val waylines = model.files.parseWaylines(file.path)
        return WaypointPreview(waylines.map { line -> line.waypoints.map { point ->
            WaypointMapPoint(point.location.latitude, point.location.longitude, point.waypointIndex.toString())
        } }, emptyList(), waylines.any(model.files::containsSpecialActions))
    }

    fun parsePreview() {
        val snapshot = snapshot() ?: return
        runFile({
            parseFile(snapshot.file)
        }) { parsed ->
            if (isCurrent(snapshot)) {
                preview.value = parsed
                fileStatus.value = WaypointMessage(R.string.wp_preview_result,
                    listOf(parsed.lines.size, parsed.lines.sumOf { it.size }, parsed.hasSpecialActions))
            }
        }
    }

    fun readText() {
        val snapshot = snapshot() ?: return
        runFile({ model.files.readWPML(snapshot.file.path) }) { content ->
            if (isCurrent(snapshot)) wpml.value = WaypointTextDocument(snapshot, content)
        }
    }

    fun writeText(document: WaypointTextDocument, content: String) {
        if (!isCurrent(document.snapshot)) return
        runFile({
            val output = workspace.newVersion(document.snapshot.file.name)
            document.snapshot.file.copyTo(output)
            model.files.writeWPML(output.path, content)
            output to parseFile(output)
        }) { (file, parsed) -> if (isCurrent(document.snapshot)) select(file, parsed) }
    }

    fun consumeText() { wpml.value = null }

    fun beginPilotImport(heightMode: HeightMode): Boolean {
        if (!canImportToPilot()) return false
        pilotImportRequest = PilotImportRequest(heightMode, controls.operationGeneration())
        isPreparingPilotImport.value = true
        controls.pilotImportStatus.value = WaypointMessage(R.string.wp_pilot_choose_file)
        return true
    }

    fun onPilotFileSelected(uri: Uri?) {
        val request = pilotImportRequest
        if (request == null) {
            if (uri != null) finishPilotPreparation(WaypointMessage(R.string.wp_pilot_retry_selection))
            return
        }
        if (uri == null) {
            finishPilotPreparation(WaypointMessage(R.string.wp_pilot_import_cancelled))
            return
        }
        pilotImportRequest = request.copy(uri = uri)
        drainPilotImport()
    }

    fun onPilotPickerFailure(error: Exception) {
        finishPilotPreparation(WaypointMessage(R.string.wp_failure, listOf(error.message.orEmpty())))
    }

    private fun drainPilotImport() {
        val request = pilotImportRequest ?: return
        val uri = request.uri ?: return
        if (!isStarted || workspace.isBusy.value == true || controls.isBusy.value == true) return
        if (!controls.isOperationCurrent(request.connectionGeneration)) {
            finishPilotPreparation(WaypointMessage(R.string.wp_disconnected))
            return
        }
        // 消费待选文件，避免页面恢复或忙碌状态通知重复启动读取。
        val processingRequest = request.copy(uri = null)
        pilotImportRequest = processingRequest
        controls.pilotImportStatus.value = WaypointMessage(R.string.wp_pilot_reading_file)
        workspace.submit({ workspace.importUri(uri, request.heightMode) }) { outcome ->
            val delivery = {
                if (pilotImportRequest === processingRequest) {
                    if (controls.isOperationCurrent(request.connectionGeneration)) {
                        outcome.fold({ file ->
                            controls.importToPilot(file)
                            // 上传先取得操作锁，再释放文件准备状态。
                            finishPilotPreparation()
                        }, { error ->
                            finishPilotPreparation(WaypointMessage(R.string.wp_failure, listOf(error.message.orEmpty())))
                        })
                    } else {
                        finishPilotPreparation(WaypointMessage(R.string.wp_disconnected))
                    }
                }
            }
            if (isStarted) delivery() else pendingFileDelivery = delivery
        }
    }

    private fun finishPilotPreparation(message: WaypointMessage? = null) {
        pilotImportRequest = null
        isPreparingPilotImport.value = false
        if (message != null) {
            controls.pilotImportStatus.value = message
            controls.taskResult.value = R.string.wp_import_pilot to message
        }
        drainPendingDocument()
    }

    fun upload() {
        if (!canEdit()) return
        if (drafts.value.orEmpty().isNotEmpty()) {
            generateAndUpload()
            return
        }
        val snapshot = snapshot() ?: return
        controls.upload(snapshot.file)
    }

    private fun generateAndUpload() {
        if (!controls.checkAircraftUpload()) return
        val inputs = drafts.value.orEmpty().toList()
        val missionSettings = WaypointInputMapper.mapSettings(settings)
        val expectedPage = pageGeneration
        val expectedConnection = controls.operationGeneration()
        val expectedRevision = fileRevision
        isPreparingUpload.value = true
        fileStatus.value = WaypointMessage(R.string.wp_working)
        workspace.submit({
            val output = workspace.newVersion("generate_test.kmz")
            model.files.generate(output.path, missionSettings, inputs.map(WaypointInputMapper::map))
            output to parseFile(output)
        }) { outcome ->
            if (isStarted && expectedPage == pageGeneration && expectedRevision == fileRevision &&
                controls.isOperationCurrent(expectedConnection)) {
                outcome.fold({ (generatedFile, parsed) ->
                    if (controls.checkAircraftUpload()) {
                        select(generatedFile, parsed)
                        shouldExitAddMode.value = true
                        controls.upload(generatedFile)
                    }
                }, { error -> fileStatus.value = WaypointMessage(R.string.wp_failure, listOf(error.message.orEmpty())) })
            }
            // The controller takes ownership of busy before the preparation latch is released.
            isPreparingUpload.value = false
            drainPendingDocument()
        }
    }

    fun task(operation: WaypointTask, breakpoint: BreakPointInfo? = null) {
        if (!canEdit()) return
        val file = selectedFile.value
        if (file == null && operation != WaypointTask.PAUSE && operation != WaypointTask.RESUME && operation != WaypointTask.RESUME_WITH_BP) {
            fileStatus.value = WaypointMessage(R.string.wp_select_hint)
            return
        }
        controls.execute(operation, file ?: File(""), selectedIDs.toList(), breakpoint)
    }

    fun queryBreakpoint(shouldRestart: Boolean, override: BreakPointInfo? = null) {
        if (!canEdit()) return
        val snapshot = snapshot() ?: return
        val expectedPage = pageGeneration
        controls.query(snapshot.file, shouldRestart, override) { isStarted && expectedPage == pageGeneration }
    }

    private fun snapshot(): WaypointFileSnapshot? = selectedFile.value?.let { WaypointFileSnapshot(it, fileRevision) }

    private fun isCurrent(snapshot: WaypointFileSnapshot) = selectedFile.value == snapshot.file && fileRevision == snapshot.revision

    private fun <T> runFile(work: () -> T, deliver: (T) -> Unit) {
        if (!canEdit()) return
        fileStatus.value = WaypointMessage(R.string.wp_working)
        workspace.submit(work) { outcome ->
            val delivery = {
                outcome.fold({ value ->
                    fileStatus.value = WaypointMessage(R.string.wp_success)
                    deliver(value)
                }, { error -> fileStatus.value = WaypointMessage(R.string.wp_failure, listOf(error.message.orEmpty())) })
            }
            if (isStarted) delivery() else pendingFileDelivery = delivery
            drainPendingDocument()
        }
    }

    private fun drainPendingDocument() {
        if (!canEdit()) return
        pendingDocument?.let { (uri, mode) ->
            pendingDocument = null
            selectUri(uri, mode)
        }
    }

    fun onOperationsIdle() { drainPilotImport(); drainPendingDocument() }

    override fun onCleared() {
        onStop()
        connectionSource?.removeObserver(connectionObserver)
        connectionSource = null
        pendingDocument = null
        pendingFileDelivery = null
        pilotImportRequest = null
        workspace.close()
        controls.close()
        model.cleanup()
    }

    private data class PilotImportRequest(
        val heightMode: HeightMode,
        val connectionGeneration: Long,
        val uri: Uri? = null
    )
}
