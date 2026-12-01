package com.dji.open.pilot.plugin.sampleitem.mediatask

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.GridLayoutManager
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.common.widget.GridSpacingItemDecoration
import com.dji.open.pilot.plugin.databinding.ActivityMediaTaskDemoBinding
import com.dji.open.pilot.plugin.main.MainViewModel
import com.dji.open.pilot.plugin.sampleitem.mediatask.adapter.MediaFileAdapter
import dji.open.pilot.client.manager.ServerState
import dji.sdk.keyvalue.value.camera.CameraStorageLocation
import dji.sdk.keyvalue.value.camera.MediaFileType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.manager.datacenter.media.MediaFile
import java.io.File

/**
 * 多媒体演示页。
 *
 * 左侧控制区（单列垂直排布，Spinner 下拉框，相机级 XMP、拉取、下载等操作）。
 * 右侧主内容区（默认展示全屏网格；点击后叠加展示详情面板）。
 *
 * 能力边界：REMOTE 模式下删除与**机上视频回放**（`MediaManager.playVideo`，依赖本进程图传链路）
 * 不被支持，本页保留入口但永久禁用，不绑定任何 SDK 调用。
 *
 * 与之无关的是「播放本地视频」：播放的是已完整下载到 app-specific 目录的 MP4/MOV 原片，
 * 纯本地解码、不经过任何 AIDL，因此断开 Pilot 连接时同样可用。
 */
class MediaTaskDemoActivity : BaseDemoActivity() {

    private companion object {
        const val TAG = "MediaTaskDemoActivity"
        const val GRID_SPAN_COUNT = 3
        const val GRID_SPACING_DP = 4

        /** Android 原生可解的容器类型；红外视频（SEQ）不在其列。 */
        val LOCALLY_PLAYABLE_TYPES = setOf(MediaFileType.MOV, MediaFileType.MP4)

        /** 视觉上属于「视频」的类型，决定播放叠加按钮是否出现（照片/日志类一律不出现）。 */
        val VIDEO_FILE_TYPES = LOCALLY_PLAYABLE_TYPES + MediaFileType.SEQ

        /** 播放中 overlay 的自动淡出延时，对齐 Android 原生 MediaController 的 3s 量级。 */
        const val OVERLAY_AUTO_HIDE_DELAY_MS = 2_500L

        /** 播放进度刷新间隔。 */
        const val PROGRESS_TICK_INTERVAL_MS = 500L

        val COMPONENT_OPTIONS = listOf(
            ComponentIndexType.LEFT_OR_MAIN,
            ComponentIndexType.RIGHT,
            ComponentIndexType.UP,
            ComponentIndexType.INDEX_3,
            ComponentIndexType.UP_TYPE_C,
            ComponentIndexType.UP_TYPE_C_EXT_ONE,
            ComponentIndexType.INDEX_6,
            ComponentIndexType.FPV,
            ComponentIndexType.INDEX_8,
            ComponentIndexType.PORT_1,
            ComponentIndexType.PORT_2,
            ComponentIndexType.PORT_3,
            ComponentIndexType.PORT_4,
            ComponentIndexType.PORT_5,
            ComponentIndexType.PORT_6,
            ComponentIndexType.PORT_7,
            ComponentIndexType.UNKNOWN
        )
        val STORAGE_OPTIONS = listOf(
            CameraStorageLocation.SDCARD,
            CameraStorageLocation.INTERNAL,
            CameraStorageLocation.UNKNOWN
        )
    }

    private lateinit var binding: ActivityMediaTaskDemoBinding

    private val viewModel: MediaTaskDemoViewModel by lazy {
        ViewModelProvider(this)[MediaTaskDemoViewModel::class.java]
    }
    private val mainViewModel: MainViewModel by globalViewModels()

    private val adapter by lazy {
        MediaFileAdapter(
            onFileClick = { fileIndex ->
                viewModel.onFileClicked(fileIndex)
                // 单选模式且有文件被选中时，显示右侧详情面板
                if (viewModel.uiState.value?.selectionMode == false) {
                    binding.layoutDetailContainer.isVisible = true
                }
            },
            onThumbnailRequired = { file, callback -> viewModel.loadThumbnail(file, callback) }
        )
    }

    /** 下载与热解析统一落在 app-specific 目录，无需申请外部存储权限。 */
    private val downloadBaseDir: File
        get() = externalCacheDir ?: cacheDir

    /** 上一次渲染的选中文件序号；切换文件时用于停掉仍在播的上一个视频。 */
    private var lastRenderedFileIndex: Int? = null

    /** onPause 时记录的播放位置，onResume 时恢复（不自动续播）。 */
    private var pausedPlaybackPositionMs = 0

    /** SeekBar 拖动期间暂停进度刷新，避免 ticker 与用户拖动互相覆盖。 */
    private var isSeekBarDragging = false

    /** 当前选中文件是否属于视频类——决定 overlay 是否参与显示。 */
    private var isOverlayApplicable = false

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 播放中 overlay 的自动淡出任务。 */
    private val overlayAutoHideRunnable = Runnable {
        if (binding.vvLocalVideo.isPlaying) {
            binding.ivPlayOverlay.isVisible = false
        }
    }

    /** 播放进度刷新任务：自我续期，必须在停播与生命周期回调中 removeCallbacks。 */
    private val progressTickRunnable = object : Runnable {
        override fun run() {
            syncPlaybackProgress()
            mainHandler.postDelayed(this, PROGRESS_TICK_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMediaTaskDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupSpinners()
        setupGrid()
        setupActions()
        setupLocalVideoPlayer()
        setupObservers()

        // 物理返回键：详情页打开时先回列表，列表页时才退出。
        onBackPressedDispatcher.addCallback(this) { handleBack() }

        // 受限能力入口：可见但永久禁用，并明确说明原因。
        binding.btnDeleteDisabled.alpha = 0.5f
        binding.btnVideoDisabled.alpha = 0.5f
    }

    override fun onPause() {
        if (binding.vvLocalVideo.isVisible && binding.vvLocalVideo.isPlaying) {
            pausedPlaybackPositionMs = binding.vvLocalVideo.currentPosition
            pauseLocalVideo()
        }
        // 页面不可见时不应再有任何定时回调在跑。
        stopProgressTicker()
        mainHandler.removeCallbacks(overlayAutoHideRunnable)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        // 只恢复进度，不自动续播：由用户显式决定是否继续。
        if (binding.vvLocalVideo.isVisible && pausedPlaybackPositionMs > 0) {
            binding.vvLocalVideo.seekTo(pausedPlaybackPositionMs)
            syncPlaybackProgress()
        }
    }

    override fun onDestroy() {
        stopLocalVideo()
        mainHandler.removeCallbacksAndMessages(null)
        viewModel.releasePageResources()
        super.onDestroy()
    }

    private fun setupSpinners() {
        val compAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            COMPONENT_OPTIONS.map { it.name }
        )
        compAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.btnComponent.adapter = compAdapter
        binding.btnComponent.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                viewModel.selectComponent(COMPONENT_OPTIONS[position])
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val storageAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            STORAGE_OPTIONS.map { it.name }
        )
        storageAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.btnStorage.adapter = storageAdapter
        binding.btnStorage.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                viewModel.selectStorage(STORAGE_OPTIONS[position])
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupGrid() {
        binding.rvMediaFiles.layoutManager = GridLayoutManager(this, GRID_SPAN_COUNT)
        binding.rvMediaFiles.adapter = adapter
        binding.rvMediaFiles.addItemDecoration(
            GridSpacingItemDecoration(
                GRID_SPAN_COUNT,
                (GRID_SPACING_DP * resources.displayMetrics.density).toInt(),
                true
            )
        )
    }

    private fun setupActions() {
        binding.tvBack.setOnClickListener { handleBack() }

        binding.btnEnterPlayback.setOnClickListener { viewModel.enterPlayback() }
        binding.btnExitPlayback.setOnClickListener { viewModel.exitPlayback() }

        binding.btnPullFiles.setOnClickListener {
            viewModel.pullMediaFiles(
                binding.etMediaIndex.text?.toString().orEmpty(),
                binding.etMediaCount.text?.toString().orEmpty()
            )
        }
        binding.btnStopPull.setOnClickListener { viewModel.stopPullMediaFiles() }

        binding.btnSelectMode.setOnClickListener {
            viewModel.setSelectionMode(viewModel.uiState.value?.selectionMode != true)
        }
        binding.btnDownloadSelected.setOnClickListener {
            // 下载会 truncate 同名本地文件，必须先停掉可能正在播放的同一个文件。
            stopLocalVideo()
            viewModel.downloadSelectedFiles(downloadBaseDir)
        }

        binding.btnSetXmp.setOnClickListener { showXmpInputDialog() }
        binding.btnGetXmp.setOnClickListener { viewModel.getCameraXmpCustomInfo() }
        binding.btnTakePhoto.setOnClickListener { viewModel.takePhoto() }
        binding.btnFormatStorage.setOnClickListener { confirmFormatStorage() }

        binding.btnPullPreview.setOnClickListener { viewModel.pullPreview() }
        binding.btnDownloadFile.setOnClickListener {
            // 下载会 truncate 同名本地文件，必须先停掉可能正在播放的同一个文件。
            stopLocalVideo()
            viewModel.downloadSelectedFile(downloadBaseDir)
        }
        binding.btnCancelDownload.setOnClickListener { viewModel.cancelDownload() }

        binding.btnPullXmp.setOnClickListener { viewModel.pullXmpFileData() }
        binding.btnPullXmpCustom.setOnClickListener { viewModel.pullXmpCustomInfo() }
        binding.btnParseThermal.setOnClickListener { viewModel.parseThermal(downloadBaseDir) }
    }

    private fun isDetailVisible(): Boolean = binding.layoutDetailContainer.isVisible

    /** 关闭详情面板并清空选中，回到列表。 */
    private fun closeDetail() {
        stopLocalVideo()
        binding.layoutDetailContainer.isVisible = false
        viewModel.clearSelection()
    }

    /** 统一返回逻辑：详情页打开时先回列表，否则退出页面。 */
    private fun handleBack() {
        if (isDetailVisible()) {
            closeDetail()
        } else {
            finish()
        }
    }

    private fun setupObservers() {
        mainViewModel.serverState.observe(this) { state ->
            viewModel.onServerStateChanged(state == ServerState.CONNECTED)
        }
        viewModel.uiState.observe(this) { state -> render(state) }
        viewModel.toast.observe(this) { message ->
            if (message == null) {
                return@observe
            }
            viewModel.consumeToast()
            Toast.makeText(
                this,
                getString(message.resId, *message.args.toTypedArray()),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // ---------------------------------------------------------------- 渲染

    private fun render(state: MediaTaskUiState) {
        binding.tvServerState.text = getString(
            R.string.media_server_state,
            getString(
                if (state.isServerConnected) {
                    R.string.media_server_connected
                } else {
                    R.string.media_server_disconnected
                }
            )
        )
        val compIndex = COMPONENT_OPTIONS.indexOf(state.component)
        if (compIndex >= 0 && binding.btnComponent.selectedItemPosition != compIndex) {
            binding.btnComponent.setSelection(compIndex)
        }
        val storageIndex = STORAGE_OPTIONS.indexOf(state.storage)
        if (storageIndex >= 0 && binding.btnStorage.selectedItemPosition != storageIndex) {
            binding.btnStorage.setSelection(storageIndex)
        }
        binding.tvPlaybackState.text = getString(
            R.string.media_playback_label,
            getString(playbackStateRes(state.playbackState))
        )
        binding.btnSelectMode.text = getString(
            if (state.selectionMode) R.string.media_select_mode_off else R.string.media_select_mode_on
        )
        binding.tvCameraXmp.text = state.cameraXmpCustomInfo
            ?.let { getString(R.string.media_xmp_current, it) }
            .orEmpty()
        binding.tvOperationStatus.text = if (state.selectionMode) {
            getString(R.string.media_selected_count, state.selectedFileIndices.size)
        } else {
            ""
        }

        adapter.submitList(state.files)
        adapter.submitSelection(state.selectionMode, state.selectedFileIndices)
        renderContentState(state)
        renderDetail(state)
        renderEnablement(state)
    }

    private fun playbackStateRes(playbackState: PlaybackUiState): Int = when (playbackState) {
        PlaybackUiState.UNKNOWN -> R.string.media_playback_unknown
        PlaybackUiState.ENTERING -> R.string.media_playback_entering
        PlaybackUiState.ENTERED -> R.string.media_playback_entered_state
        PlaybackUiState.EXITING -> R.string.media_playback_exiting
        PlaybackUiState.EXITED -> R.string.media_playback_exited_state
        PlaybackUiState.FAILED -> R.string.media_playback_failed_state
    }

    private fun renderContentState(state: MediaTaskUiState) {
        val hasContent = state.contentState == ContentUiState.CONTENT
        binding.rvMediaFiles.isVisible = hasContent
        binding.tvEmptyHint.isVisible = !hasContent
        binding.tvEmptyHint.text = when (state.contentState) {
            ContentUiState.LOADING -> getString(R.string.media_loading)
            ContentUiState.EMPTY -> getString(R.string.media_empty)
            ContentUiState.ERROR -> getString(R.string.media_list_failed)
            else -> getString(R.string.media_select_hint)
        }
    }

    private fun renderDetail(state: MediaTaskUiState) {
        // 切换选中文件时停掉仍在播的上一个视频，避免画面与元数据对不上。
        if (state.selectedFileIndex != lastRenderedFileIndex) {
            lastRenderedFileIndex = state.selectedFileIndex
            stopLocalVideo()
        }

        val file = state.selectedFile
        binding.tvFileMetadata.text = if (file == null) {
            getString(R.string.media_select_hint)
        } else {
            val metadata = getString(
                R.string.media_metadata,
                file.fileName,
                file.fileIndex,
                file.fileType.name,
                formatFileSize(file.fileSize),
                file.date?.toDisplayDate().orEmpty().ifEmpty { getString(R.string.media_unknown) }
            )
            // 需求3：本地 media-task 目录已存在同名文件时，追加下载位置。
            val localFile = localFileOf(file)
            if (localFile != null) {
                metadata + "\n" + getString(R.string.media_download_location, localFile.absolutePath)
            } else {
                metadata
            }
        }

        // 视频播放中时，预览图与其状态文案必须让位，三者共用同一块 240dp 区域。
        val isLocalVideoVisible = binding.vvLocalVideo.isVisible
        binding.progressPreview.isVisible = !isLocalVideoVisible && state.previewState == DetailUiState.LOADING
        binding.ivPreview.isVisible = !isLocalVideoVisible && state.previewBitmap != null
        state.previewBitmap?.let { binding.ivPreview.setImageBitmap(it) }
        binding.tvPreviewState.text = when {
            isLocalVideoVisible -> ""
            state.previewIsThumbnail && state.previewState != DetailUiState.LOADING -> ""
            state.previewState == DetailUiState.LOADING -> getString(R.string.media_loading)
            state.previewState == DetailUiState.ERROR -> getString(R.string.media_load_failed)
            else -> ""
        }
        renderOverlay(file)

        binding.progressDownload.progress = state.downloadProgress
        binding.tvDownloadProgress.text = when (state.downloadState) {
            DownloadUiState.RUNNING -> getString(
                R.string.media_download_progress_speed,
                state.downloadProgress,
                formatFileSize(state.downloadSpeedBytesPerSecond)
            )
            DownloadUiState.SUCCEEDED -> getString(R.string.media_download_completed)
            DownloadUiState.FAILED -> getString(R.string.media_download_failed)
            DownloadUiState.CANCELLED -> getString(R.string.media_download_cancelled)
            DownloadUiState.IDLE -> ""
        }

        binding.tvXmpResult.text = when (state.xmpFileState) {
            DetailUiState.LOADING -> getString(R.string.media_loading)
            DetailUiState.CONTENT -> state.xmpFileData.orEmpty()
            DetailUiState.ERROR -> getString(R.string.media_load_failed)
            DetailUiState.IDLE -> ""
        }
        binding.tvXmpCustomResult.text = when (state.xmpCustomState) {
            DetailUiState.LOADING -> getString(R.string.media_loading)
            DetailUiState.CONTENT -> state.xmpCustomInfo.orEmpty()
            DetailUiState.ERROR -> getString(R.string.media_load_failed)
            DetailUiState.IDLE -> ""
        }

        binding.tvThermalResult.text = when (state.thermalState) {
            DetailUiState.LOADING -> getString(R.string.media_loading)
            DetailUiState.CONTENT -> state.thermalResult?.let { info ->
                getString(
                    R.string.media_thermal_result,
                    info.maxTemperature,
                    info.minTemperature,
                    info.emissivity,
                    info.ambientTemperature,
                    info.captureTime
                )
            }.orEmpty()
            DetailUiState.ERROR -> getString(R.string.media_load_failed)
            DetailUiState.IDLE -> ""
        }
    }

    private fun renderEnablement(state: MediaTaskUiState) {
        val canOperate = state.isServerConnected && !state.operationInProgress
        val listLoading = state.contentState == ContentUiState.LOADING
        val downloadRunning = state.downloadState == DownloadUiState.RUNNING
        val hasFile = state.selectedFileIndex != null

        setEnabled(binding.btnComponent, canOperate)
        setEnabled(binding.btnStorage, canOperate)
        setEnabled(binding.btnEnterPlayback, canOperate && state.playbackState != PlaybackUiState.ENTERING)
        setEnabled(binding.btnExitPlayback, canOperate && state.playbackState != PlaybackUiState.EXITING)
        setEnabled(binding.btnPullFiles, canOperate && !listLoading)
        setEnabled(binding.btnStopPull, state.isServerConnected && listLoading)
        setEnabled(binding.btnSelectMode, canOperate)
        setEnabled(binding.btnDownloadSelected, canOperate && state.selectedFileIndices.isNotEmpty() && !downloadRunning)
        setEnabled(binding.btnSetXmp, canOperate)
        setEnabled(binding.btnGetXmp, canOperate)
        setEnabled(binding.btnTakePhoto, canOperate)
        setEnabled(binding.btnFormatStorage, canOperate)

        setEnabled(binding.btnPullPreview, canOperate && hasFile)
        setEnabled(binding.btnDownloadFile, canOperate && hasFile && !downloadRunning)
        setEnabled(binding.btnCancelDownload, state.isServerConnected && downloadRunning)
        setEnabled(binding.btnPullXmp, canOperate && hasFile)
        setEnabled(binding.btnPullXmpCustom, canOperate && hasFile)
        setEnabled(binding.btnParseThermal, canOperate && hasFile)
    }

    private fun setEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        view.alpha = if (enabled) 1f else 0.5f
    }

    // ---------------------------------------------------------------- 本地视频播放

    private fun setupLocalVideoPlayer() {
        // 点画面唤回 overlay：监听必须挂在外层 FrameLayout。
        // VideoView.onTouchEvent 在无 MediaController 时 return false 且不调 super，
        // 给 VideoView 自身设 OnClickListener 不会触发，事件会冒泡到这里。
        binding.layoutVideoStage.setOnClickListener { revealOverlay() }
        binding.ivPlayOverlay.setOnClickListener { toggleLocalVideo() }

        binding.vvLocalVideo.setOnPreparedListener { player ->
            val durationMs = player.duration
            binding.sbVideoProgress.max = durationMs.coerceAtLeast(0)
            binding.tvVideoDuration.text = formatPlaybackTime(durationMs)
        }
        binding.vvLocalVideo.setOnCompletionListener {
            // 播完停在末帧，overlay 复位成「播放」并常驻，便于重播。
            stopProgressTicker()
            mainHandler.removeCallbacks(overlayAutoHideRunnable)
            syncPlaybackProgress()
            showOverlayIcon(isPlaying = false)
            if (isOverlayApplicable) {
                binding.ivPlayOverlay.isVisible = true
            }
        }
        binding.vvLocalVideo.setOnErrorListener { _, what, extra ->
            // 遥控器硬解能力有限，4K/高码率 H.265 原片大概率解不动。
            // 返回 true 吞掉系统错误弹窗，改用能说明原因的 Toast。
            Log.w(TAG, "local video play error, what=$what extra=$extra")
            toast(R.string.media_local_video_play_failed)
            stopLocalVideo()
            true
        }

        binding.sbVideoProgress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    binding.tvVideoPosition.text = formatPlaybackTime(progress)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                // 拖动期间停掉 ticker，否则每 500ms 的回写会把拖动位置顶回去。
                isSeekBarDragging = true
                stopProgressTicker()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                isSeekBarDragging = false
                binding.vvLocalVideo.seekTo(seekBar.progress)
                if (binding.vvLocalVideo.isPlaying) {
                    startProgressTicker()
                }
            }
        })
    }

    /** overlay 点击入口：未播放则起播，播放中则暂停。 */
    private fun toggleLocalVideo() {
        if (binding.vvLocalVideo.isVisible && binding.vvLocalVideo.isPlaying) {
            pauseLocalVideo()
        } else {
            playLocalVideo()
        }
    }

    /**
     * 播放当前选中文件对应的本地视频（暂停态则继续播）。
     *
     * 不可播放时按具体原因提示，便于开发者判断是「类型不支持」还是「没下载完整」。
     */
    private fun playLocalVideo() {
        val file = viewModel.uiState.value?.selectedFile
        if (file == null) {
            toast(R.string.media_select_hint)
            return
        }
        if (file.fileType !in LOCALLY_PLAYABLE_TYPES) {
            toast(R.string.media_local_video_unsupported_type)
            return
        }
        val localFile = playableLocalFileOf(file)
        if (localFile == null) {
            toast(R.string.media_local_video_not_downloaded)
            return
        }

        if (binding.vvLocalVideo.isVisible) {
            // 已加载过，处于暂停/播完状态，直接续播，不重新 setVideoURI。
            binding.vvLocalVideo.start()
        } else {
            pausedPlaybackPositionMs = 0
            binding.ivPreview.isVisible = false
            binding.progressPreview.isVisible = false
            binding.tvPreviewState.text = ""
            binding.vvLocalVideo.isVisible = true
            binding.layoutVideoControls.isVisible = true
            binding.sbVideoProgress.progress = 0
            binding.tvVideoPosition.text = formatPlaybackTime(0)
            // app-specific 目录由本进程自读，不需要 FileProvider。
            binding.vvLocalVideo.setVideoURI(Uri.fromFile(localFile))
            binding.vvLocalVideo.start()
        }

        binding.ivPlayOverlay.isVisible = true
        showOverlayIcon(isPlaying = true)
        startProgressTicker()
        // 业内惯例：播放中 overlay 自动淡出，避免长期遮挡画面。
        scheduleOverlayAutoHide()
    }

    /** 暂停播放；暂停态 overlay 常驻，保证有明显的恢复入口。 */
    private fun pauseLocalVideo() {
        binding.vvLocalVideo.pause()
        stopProgressTicker()
        syncPlaybackProgress()
        showOverlayIcon(isPlaying = false)
        mainHandler.removeCallbacks(overlayAutoHideRunnable)
        binding.ivPlayOverlay.isVisible = true
    }

    /** 停止播放并把 240dp 区域交还给预览图。 */
    private fun stopLocalVideo() {
        pausedPlaybackPositionMs = 0
        isSeekBarDragging = false
        stopProgressTicker()
        mainHandler.removeCallbacks(overlayAutoHideRunnable)
        if (!binding.vvLocalVideo.isVisible) {
            return
        }
        binding.vvLocalVideo.stopPlayback()
        binding.vvLocalVideo.isVisible = false
        binding.layoutVideoControls.isVisible = false
        binding.sbVideoProgress.progress = 0
        binding.tvVideoPosition.text = formatPlaybackTime(0)
        binding.tvVideoDuration.text = formatPlaybackTime(0)
        binding.ivPreview.isVisible = viewModel.uiState.value?.previewBitmap != null
        showOverlayIcon(isPlaying = false)
    }

    /** 同步 overlay 的图标与无障碍描述，避免四处各写一遍。 */
    private fun showOverlayIcon(isPlaying: Boolean) {
        binding.ivPlayOverlay.setImageResource(
            if (isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play
        )
        binding.ivPlayOverlay.contentDescription = getString(
            if (isPlaying) R.string.media_pause_local_video else R.string.media_play_local_video
        )
    }

    /** 点击画面时把已淡出的 overlay 唤回，并重新计时淡出。 */
    private fun revealOverlay() {
        if (!isOverlayApplicable) {
            return
        }
        binding.ivPlayOverlay.isVisible = true
        if (binding.vvLocalVideo.isPlaying) {
            scheduleOverlayAutoHide()
        }
    }

    private fun scheduleOverlayAutoHide() {
        mainHandler.removeCallbacks(overlayAutoHideRunnable)
        mainHandler.postDelayed(overlayAutoHideRunnable, OVERLAY_AUTO_HIDE_DELAY_MS)
    }

    private fun startProgressTicker() {
        mainHandler.removeCallbacks(progressTickRunnable)
        mainHandler.post(progressTickRunnable)
    }

    private fun stopProgressTicker() {
        mainHandler.removeCallbacks(progressTickRunnable)
    }

    /** 把播放器当前位置同步到 SeekBar 与时间文本。 */
    private fun syncPlaybackProgress() {
        if (isSeekBarDragging || !binding.vvLocalVideo.isVisible) {
            return
        }
        val positionMs = binding.vvLocalVideo.currentPosition
        binding.sbVideoProgress.progress = positionMs.coerceAtLeast(0)
        binding.tvVideoPosition.text = formatPlaybackTime(positionMs)
    }

    /**
     * 渲染播放叠加按钮的三态：非视频不出现、视频但播不了置灰、可播则点亮。
     *
     * 置灰态仍保留点击能力，点击时说明「为什么不能播」——Sample 的教学价值大于严格禁用。
     */
    private fun renderOverlay(file: MediaFile?) {
        isOverlayApplicable = file != null && file.fileType in VIDEO_FILE_TYPES
        if (!isOverlayApplicable) {
            mainHandler.removeCallbacks(overlayAutoHideRunnable)
            binding.ivPlayOverlay.isVisible = false
            return
        }
        // 播放中时由自动淡出逻辑掌控可见性，这里不强行拉回。
        if (!binding.vvLocalVideo.isPlaying) {
            binding.ivPlayOverlay.isVisible = true
        }
        binding.ivPlayOverlay.alpha = if (playableLocalFileOf(file) == null) 0.4f else 1f
    }

    /**
     * 返回可本地播放的文件：容器类型受支持，且已**完整**下载。
     *
     * 长度校验不可省略：MP4 的 moov atom 通常位于文件尾部，残缺文件不是「播一半」，
     * 而是根本无法解析，直接播放只会得到一个没有信息量的失败。
     */
    private fun playableLocalFileOf(file: MediaFile?): File? {
        if (file == null || file.fileType !in LOCALLY_PLAYABLE_TYPES || file.fileSize <= 0) {
            return null
        }
        return localFileOf(file)?.takeIf { it.length() == file.fileSize }
    }

    /**
     * 返回本地已下载的同名文件（不存在则为 null）。
     *
     * 目录与文件名裁剪逻辑必须与 [MediaDownloadSession.open] 保持一致，保证路径匹配。
     */
    private fun localFileOf(file: MediaFile): File? {
        val safeName = File(file.fileName ?: "").name
        if (safeName.isBlank()) {
            return null
        }
        return File(File(downloadBaseDir, MediaDownloadSession.DOWNLOAD_DIR_NAME), safeName).takeIf { it.isFile }
    }

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------- 弹窗

    private fun showSingleChoice(options: List<String>, selectedIndex: Int, onSelected: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setSingleChoiceItems(options.toTypedArray(), selectedIndex) { dialog, which ->
                onSelected(which)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmFormatStorage() {
        AlertDialog.Builder(this)
            .setTitle(R.string.media_format_confirm_title)
            .setMessage(R.string.media_format_confirm_message)
            .setPositiveButton(android.R.string.ok) { _, _ -> viewModel.confirmFormatStorage() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showXmpInputDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = getString(R.string.media_xmp_input_hint)
        }
        val density = resources.displayMetrics.density
        val container = FrameLayout(this).apply {
            val horizontal = (16 * density).toInt()
            setPadding(horizontal, (8 * density).toInt(), horizontal, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.media_xmp_input_title)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val text = input.text?.toString().orEmpty()
                if (text.isNotBlank()) {
                    viewModel.setCameraXmpCustomInfo(text)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
