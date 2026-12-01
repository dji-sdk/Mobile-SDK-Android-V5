package com.dji.open.pilot.plugin.sampleitem.framesync

import android.os.Bundle
import android.text.TextUtils
import android.view.SurfaceHolder
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.activity.viewModels
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.databinding.ActivityFrameSyncDemoBinding
import com.dji.open.pilot.plugin.main.MainViewModel
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.ux.util.ToastUtils.showToast
import java.io.File

class FrameSyncDemoActivity : BaseDemoActivity() {
    private lateinit var binding: ActivityFrameSyncDemoBinding
    private val mainViewModel: MainViewModel by globalViewModels()
    private val viewModel: FrameSyncDemoViewModel by viewModels {
        FrameSyncDemoViewModel.factory(mainViewModel, File(getExternalFilesDir(null) ?: filesDir, "frame-sync"))
    }
    private var renderedCameras: List<ComponentIndexType> = emptyList()
    private var latestState = FrameSyncUiState()
    private var latestCaptureState = FrameCaptureState()
    private val directions = VisionAssistDirection.values().filter { it != VisionAssistDirection.UNKNOWN }

    private val surfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = Unit
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            viewModel.updatePreviewSurface(holder.surface, width, height)
        }
        override fun surfaceDestroyed(holder: SurfaceHolder) {
            viewModel.clearPreviewSurface(holder.surface)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFrameSyncDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initControls()
        binding.svCamera.holder.addCallback(surfaceCallback)
        viewModel.state.observe(this, ::renderState)
        viewModel.captureState.observe(this, ::renderCaptureState)
        viewModel.messageEvent.observe(this) { event ->
            event.getContentIfNotHandled()?.let { resourceId ->
                showToast(getString(resourceId, *event.arguments.toTypedArray()))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onStart()
    }

    override fun onStop() {
        viewModel.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        binding.svCamera.holder.removeCallback(surfaceCallback)
        viewModel.clearPreviewSurface(binding.svCamera.holder.surface)
        super.onDestroy()
    }

    private fun initControls() {
        binding.ivBack.setOnClickListener { finish() }
        binding.btnStartListening.setOnClickListener { viewModel.startListening() }
        binding.btnStopListening.setOnClickListener { viewModel.stopListening() }
        binding.btnRequestKeyFrame.setOnClickListener { viewModel.requestKeyFrame() }
        binding.btnStartSaving.setOnClickListener { viewModel.startSaving() }
        binding.btnStopSaving.setOnClickListener { viewModel.stopSaving() }
        binding.btnCaptureFrame.setOnClickListener { viewModel.captureNextFrame() }
        binding.btnExportCapture.setOnClickListener { viewModel.exportCapturedFrame() }
        binding.spinnerDirection.adapter = spinnerAdapter(directions.map { it.name })
        binding.spinnerDirection.setSelection(directions.indexOf(VisionAssistDirection.AUTO).coerceAtLeast(0))
        binding.btnSetDirection.setOnClickListener {
            directions.getOrNull(binding.spinnerDirection.selectedItemPosition)?.let(viewModel::setVisionAssistDirection)
        }
        binding.spinnerCamera.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                renderedCameras.getOrNull(position)?.let(viewModel::selectCamera)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun renderState(state: FrameSyncUiState) {
        latestState = state
        binding.tvConnection.updateTextIfChanged(getString(
            if (state.isConnected) R.string.module_camera_stream_connected else R.string.module_camera_stream_disconnected
        ))
        renderCameras(state)
        binding.tvListening.updateTextIfChanged(getString(
            if (state.isListening) R.string.frame_sync_listener_running else R.string.frame_sync_listener_stopped
        ))
        binding.tvFrameInfo.updateTextIfChanged(if (state.frameCount == 0L) getString(R.string.frame_sync_waiting_frame) else {
            getString(
                R.string.frame_sync_frame_info, state.cameraIndex.name, state.frameCount, state.frameSize,
                if (state.aircraftTimestamp < 0) getString(R.string.frame_sync_timestamp_missing)
                else state.aircraftTimestamp.toString()
            )
        })
        renderRecording(state.recording)
        setEnabled(binding.btnStartListening, state.canOperate && !state.isListening)
        setEnabled(binding.btnStopListening, state.isListening)
        setEnabled(binding.btnRequestKeyFrame, state.canOperate)
        val canSave = state.recording.phase != FrameSyncRecordingPhase.SAVING
            && state.recording.phase != FrameSyncRecordingPhase.CLOSING
        setEnabled(binding.btnStartSaving, state.canOperate && state.isListening && canSave)
        setEnabled(binding.btnStopSaving, state.recording.phase == FrameSyncRecordingPhase.SAVING)
        setEnabled(binding.spinnerCamera, state.canOperate)
        val isVisionAssist = state.canOperate && state.cameraIndex == ComponentIndexType.VISION_ASSIST
        setEnabled(binding.spinnerDirection, isVisionAssist)
        setEnabled(binding.btnSetDirection, isVisionAssist)
        binding.tvPreviewHint.visibility = if (state.canOperate) View.GONE else View.VISIBLE
        applyCaptureControls()
    }

    private fun renderCaptureState(capture: FrameCaptureState) {
        val previousReport = latestCaptureState.report
        latestCaptureState = capture
        val phase = when (capture.phase) {
            FrameCapturePhase.IDLE -> R.string.frame_capture_idle
            FrameCapturePhase.WAITING -> R.string.frame_capture_waiting
            FrameCapturePhase.READY -> R.string.frame_capture_ready
            FrameCapturePhase.EXPORTING -> R.string.frame_capture_exporting
            FrameCapturePhase.CANCELLED -> R.string.frame_capture_cancelled
            FrameCapturePhase.FAILED -> R.string.frame_capture_failed
        }
        val error = when (capture.error) {
            FrameCaptureError.TIMEOUT -> getString(R.string.frame_capture_timeout)
            FrameCaptureError.SESSION_CHANGED -> getString(R.string.frame_capture_session_changed)
            FrameCaptureError.FRAME_TOO_LARGE -> getString(R.string.frame_capture_too_large)
            FrameCaptureError.EXPORT_FAILED -> getString(R.string.frame_capture_export_failed, capture.errorDetail.orEmpty())
            null -> ""
        }
        binding.tvCaptureStatus.updateTextIfChanged(getString(phase) + if (error.isEmpty()) "" else "\n$error")
        // 保留冻结报告的 spans 和用户选区；导出阶段变化不应重置相同报告的焦点回显。
        if (capture.report !== previousReport) {
            binding.tvCaptureReport.text = capture.report?.let { FrameCaptureReportText.format(this, it) } ?: ""
        }
        binding.tvCaptureExport.updateTextIfChanged(capture.exportPaths?.let {
            getString(R.string.frame_capture_export_paths, it.rawFile, it.reportFile)
        }.orEmpty())
        applyCaptureControls()
    }

    private fun applyCaptureControls() {
        setEnabled(binding.btnCaptureFrame, latestState.canOperate && latestState.isListening && !latestCaptureState.isBusy)
        setEnabled(binding.btnExportCapture, latestState.isPageActive && latestCaptureState.phase == FrameCapturePhase.READY
            && latestCaptureState.report != null && !latestCaptureState.isBusy)
    }

    private fun renderCameras(state: FrameSyncUiState) {
        if (renderedCameras != state.availableCameras) {
            renderedCameras = state.availableCameras
            binding.spinnerCamera.adapter = spinnerAdapter(renderedCameras.map { it.name })
        }
        val position = renderedCameras.indexOf(state.cameraIndex)
        if (position >= 0 && position != binding.spinnerCamera.selectedItemPosition) {
            binding.spinnerCamera.setSelection(position)
        }
    }

    private fun renderRecording(recording: FrameSyncRecordingState) {
        val canSelectText = recording.phase != FrameSyncRecordingPhase.SAVING
            && recording.phase != FrameSyncRecordingPhase.CLOSING
        if (binding.tvSaveInfo.isTextSelectable != canSelectText) {
            if (!canSelectText) binding.tvSaveInfo.clearFocus()
            binding.tvSaveInfo.setTextIsSelectable(canSelectText)
        }
        val phaseRes = when (recording.phase) {
            FrameSyncRecordingPhase.IDLE -> R.string.frame_sync_save_idle
            FrameSyncRecordingPhase.SAVING -> R.string.frame_sync_save_running
            FrameSyncRecordingPhase.CLOSING -> R.string.frame_sync_save_closing
            FrameSyncRecordingPhase.FINISHED -> R.string.frame_sync_save_finished
            FrameSyncRecordingPhase.FAILED -> R.string.frame_sync_save_failed
        }
        binding.tvSaveInfo.updateTextIfChanged(getString(
            R.string.frame_sync_save_info, getString(phaseRes), recording.savedFrames,
            recording.savedBytes, recording.filePath ?: "--"
        ))
        binding.tvSaveError.updateTextIfChanged(when (recording.error) {
            FrameSyncSaveError.QUEUE_LIMIT -> getString(R.string.frame_sync_save_queue_limit)
            FrameSyncSaveError.IO -> getString(R.string.frame_sync_save_io_error, recording.errorDetail.orEmpty())
            null -> ""
        })
    }

    /** 重设可选中文本会重置选区，并请求 ScrollView 将焦点滚回可见位置。 */
    private fun TextView.updateTextIfChanged(content: CharSequence) {
        if (!TextUtils.equals(text, content)) text = content
    }

    private fun spinnerAdapter(items: List<String>) = ArrayAdapter(this, R.layout.item_spinner_antd, items).apply {
        setDropDownViewResource(R.layout.item_spinner_dropdown_antd)
    }

    private fun setEnabled(view: View, isEnabled: Boolean) {
        view.isEnabled = isEnabled
        view.alpha = if (isEnabled) 1f else 0.4f
    }
}
