package com.dji.open.pilot.plugin.sampleitem.livestream

import android.os.Bundle
import android.view.Surface
import android.view.SurfaceHolder
import android.view.View
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import androidx.activity.viewModels
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.databinding.ActivityLiveStreamDemoBinding
import com.dji.open.pilot.plugin.main.MainViewModel
import com.dji.open.pilot.plugin.sampleitem.livestream.data.PluginLiveStreamConfigStore
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.manager.datacenter.livestream.LiveStreamStatus
import dji.v5.manager.datacenter.livestream.LiveVideoBitrateMode
import dji.v5.manager.datacenter.livestream.StreamQuality
import dji.v5.manager.datacenter.livestream.VideoResolution
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.livestream.config.LiveStreamProtocol
import dji.v5.ux.media.livestream.model.LiveStreamError
import dji.v5.ux.media.livestream.model.LiveStreamState
import dji.v5.ux.util.ToastUtils.showToast

/**
 * 直播演示页：支持 RTMP / RTSP / GB28181 / Agora 四种协议配置与启停，
 * 相机、画质、预览 / 直播缩放、AUTO / MANUAL 码率与本地预览显隐。
 * 复用 UXSDK LiveStreamWidgetModel，密码 / token 仅存在于弹窗与内存配置对象，不落盘、不打印。
 */
class LiveStreamDemoActivity : BaseDemoActivity() {

    private lateinit var binding: ActivityLiveStreamDemoBinding

    private val mainViewModel: MainViewModel by globalViewModels()

    private val viewModel: LiveStreamDemoViewModel by viewModels {
        LiveStreamDemoViewModel.factory(
            mainViewModel,
            PluginLiveStreamConfigStore(applicationContext)
        )
    }

    private val configDialog by lazy {
        LiveStreamConfigDialog(this) { result ->
            viewModel.persistConfig(result.persistedConfig)
            viewModel.startStream(result.runtimeConfig)
        }
    }

    private var selectedCamera: ComponentIndexType = ComponentIndexType.LEFT_OR_MAIN
    private val cameraRadioIds = mutableMapOf<Int, ComponentIndexType>()
    private var renderedCameras: List<ComponentIndexType> = emptyList()
    private var cameraStreamSurface: Surface? = null
    private var cameraStreamWidth = 0
    private var cameraStreamHeight = 0
    private var isLocalPreviewVisible = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLiveStreamDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initViews()
        initSurface()
        observeViewModel()
        restorePersistedProtocol()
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
        viewModel.onDestroy()
        super.onDestroy()
    }

    private fun initViews() {
        binding.ivBack.setOnClickListener { finish() }
        binding.rgCamera.setOnCheckedChangeListener { _, checkedId ->
            onCameraChecked(checkedId)
        }
        binding.rgQuality.setOnCheckedChangeListener { group, checkedId ->
            val view = group.findViewById<View>(checkedId) ?: return@setOnCheckedChangeListener
            viewModel.setQuality(StreamQuality.find((view.tag as String).toInt()))
        }
        binding.rgCameraScale.setOnCheckedChangeListener { group, checkedId ->
            val view = group.findViewById<View>(checkedId) ?: return@setOnCheckedChangeListener
            viewModel.setCameraStreamScaleType(
                ICameraStreamManager.ScaleType.find((view.tag as String).toInt())
            )
            putSurfaceIfVisible()
        }
        binding.rgLiveScale.setOnCheckedChangeListener { group, checkedId ->
            val view = group.findViewById<View>(checkedId) ?: return@setOnCheckedChangeListener
            viewModel.setLiveStreamScaleType(
                ICameraStreamManager.ScaleType.find((view.tag as String).toInt())
            )
        }
        binding.rgBitrate.setOnCheckedChangeListener { _, checkedId ->
            onBitrateModeChanged(checkedId)
        }
        binding.sbBitrate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                updateBitrateText()
                viewModel.setBitrate(currentBitrate())
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                viewModel.setBitrate(currentBitrate())
            }
        })
        binding.btnStart.setOnClickListener { startWithCheckedProtocol() }
        binding.btnStop.setOnClickListener { viewModel.stopStream() }
        binding.btnShowLocal.setOnClickListener { setLocalPreviewVisible(true) }
        binding.btnHideLocal.setOnClickListener { setLocalPreviewVisible(false) }

        binding.rgQuality.check(R.id.rb_quality_hd)
        binding.rgCameraScale.check(R.id.rb_camera_scale_center_inside)
        binding.rgLiveScale.check(R.id.rb_live_scale_center_crop)
        binding.rgBitrate.check(R.id.rb_bitrate_auto)
    }

    private fun initSurface() {
        binding.svCameraStream.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = Unit

            override fun surfaceChanged(
                holder: SurfaceHolder,
                format: Int,
                width: Int,
                height: Int
            ) {
                cameraStreamWidth = width
                cameraStreamHeight = height
                cameraStreamSurface = holder.surface
                putSurfaceIfVisible()
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                viewModel.removeCameraStreamSurface(holder.surface)
                cameraStreamSurface = null
            }
        })
    }

    private fun observeViewModel() {
        viewModel.availableCameras.observe(this) { renderCameras(it) }
        viewModel.state.observe(this) { state ->
            binding.tvState.text = getString(stateTitleRes(state))
            renderStatus()
            applyControlsEnabled()
        }
        viewModel.status.observe(this) { renderStatus() }
        viewModel.error.observe(this) { renderError(it) }
        viewModel.isOperationsEnabled.observe(this) { enabled ->
            applyControlsEnabled()
            if (enabled) {
                putSurfaceIfVisible()
            }
        }
        viewModel.isConnected.observe(this) {
            binding.tvConnection.text = getString(
                if (it) R.string.module_livestream_connected
                else R.string.module_livestream_disconnected
            )
        }
        viewModel.messageEvent.observe(this) { event ->
            event.getContentIfNotHandled()?.let { showToast(getString(it)) }
        }
    }

    private fun restorePersistedProtocol() {
        val protocol = viewModel.loadPersistedConfig().protocol
        binding.rgProtocol.check(protocolRadioId(protocol))
    }

    private fun renderCameras(cameras: List<ComponentIndexType>) {
        if (cameras == renderedCameras) {
            return
        }
        renderedCameras = cameras
        cameraRadioIds.clear()
        binding.rgCamera.removeAllViews()
        if (cameras.isEmpty()) {
            return
        }
        cameras.forEach { camera ->
            val radioId = View.generateViewId()
            cameraRadioIds[radioId] = camera
            binding.rgCamera.addView(
                RadioButton(this).apply {
                    id = radioId
                    text = camera.name
                    textSize = CAMERA_TEXT_SIZE_SP
                }
            )
        }
        val target = if (cameras.contains(selectedCamera)) selectedCamera else cameras.first()
        cameraRadioIds.entries.firstOrNull { it.value == target }?.let {
            binding.rgCamera.check(it.key)
        }
    }

    private fun onCameraChecked(checkedId: Int) {
        val camera = cameraRadioIds[checkedId] ?: return
        selectedCamera = camera
        viewModel.setCameraIndex(camera)
        putSurfaceIfVisible()
    }

    private fun onBitrateModeChanged(checkedId: Int) {
        when (checkedId) {
            R.id.rb_bitrate_auto -> {
                binding.sbBitrate.visibility = View.GONE
                binding.tvBitrate.visibility = View.GONE
                viewModel.setBitrateMode(LiveVideoBitrateMode.AUTO)
            }

            R.id.rb_bitrate_manual -> {
                binding.sbBitrate.visibility = View.VISIBLE
                binding.tvBitrate.visibility = View.VISIBLE
                viewModel.setBitrateMode(LiveVideoBitrateMode.MANUAL)
                binding.sbBitrate.progress = DEFAULT_MANUAL_PROGRESS
                updateBitrateText()
                viewModel.setBitrate(currentBitrate())
            }
        }
    }

    private fun currentBitrate(): Int {
        val max = binding.sbBitrate.max
        if (max <= 0) {
            return 0
        }
        return (8 * 1024 * 2048 * (0.1 + 0.9 * binding.sbBitrate.progress / max)).toInt()
    }

    private fun updateBitrateText() {
        binding.tvBitrate.text =
            getString(R.string.module_livestream_bitrate_value_format, currentBitrate() / 8 / 1024)
    }

    private fun setLocalPreviewVisible(isVisible: Boolean) {
        isLocalPreviewVisible = isVisible
        binding.svCameraStream.visibility = if (isVisible) View.VISIBLE else View.GONE
        if (isVisible) {
            putSurfaceIfVisible()
        } else {
            cameraStreamSurface?.let { viewModel.removeCameraStreamSurface(it) }
        }
    }

    private fun putSurfaceIfVisible() {
        if (!isLocalPreviewVisible) {
            return
        }
        val surface = cameraStreamSurface ?: return
        if (cameraStreamWidth <= 0 || cameraStreamHeight <= 0) {
            return
        }
        viewModel.putCameraStreamSurface(surface, cameraStreamWidth, cameraStreamHeight)
    }

    private fun applyControlsEnabled() {
        val isOperational = viewModel.isOperationsEnabled.value == true
        val state = viewModel.state.value ?: LiveStreamState.IDLE
        val busy = state == LiveStreamState.STARTING || state == LiveStreamState.STOPPING
        // 会话仍存在（含中断后的 ERROR）时只允许停止，不允许重复开始或重配协议。
        val sessionExists = viewModel.isStreaming()
        setGroupEnabled(binding.rgProtocol, isOperational && !busy && !sessionExists)
        binding.btnStart.isEnabled = isOperational && !busy && !sessionExists
        binding.btnStop.isEnabled = isOperational && !busy && sessionExists
        setGroupEnabled(binding.rgCamera, isOperational)
        setGroupEnabled(binding.rgQuality, isOperational)
        setGroupEnabled(binding.rgCameraScale, isOperational)
        setGroupEnabled(binding.rgLiveScale, isOperational)
        setGroupEnabled(binding.rgBitrate, isOperational)
        binding.sbBitrate.isEnabled = isOperational
        binding.btnShowLocal.isEnabled = isOperational
        binding.btnHideLocal.isEnabled = isOperational
    }

    private fun setGroupEnabled(group: RadioGroup, isEnabled: Boolean) {
        group.isEnabled = isEnabled
        for (index in 0 until group.childCount) {
            group.getChildAt(index).isEnabled = isEnabled
        }
    }

    private fun renderStatus() {
        val state = viewModel.state.value ?: LiveStreamState.IDLE
        val status = viewModel.status.value
        val frameInfo = viewModel.getAircraftStreamFrameInfo(selectedCamera)
        val source = if (frameInfo == null) "--" else "${frameInfo.width}x${frameInfo.height}"
        val srcFps = frameInfo?.frameRate?.toString() ?: "--"
        val cells = liveStatusCells(state, status)
        val text = getString(
            R.string.module_livestream_status_format,
            cells[0],
            cells[1],
            cells[2],
            cells[3],
            cells[4],
            cells[5],
            source,
            srcFps
        )
        binding.tvStatus.text = if (state == LiveStreamState.STREAMING && status == null) {
            getString(R.string.module_livestream_waiting_stats) + "\n" + text
        } else {
            text
        }
    }

    private fun renderError(error: LiveStreamError?) {
        binding.tvError.text = if (error == null) {
            ""
        } else {
            getString(R.string.module_livestream_error_format, error.description)
        }
    }

    private fun startWithCheckedProtocol() {
        val protocol = when (binding.rgProtocol.checkedRadioButtonId) {
            R.id.rb_rtsp -> LiveStreamProtocol.RTSP
            R.id.rb_gb28181 -> LiveStreamProtocol.GB28181
            R.id.rb_agora -> LiveStreamProtocol.AGORA
            else -> LiveStreamProtocol.RTMP
        }
        configDialog.show(protocol, viewModel.loadPersistedConfig())
    }

    private fun stateTitleRes(state: LiveStreamState): Int = when (state) {
        LiveStreamState.IDLE -> R.string.module_livestream_state_idle
        LiveStreamState.STARTING -> R.string.module_livestream_state_starting
        LiveStreamState.STREAMING -> R.string.module_livestream_state_streaming
        LiveStreamState.STOPPING -> R.string.module_livestream_state_stopping
        LiveStreamState.ERROR -> R.string.module_livestream_state_error
    }

    private fun protocolRadioId(protocol: LiveStreamProtocol): Int = when (protocol) {
        LiveStreamProtocol.RTMP -> R.id.rb_rtmp
        LiveStreamProtocol.RTSP -> R.id.rb_rtsp
        LiveStreamProtocol.GB28181 -> R.id.rb_gb28181
        LiveStreamProtocol.AGORA -> R.id.rb_agora
    }

    private companion object {
        const val CAMERA_TEXT_SIZE_SP = 11f
        const val DEFAULT_MANUAL_PROGRESS = 20
    }
}

/**
 * 推流指标单元格：仅在 STREAMING 且有统计时展示实时值。
 * 有效 0 保持为 0；`-1`（该指标不可用）显示 `N/A`；无数据/未推流统一占位 `--`。
 * vbps 按 1024 基 KB/s 展示（G0 结论，仅 RTSP 场景）。
 */
internal fun liveStatusCells(state: LiveStreamState, status: LiveStreamStatus?): List<String> {
    if (state != LiveStreamState.STREAMING || status == null) {
        return listOf("--", "--", "--", "--", "--", "--")
    }
    return listOf(
        liveIntText(status.fps),
        liveVbpsText(status.vbps),
        liveIntText(status.packetLoss),
        liveIntText(status.packetCacheLen),
        liveIntText(status.rtt),
        liveResolutionText(status.resolution)
    )
}

internal fun liveIntText(value: Int): String = if (value < 0) "N/A" else value.toString()

internal fun liveVbpsText(value: Int): String = if (value < 0) "N/A" else "$value KB/s"

internal fun liveResolutionText(resolution: VideoResolution?): String =
    if (resolution == null || resolution.width < 0 || resolution.height < 0) {
        "N/A"
    } else {
        "${resolution.width}x${resolution.height}"
    }
