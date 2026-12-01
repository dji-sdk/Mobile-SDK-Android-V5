package com.dji.open.pilot.plugin.sampleitem.mediatask

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.dji.open.pilot.plugin.R
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.camera.CameraMode
import dji.sdk.keyvalue.value.camera.CameraStorageLocation
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.common.EmptyMsg
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.KeyManager
import dji.v5.manager.datacenter.MediaDataCenter
import dji.v5.manager.datacenter.media.MediaFile
import dji.v5.manager.datacenter.media.MediaFileDownloadListener
import dji.v5.manager.datacenter.media.MediaFileListDataSource
import dji.v5.manager.datacenter.media.MediaFileListState
import dji.v5.manager.datacenter.media.MediaFileListStateListener
import dji.v5.manager.datacenter.media.PullMediaFileListParam
import dji.v5.manager.intelligent.media.ThermalPhotoInfo
import java.io.File

/**
 * 多媒体演示页调度层。
 *
 * 职责：
 * - 持有 [MediaDataCenter] 的 MediaManager 引用，集中处理列表拉取、回放模式、相机操作与文件下载。
 * - 精确管理监听器所有权（媒体列表状态 / Key 回放状态），禁止 `removeAll...Listener()`。
 * - 一次性远端操作带 15s 整体超时与断连收敛，避免远端静默无回调时页面卡在 loading。
 * - 下载是流式长任务，改用 30s **空闲**超时（有数据到达就续期），不限制总时长，大文件不会被误杀。
 * - 下载统一走 [MediaDownloadSession]，按到达顺序顺序写入，每次覆盖旧文件（offset=0，不续传）。
 * - 每次下载持有单调递增的序号，超时 / 取消 / 释放时先 stopPull 再收敛，旧任务的迟到回调一律丢弃。
 *
 * 能力边界：REMOTE 模式下删除与视频播放不受支持，本 ViewModel 不调用相关 API。
 * Activity 传入 app-specific 目录（[downloadSelectedFile] / [downloadSelectedFiles] / [parseThermal]），
 * 因此本类不持有任何 Context。
 */
class MediaTaskDemoViewModel : ViewModel() {

    private companion object {
        const val TAG = "MediaTaskDemoViewModel"

        /** 一次性请求（拉列表 / 进回放 / 读 XMP 等）的整体超时。 */
        const val OPERATION_TIMEOUT_MS = 15_000L

        /**
         * 下载的**空闲**超时：只有持续这么久没有任何数据到达才判失败。
         *
         * 下载是流式长任务，其总耗时正比于文件大小，绝不能套用 [OPERATION_TIMEOUT_MS]
         * 这类一次性请求的整体超时，否则大视频必然被误判为失败。
         */
        const val DOWNLOAD_IDLE_TIMEOUT_MS = 30_000L

        /** 媒体线程续期空闲超时的节流间隔，避免高速下载把主线程消息队列刷爆。 */
        const val DOWNLOAD_TIMEOUT_RENEW_INTERVAL_MS = 2_000L

        /** [activeDownloadSequence] 的空值，表示当前没有进行中的下载。 */
        const val NO_ACTIVE_DOWNLOAD = 0L

        const val TIMEOUT_PULL = "pull"
        const val TIMEOUT_PLAYBACK = "playback"
        const val TIMEOUT_PREVIEW = "preview"
        const val TIMEOUT_DOWNLOAD = "download"
        const val TIMEOUT_XMP = "xmp"
        const val TIMEOUT_THERMAL = "thermal"
        const val TIMEOUT_CAMERA_OP = "camera_op"
    }

    private val mediaManager = MediaDataCenter.getInstance().mediaManager
    private val keyManager = KeyManager.getInstance()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _uiState = MutableLiveData(MediaTaskUiState())
    val uiState: LiveData<MediaTaskUiState> = _uiState

    private val _toast = MutableLiveData<ToastMessage?>()
    val toast: LiveData<ToastMessage?> = _toast

    private val mediaListStateListener = MediaFileListStateListener { state -> onMediaListState(state) }
    private val keyListenerOwner = Any()

    private val timeouts = mutableMapOf<String, Runnable>()

    private var listenerRegistered = false
    private var playbackEnteredByPage = false

    private var downloadSession: MediaDownloadSession? = null
    private var pendingDownloadFile: MediaFile? = null
    private var pendingDownloadForBatch = false
    private var downloadStartedAtMs = 0L

    /** 单调递增的下载序号，每启动一次下载 +1，用于给回调做归属校验。 */
    private var downloadSequence = NO_ACTIVE_DOWNLOAD

    /**
     * 当前有效的下载序号；被超时 / 取消 / 页面释放置为 [NO_ACTIVE_DOWNLOAD]。
     *
     * 媒体线程与主线程都会读写，必须 volatile。
     */
    @Volatile
    private var activeDownloadSequence = NO_ACTIVE_DOWNLOAD

    /** 上次续期空闲超时的时刻（[SystemClock.elapsedRealtime]），仅用于媒体线程节流。 */
    @Volatile
    private var lastTimeoutRenewAtMs = 0L

    private val batchQueue = ArrayDeque<MediaFile>()
    private var batchBaseDir: File? = null
    private var batchSuccessCount = 0
    private var batchFailCount = 0
    private var batchItemSettled = true

    // ---------------------------------------------------------------- 生命周期

    /** Server 连接状态由 Activity 观察 MainViewModel 后转发。 */
    fun onServerStateChanged(connected: Boolean) {
        val wasConnected = _uiState.value?.isServerConnected == true
        updateState { it.copy(isServerConnected = connected) }
        if (connected && !wasConnected) {
            initializeMediaListeners()
        } else if (!connected && wasConnected) {
            onDisconnected()
        }
    }

    private fun initializeMediaListeners() {
        if (!listenerRegistered) {
            mediaManager.addMediaFileListStateListener(mediaListStateListener)
            listenerRegistered = true
        }
        listenPlayingBack()
    }

    private fun listenPlayingBack() {
        val component = _uiState.value?.component ?: return
        keyManager.cancelListen(keyListenerOwner)
        keyManager.listen(
            KeyTools.createKey(CameraKey.KeyIsPlayingBack, component),
            keyListenerOwner
        ) { _, newValue ->
            if (newValue != null) {
                updateStateOnMain {
                    it.copy(playbackState = if (newValue) PlaybackUiState.ENTERED else PlaybackUiState.EXITED)
                }
            }
        }
    }

    private fun onDisconnected() {
        clearAllTimeouts()
        closeDownloadSession()
        batchQueue.clear()
        batchBaseDir = null
        batchItemSettled = true
        settleLoadingOnDisconnect()
    }

    private fun settleLoadingOnDisconnect() {
        updateStateOnMain {
            it.copy(
                playbackState = PlaybackUiState.UNKNOWN,
                contentState = if (it.contentState == ContentUiState.LOADING) ContentUiState.ERROR else it.contentState,
                downloadState = if (it.downloadState == DownloadUiState.RUNNING) DownloadUiState.FAILED else it.downloadState,
                downloadSpeedBytesPerSecond = 0L,
                previewState = if (it.previewState == DetailUiState.LOADING) DetailUiState.ERROR else it.previewState,
                xmpFileState = if (it.xmpFileState == DetailUiState.LOADING) DetailUiState.ERROR else it.xmpFileState,
                xmpCustomState = if (it.xmpCustomState == DetailUiState.LOADING) DetailUiState.ERROR else it.xmpCustomState,
                thermalState = if (it.thermalState == DetailUiState.LOADING) DetailUiState.ERROR else it.thermalState,
                operationInProgress = false
            )
        }
    }

    /** 页面销毁时调用：停止拉取、取消下载、精确移除监听、关闭文件句柄、释放 Bitmap。 */
    fun releasePageResources() {
        Log.i(TAG, "releasePageResources")
        clearAllTimeouts()
        batchQueue.clear()
        batchBaseDir = null
        batchItemSettled = true

        mediaManager.stopPullMediaFileListFromCamera()

        if (listenerRegistered) {
            mediaManager.removeMediaFileListStateListener(mediaListStateListener)
            listenerRegistered = false
        }
        keyManager.cancelListen(keyListenerOwner)

        stopActiveDownloadQuietly()
        closeDownloadSession()
        pendingDownloadFile = null

        // 本页进入的回放模式只在本页退出时恢复；不使用全局 release()，避免影响其他页面。
        if (playbackEnteredByPage) {
            playbackEnteredByPage = false
            mediaManager.disable(object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    Log.i(TAG, "exit playback on release success")
                }

                override fun onFailure(error: IDJIError) {
                    Log.w(TAG, "exit playback on release failed: ${error.description()}")
                }
            })
        }

        updateState {
            it.copy(
                files = emptyList(),
                selectedFileIndex = null,
                selectedFileIndices = emptySet(),
                previewBitmap = null,
                previewState = DetailUiState.IDLE,
                contentState = ContentUiState.IDLE,
                downloadState = DownloadUiState.IDLE,
                downloadProgress = 0,
                downloadSpeedBytesPerSecond = 0L
            )
        }
    }

    override fun onCleared() {
        releasePageResources()
        super.onCleared()
    }

    // ---------------------------------------------------------------- 数据源 / 回放

    fun selectComponent(component: ComponentIndexType) {
        val current = _uiState.value ?: return
        if (current.component == component) {
            return
        }
        mediaManager.stopPullMediaFileListFromCamera()
        clearTimeout(TIMEOUT_PULL)
        updateState {
            it.copy(
                component = component,
                playbackState = PlaybackUiState.UNKNOWN,
                contentState = ContentUiState.IDLE,
                files = emptyList(),
                selectedFileIndex = null,
                selectedFileIndices = emptySet()
            )
        }
        applyDataSource()
        if (current.isServerConnected) {
            listenPlayingBack()
        }
    }

    fun selectStorage(storage: CameraStorageLocation) {
        val current = _uiState.value ?: return
        if (current.storage == storage) {
            return
        }
        mediaManager.stopPullMediaFileListFromCamera()
        clearTimeout(TIMEOUT_PULL)
        updateState {
            it.copy(
                storage = storage,
                contentState = ContentUiState.IDLE,
                files = emptyList(),
                selectedFileIndex = null,
                selectedFileIndices = emptySet()
            )
        }
        applyDataSource()
    }

    /** 一次性使用当前相机与存储构建数据源，避免 Builder 默认值重置另一字段。 */
    private fun applyDataSource() {
        val state = _uiState.value ?: return
        mediaManager.setMediaFileDataSource(
            MediaFileListDataSource.Builder()
                .setIndexType(state.component)
                .setLocation(state.storage)
                .build()
        )
    }

    fun enterPlayback() {
        if (!isConnected() || _uiState.value?.playbackState == PlaybackUiState.ENTERING) {
            return
        }
        applyDataSource()
        updateState { it.copy(playbackState = PlaybackUiState.ENTERING) }
        scheduleTimeout(TIMEOUT_PLAYBACK) {
            updateState { it.copy(playbackState = PlaybackUiState.FAILED) }
            showToast(R.string.media_operation_timeout)
        }
        mediaManager.enable(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                clearTimeout(TIMEOUT_PLAYBACK)
                playbackEnteredByPage = true
                updateStateOnMain { it.copy(playbackState = PlaybackUiState.ENTERED) }
                showToastOnMain(R.string.media_playback_entered)
            }

            override fun onFailure(error: IDJIError) {
                clearTimeout(TIMEOUT_PLAYBACK)
                updateStateOnMain { it.copy(playbackState = PlaybackUiState.FAILED) }
                showToastOnMain(R.string.media_operation_failed, error.description())
            }
        })
    }

    fun exitPlayback() {
        if (!isConnected() || _uiState.value?.playbackState == PlaybackUiState.EXITING) {
            return
        }
        updateState { it.copy(playbackState = PlaybackUiState.EXITING) }
        scheduleTimeout(TIMEOUT_PLAYBACK) {
            updateState { it.copy(playbackState = PlaybackUiState.FAILED) }
            showToast(R.string.media_operation_timeout)
        }
        mediaManager.disable(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                clearTimeout(TIMEOUT_PLAYBACK)
                playbackEnteredByPage = false
                updateStateOnMain { it.copy(playbackState = PlaybackUiState.EXITED) }
                showToastOnMain(R.string.media_playback_exited)
            }

            override fun onFailure(error: IDJIError) {
                clearTimeout(TIMEOUT_PLAYBACK)
                updateStateOnMain { it.copy(playbackState = PlaybackUiState.FAILED) }
                showToastOnMain(R.string.media_operation_failed, error.description())
            }
        })
    }

    // ---------------------------------------------------------------- 列表

    fun pullMediaFiles(indexText: String, countText: String) {
        if (!isConnected()) {
            return
        }
        val range = try {
            parsePullRange(indexText, countText)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "invalid pull range", e)
            showToast(R.string.media_invalid_range)
            return
        }
        applyDataSource()
        updateState {
            it.copy(
                contentState = ContentUiState.LOADING,
                files = emptyList(),
                selectedFileIndex = null,
                selectedFileIndices = emptySet()
            )
        }
        scheduleTimeout(TIMEOUT_PULL) {
            updateState { it.copy(contentState = ContentUiState.ERROR) }
            showToast(R.string.media_operation_timeout)
        }
        mediaManager.pullMediaFileListFromCamera(
            PullMediaFileListParam.Builder().mediaFileIndex(range.index).count(range.count).build(),
            object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    Log.i(TAG, "pull list success")
                }

                override fun onFailure(error: IDJIError) {
                    clearTimeout(TIMEOUT_PULL)
                    updateStateOnMain { it.copy(contentState = ContentUiState.ERROR) }
                    showToastOnMain(R.string.media_operation_failed, error.description())
                }
            }
        )
    }

    fun stopPullMediaFiles() {
        mediaManager.stopPullMediaFileListFromCamera()
        clearTimeout(TIMEOUT_PULL)
        updateState {
            if (it.contentState == ContentUiState.LOADING) it.copy(contentState = ContentUiState.IDLE) else it
        }
    }

    private fun onMediaListState(listState: MediaFileListState) {
        when (listState) {
            MediaFileListState.UPDATING -> updateStateOnMain { it.copy(contentState = ContentUiState.LOADING) }

            MediaFileListState.UP_TO_DATE -> {
                clearTimeout(TIMEOUT_PULL)
                val files = mediaManager.mediaFileListData?.data.orEmpty().toList()
                updateStateOnMain {
                    val validIndices = files.map { file -> file.fileIndex }.toSet()
                    it.copy(
                        contentState = if (files.isEmpty()) ContentUiState.EMPTY else ContentUiState.CONTENT,
                        files = files,
                        selectedFileIndex = it.selectedFileIndex?.takeIf { index -> validIndices.contains(index) },
                        selectedFileIndices = it.selectedFileIndices.intersect(validIndices)
                    )
                }
            }

            else -> Unit
        }
    }

    // ---------------------------------------------------------------- 选择

    fun clearSelection() {
        updateState {
            it.copy(
                selectedFileIndex = null,
                previewState = DetailUiState.IDLE,
                previewBitmap = null,
                downloadState = DownloadUiState.IDLE,
                downloadProgress = 0,
                downloadSpeedBytesPerSecond = 0L,
                xmpFileState = DetailUiState.IDLE,
                xmpFileData = null,
                xmpCustomState = DetailUiState.IDLE,
                xmpCustomInfo = null,
                thermalState = DetailUiState.IDLE,
                thermalResult = null
            )
        }
    }

    fun onFileClicked(fileIndex: Int) {
        val state = _uiState.value ?: return
        if (state.selectionMode) {
            toggleSelection(fileIndex)
        } else {
            selectFile(fileIndex)
        }
    }

    fun setSelectionMode(enabled: Boolean) {
        updateState {
            it.copy(
                selectionMode = enabled,
                selectedFileIndices = if (enabled) it.selectedFileIndices else emptySet()
            )
        }
    }

    private fun selectFile(fileIndex: Int) {
        updateState {
            it.copy(
                selectedFileIndex = fileIndex,
                previewState = DetailUiState.IDLE,
                previewBitmap = null,
                previewIsThumbnail = false,
                downloadState = DownloadUiState.IDLE,
                downloadProgress = 0,
                downloadSpeedBytesPerSecond = 0L,
                xmpFileState = DetailUiState.IDLE,
                xmpFileData = null,
                xmpCustomState = DetailUiState.IDLE,
                xmpCustomInfo = null,
                thermalState = DetailUiState.IDLE,
                thermalResult = null
            )
        }
        loadSelectedThumbnailAsPreview(fileIndex)
    }

    /**
     * 进入详情页时自动用缩略图作预览占位（高清预览仍需手动拉取）。
     *
     * 仅在当前仍选中该文件、且未拉过高清预览、且当前预览为空或仍是缩略图占位时生效，
     * 避免覆盖用户已拉取的高清图；视频等无缩略图的文件保持占位背景，不报错。
     */
    private fun loadSelectedThumbnailAsPreview(fileIndex: Int) {
        val file = _uiState.value?.files?.firstOrNull { it.fileIndex == fileIndex } ?: return
        loadThumbnail(file) { result ->
            val bitmap = result.getOrNull() ?: return@loadThumbnail
            if (bitmap.isRecycled) {
                return@loadThumbnail
            }
            updateStateOnMain { state ->
                val stillSelected = state.selectedFileIndex == fileIndex
                val notHighQuality = state.previewState != DetailUiState.CONTENT
                val safeToPlace = state.previewBitmap == null || state.previewIsThumbnail
                if (stillSelected && notHighQuality && safeToPlace) {
                    state.copy(previewBitmap = bitmap, previewIsThumbnail = true)
                } else {
                    state
                }
            }
        }
    }

    private fun toggleSelection(fileIndex: Int) {
        updateState {
            val next = it.selectedFileIndices.toMutableSet()
            if (!next.add(fileIndex)) {
                next.remove(fileIndex)
            }
            it.copy(selectedFileIndices = next)
        }
    }

    private fun selectedFiles(): List<MediaFile> {
        val state = _uiState.value ?: return emptyList()
        return state.files.filter { state.selectedFileIndices.contains(it.fileIndex) }
    }

    // ---------------------------------------------------------------- 缩略图 / 预览

    /** 加载缩略图；命中缓存时同步回调，失败返回 [Result.failure]。回调保证在主线程。 */
    fun loadThumbnail(file: MediaFile, onResult: (Result<Bitmap>) -> Unit) {
        val cached = file.thumbNail
        if (cached != null && !cached.isRecycled) {
            onResult(Result.success(cached))
            return
        }
        file.pullThumbnailFromCamera(object : CommonCallbacks.CompletionCallbackWithParam<Bitmap> {
            override fun onSuccess(bitmap: Bitmap) {
                mainHandler.post { onResult(Result.success(bitmap)) }
            }

            override fun onFailure(error: IDJIError) {
                val failure = Result.failure<Bitmap>(IllegalStateException(error.description()))
                mainHandler.post { onResult(failure) }
            }
        })
    }

    fun pullPreview() {
        if (!isConnected()) {
            return
        }
        val file = _uiState.value?.selectedFile ?: return
        val fileIndex = file.fileIndex
        updateState { it.copy(previewState = DetailUiState.LOADING) }
        scheduleTimeout(TIMEOUT_PREVIEW) {
            updateState { if (it.selectedFileIndex == fileIndex) it.copy(previewState = DetailUiState.ERROR) else it }
            showToast(R.string.media_operation_timeout)
        }
        file.pullPreviewFromCamera(object : CommonCallbacks.CompletionCallbackWithParam<Bitmap> {
            override fun onSuccess(bitmap: Bitmap) {
                clearTimeout(TIMEOUT_PREVIEW)
                updateStateOnMain {
                    if (it.selectedFileIndex == fileIndex) {
                        it.copy(
                            previewState = DetailUiState.CONTENT,
                            previewBitmap = bitmap,
                            previewIsThumbnail = false
                        )
                    } else {
                        it
                    }
                }
            }

            override fun onFailure(error: IDJIError) {
                clearTimeout(TIMEOUT_PREVIEW)
                updateStateOnMain {
                    if (it.selectedFileIndex == fileIndex) it.copy(previewState = DetailUiState.ERROR) else it
                }
                showToastOnMain(R.string.media_operation_failed, error.description())
            }
        })
    }

    // ---------------------------------------------------------------- 下载

    /** 下载当前选中文件。 */
    fun downloadSelectedFile(baseDir: File) {
        if (_uiState.value?.operationInProgress == true) {
            return
        }
        val file = _uiState.value?.selectedFile ?: return
        startDownload(baseDir, file, forBatch = false)
    }

    /** 串行下载所有已选文件，逐项汇总结果。 */
    fun downloadSelectedFiles(baseDir: File) {
        if (_uiState.value?.operationInProgress == true) {
            return
        }
        val files = selectedFiles()
        if (files.isEmpty()) {
            showToast(R.string.media_no_selection)
            return
        }
        batchQueue.clear()
        batchQueue.addAll(files)
        batchBaseDir = baseDir
        batchSuccessCount = 0
        batchFailCount = 0
        updateState { it.copy(operationInProgress = true) }
        runNextBatchItem()
    }

    private fun runNextBatchItem() {
        val file = batchQueue.removeFirstOrNull()
        val baseDir = batchBaseDir
        if (file == null || baseDir == null) {
            val succeeded = batchSuccessCount
            val failed = batchFailCount
            updateState { it.copy(operationInProgress = false) }
            showToast(R.string.media_batch_download_result, succeeded, failed)
            return
        }
        startDownload(baseDir, file, forBatch = true)
    }

    private fun startDownload(baseDir: File, file: MediaFile, forBatch: Boolean) {
        if (forBatch) {
            batchItemSettled = false
        }
        if (!isConnected()) {
            if (forBatch) {
                settleBatch(false)
            }
            return
        }
        closeDownloadSession()
        val session = try {
            MediaDownloadSession.open(baseDir, file.fileName ?: "")
        } catch (e: Exception) {
            Log.e(TAG, "open download session failed", e)
            updateState { it.copy(downloadState = DownloadUiState.FAILED) }
            showToast(R.string.media_download_failed)
            if (forBatch) {
                settleBatch(false)
            }
            return
        }
        downloadSession = session
        pendingDownloadFile = file
        pendingDownloadForBatch = forBatch
        downloadStartedAtMs = System.currentTimeMillis()
        val sequence = ++downloadSequence
        activeDownloadSequence = sequence

        updateState {
            it.copy(downloadState = DownloadUiState.RUNNING, downloadProgress = 0, downloadSpeedBytesPerSecond = 0L)
        }
        renewDownloadTimeout(sequence)

        // 方案 B2：offset 固定 0，覆盖式全量下载，不做断点续传。
        file.pullOriginalMediaFileFromCamera(0L, DownloadCallback(sequence, forBatch))
    }

    /**
     * 单次下载的回调。
     *
     * [sequence] 用于归属校验：超时 / 取消 / 页面释放之后，旧任务的迟到回调会被直接丢弃，
     * 不会污染下一个下载任务的状态（批量串行场景尤其关键）。
     */
    private inner class DownloadCallback(
        private val sequence: Long,
        private val isBatchItem: Boolean
    ) : MediaFileDownloadListener {

        override fun onStart() {
            Log.i(TAG, "download start, sequence=$sequence")
        }

        override fun onProgress(total: Long, current: Long) {
            if (sequence != activeDownloadSequence) {
                return
            }
            // SDK 已把本回调切到主线程，可直接续期空闲超时。
            renewDownloadTimeout(sequence)
            val percent = if (total > 0) {
                ((current * 100) / total).toInt().coerceIn(0, 100)
            } else {
                0
            }
            val elapsedMs = (System.currentTimeMillis() - downloadStartedAtMs).coerceAtLeast(1L)
            val speed = current * 1000 / elapsedMs
            updateStateOnMain {
                it.copy(downloadProgress = percent, downloadSpeedBytesPerSecond = speed)
            }
        }

        override fun onRealtimeDataUpdate(data: ByteArray, position: Long) {
            // position 不随数据流递增（SDK 固定返回初始 offset），忽略，按到达顺序顺序写入。
            if (sequence != activeDownloadSequence) {
                return
            }
            val active = downloadSession ?: return
            try {
                active.append(data)
            } catch (e: Exception) {
                // 写盘失败后继续下载没有意义，落盘内容必然残缺，直接中止并停掉底层任务。
                Log.e(TAG, "write download data failed", e)
                mainHandler.post {
                    abortActiveDownload(sequence, DownloadUiState.FAILED, R.string.media_download_failed)
                }
                return
            }
            renewDownloadTimeoutFromDataThread(sequence)
        }

        override fun onFinish() {
            // 中止后底层仍会回调 onFinish，此时会话已关闭，必须先做归属校验再访问文件句柄。
            if (sequence != activeDownloadSequence) {
                return
            }
            // 远端在“已完整下载”场景也会回调 onFinish，必须用本地长度校验兜底。
            val expectedSize = pendingDownloadFile?.fileSize ?: 0L
            if (downloadSession?.isComplete(expectedSize) == true) {
                finishDownloadItem(sequence, DownloadUiState.SUCCEEDED, isBatchItem, R.string.media_download_completed)
            } else {
                finishDownloadItem(sequence, DownloadUiState.FAILED, isBatchItem, R.string.media_download_incomplete)
            }
        }

        override fun onFailure(error: IDJIError) {
            Log.w(TAG, "download failed: ${error.description()}")
            finishDownloadItem(sequence, DownloadUiState.FAILED, isBatchItem, R.string.media_download_failed)
        }
    }

    /** 用户主动取消当前下载。 */
    fun cancelDownload() {
        val sequence = activeDownloadSequence
        if (sequence == NO_ACTIVE_DOWNLOAD) {
            updateState { it.copy(downloadState = DownloadUiState.CANCELLED, downloadSpeedBytesPerSecond = 0L) }
            return
        }
        abortActiveDownload(sequence, DownloadUiState.CANCELLED, R.string.media_download_cancelled)
    }

    /**
     * 中止当前下载：先真正停掉底层任务，再收敛 UI 与批量队列。必须在主线程调用。
     *
     * 只丢弃本地会话是不够的——底层 MediaFileDataTask 会继续推数据，
     * 批量模式下会与下一个文件的下载并发、互相污染。
     * stopPull 自身也可能静默无回调，因此再挂一道兜底超时强制收敛。
     */
    private fun abortActiveDownload(sequence: Long, result: DownloadUiState, toastResId: Int) {
        if (sequence != activeDownloadSequence) {
            return
        }
        val isBatchItem = pendingDownloadForBatch
        val file = pendingDownloadFile
        if (file == null) {
            finishDownloadItem(sequence, result, isBatchItem, toastResId)
            return
        }
        scheduleTimeout(TIMEOUT_DOWNLOAD) {
            Log.w(TAG, "stop download no response, force settle, sequence=$sequence")
            finishDownloadItem(sequence, result, isBatchItem, toastResId)
        }
        file.stopPullOriginalMediaFileFromCamera(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                finishDownloadItem(sequence, result, isBatchItem, toastResId)
            }

            override fun onFailure(error: IDJIError) {
                Log.w(TAG, "stop download failed: ${error.description()}")
                finishDownloadItem(sequence, result, isBatchItem, toastResId)
            }
        })
    }

    /** 页面释放时停掉进行中的底层下载任务，防止任务泄漏后继续推数据。 */
    private fun stopActiveDownloadQuietly() {
        if (activeDownloadSequence == NO_ACTIVE_DOWNLOAD) {
            return
        }
        pendingDownloadFile?.stopPullOriginalMediaFileFromCamera(object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                Log.i(TAG, "stop download on release success")
            }

            override fun onFailure(error: IDJIError) {
                Log.w(TAG, "stop download on release failed: ${error.description()}")
            }
        })
    }

    /**
     * 续期下载空闲超时。只有持续 [DOWNLOAD_IDLE_TIMEOUT_MS] 无数据到达才判失败，
     * 不对下载总时长设限，因此大文件不会被误杀。必须在主线程调用。
     */
    private fun renewDownloadTimeout(sequence: Long) {
        if (sequence != activeDownloadSequence) {
            return
        }
        lastTimeoutRenewAtMs = SystemClock.elapsedRealtime()
        scheduleTimeout(TIMEOUT_DOWNLOAD, DOWNLOAD_IDLE_TIMEOUT_MS) {
            Log.w(TAG, "download idle timeout, sequence=$sequence")
            abortActiveDownload(sequence, DownloadUiState.FAILED, R.string.media_download_timeout)
        }
    }

    /** 媒体线程调用：节流后切回主线程续期，避免高速下载把主线程消息队列刷爆。 */
    private fun renewDownloadTimeoutFromDataThread(sequence: Long) {
        val nowMs = SystemClock.elapsedRealtime()
        if (nowMs - lastTimeoutRenewAtMs < DOWNLOAD_TIMEOUT_RENEW_INTERVAL_MS) {
            return
        }
        lastTimeoutRenewAtMs = nowMs
        mainHandler.post { renewDownloadTimeout(sequence) }
    }

    /**
     * 收敛单次下载的最终结果。[sequence] 不是当前有效下载时直接丢弃，保证同一次下载只结算一次。
     */
    private fun finishDownloadItem(
        sequence: Long,
        result: DownloadUiState,
        isBatchItem: Boolean,
        toastResId: Int
    ) {
        runOnMain {
            if (sequence != activeDownloadSequence) {
                return@runOnMain
            }
            clearTimeout(TIMEOUT_DOWNLOAD)
            // 内部会把 activeDownloadSequence 置为 NO_ACTIVE_DOWNLOAD，使后续迟到回调全部失效。
            closeDownloadSession()
            updateState {
                it.copy(
                    downloadState = result,
                    downloadProgress = if (result == DownloadUiState.SUCCEEDED) 100 else it.downloadProgress,
                    downloadSpeedBytesPerSecond = 0L
                )
            }
            showToast(toastResId)
            if (isBatchItem) {
                settleBatch(result == DownloadUiState.SUCCEEDED)
            }
        }
    }

    private fun settleBatch(success: Boolean) {
        if (batchItemSettled) {
            return
        }
        batchItemSettled = true
        if (success) {
            batchSuccessCount++
        } else {
            batchFailCount++
        }
        runNextBatchItem()
    }

    /** 关闭本地会话并作废当前下载序号，使底层任务的迟到回调全部失效。 */
    private fun closeDownloadSession() {
        activeDownloadSequence = NO_ACTIVE_DOWNLOAD
        try {
            downloadSession?.close()
        } catch (e: Exception) {
            Log.e(TAG, "close download session failed", e)
        }
        downloadSession = null
    }

    // ---------------------------------------------------------------- XMP / 热解析

    fun pullXmpFileData() {
        if (!isConnected()) {
            return
        }
        val file = _uiState.value?.selectedFile ?: return
        val fileIndex = file.fileIndex
        updateState { it.copy(xmpFileState = DetailUiState.LOADING, xmpFileData = null) }
        scheduleTimeout(TIMEOUT_XMP) {
            updateState { if (it.selectedFileIndex == fileIndex) it.copy(xmpFileState = DetailUiState.ERROR) else it }
            showToast(R.string.media_operation_timeout)
        }
        file.pullXMPFileDataFromCamera(object : CommonCallbacks.CompletionCallbackWithParam<String> {
            override fun onSuccess(value: String) {
                clearTimeout(TIMEOUT_XMP)
                updateStateOnMain {
                    if (it.selectedFileIndex == fileIndex) {
                        it.copy(xmpFileState = DetailUiState.CONTENT, xmpFileData = value)
                    } else {
                        it
                    }
                }
            }

            override fun onFailure(error: IDJIError) {
                clearTimeout(TIMEOUT_XMP)
                updateStateOnMain {
                    if (it.selectedFileIndex == fileIndex) it.copy(xmpFileState = DetailUiState.ERROR) else it
                }
                showToastOnMain(R.string.media_operation_failed, error.description())
            }
        })
    }

    fun pullXmpCustomInfo() {
        if (!isConnected()) {
            return
        }
        val file = _uiState.value?.selectedFile ?: return
        val fileIndex = file.fileIndex
        updateState { it.copy(xmpCustomState = DetailUiState.LOADING, xmpCustomInfo = null) }
        scheduleTimeout(TIMEOUT_XMP) {
            updateState { if (it.selectedFileIndex == fileIndex) it.copy(xmpCustomState = DetailUiState.ERROR) else it }
            showToast(R.string.media_operation_timeout)
        }
        file.pullXMPCustomInfoFromCamera(object : CommonCallbacks.CompletionCallbackWithParam<String> {
            override fun onSuccess(value: String) {
                clearTimeout(TIMEOUT_XMP)
                updateStateOnMain {
                    if (it.selectedFileIndex == fileIndex) {
                        it.copy(xmpCustomState = DetailUiState.CONTENT, xmpCustomInfo = value)
                    } else {
                        it
                    }
                }
            }

            override fun onFailure(error: IDJIError) {
                clearTimeout(TIMEOUT_XMP)
                updateStateOnMain {
                    if (it.selectedFileIndex == fileIndex) it.copy(xmpCustomState = DetailUiState.ERROR) else it
                }
                showToastOnMain(R.string.media_operation_failed, error.description())
            }
        })
    }

    /** 设置相机级 XMP Custom Info；远端 Key 失败回调异常，成功后必须再读校验。 */
    fun setCameraXmpCustomInfo(information: String) {
        if (!isConnected()) {
            return
        }
        applyDataSource()
        updateState { it.copy(operationInProgress = true) }
        scheduleTimeout(TIMEOUT_CAMERA_OP) {
            updateState { it.copy(operationInProgress = false) }
            showToast(R.string.media_operation_timeout)
        }
        mediaManager.setMediaFileXMPCustomInfo(information, object : CommonCallbacks.CompletionCallback {
            override fun onSuccess() {
                verifyCameraXmpCustomInfo(information)
            }

            override fun onFailure(error: IDJIError) {
                clearTimeout(TIMEOUT_CAMERA_OP)
                updateStateOnMain { it.copy(operationInProgress = false) }
                showToastOnMain(R.string.media_operation_failed, error.description())
            }
        })
    }

    private fun verifyCameraXmpCustomInfo(expected: String) {
        mediaManager.getMediaFileXMPCustomInfo(object : CommonCallbacks.CompletionCallbackWithParam<String> {
            override fun onSuccess(value: String) {
                clearTimeout(TIMEOUT_CAMERA_OP)
                updateStateOnMain { it.copy(operationInProgress = false, cameraXmpCustomInfo = value) }
                val matched = value == expected
                showToastOnMain(
                    if (matched) R.string.media_xmp_set_success else R.string.media_xmp_set_mismatch
                )
            }

            override fun onFailure(error: IDJIError) {
                clearTimeout(TIMEOUT_CAMERA_OP)
                updateStateOnMain { it.copy(operationInProgress = false) }
                showToastOnMain(R.string.media_operation_failed, error.description())
            }
        })
    }

    fun getCameraXmpCustomInfo() {
        if (!isConnected()) {
            return
        }
        applyDataSource()
        updateState { it.copy(operationInProgress = true) }
        scheduleTimeout(TIMEOUT_CAMERA_OP) {
            updateState { it.copy(operationInProgress = false) }
            showToast(R.string.media_operation_timeout)
        }
        mediaManager.getMediaFileXMPCustomInfo(object : CommonCallbacks.CompletionCallbackWithParam<String> {
            override fun onSuccess(value: String) {
                clearTimeout(TIMEOUT_CAMERA_OP)
                updateStateOnMain { it.copy(operationInProgress = false, cameraXmpCustomInfo = value) }
                showToastOnMain(R.string.media_xmp_get_success)
            }

            override fun onFailure(error: IDJIError) {
                clearTimeout(TIMEOUT_CAMERA_OP)
                updateStateOnMain { it.copy(operationInProgress = false) }
                showToastOnMain(R.string.media_operation_failed, error.description())
            }
        })
    }

    /** 解析已完整下载的热成像原图；需 [downloadState] 为成功且本地文件存在。 */
    fun parseThermal(baseDir: File) {
        if (!isConnected()) {
            return
        }
        val file = _uiState.value?.selectedFile ?: return
        val expectedSize = file.fileSize
        val localFile = File(File(baseDir, "media-task"), File(file.fileName ?: "").name)
        if (!localFile.isFile || localFile.length() != expectedSize) {
            showToast(R.string.media_thermal_need_download)
            return
        }
        val fileIndex = file.fileIndex
        updateState { it.copy(thermalState = DetailUiState.LOADING, thermalResult = null) }
        scheduleTimeout(TIMEOUT_THERMAL) {
            updateState { if (it.selectedFileIndex == fileIndex) it.copy(thermalState = DetailUiState.ERROR) else it }
            showToast(R.string.media_operation_timeout)
        }
        mediaManager.parseThermalTemperature(
            localFile.absolutePath,
            object : CommonCallbacks.CompletionCallbackWithParam<ThermalPhotoInfo> {
                override fun onSuccess(info: ThermalPhotoInfo) {
                    clearTimeout(TIMEOUT_THERMAL)
                    updateStateOnMain {
                        if (it.selectedFileIndex == fileIndex) {
                            it.copy(thermalState = DetailUiState.CONTENT, thermalResult = info)
                        } else {
                            it
                        }
                    }
                }

                override fun onFailure(error: IDJIError) {
                    clearTimeout(TIMEOUT_THERMAL)
                    updateStateOnMain {
                        if (it.selectedFileIndex == fileIndex) it.copy(thermalState = DetailUiState.ERROR) else it
                    }
                    showToastOnMain(R.string.media_operation_failed, error.description())
                }
            }
        )
    }

    // ---------------------------------------------------------------- 相机操作

    fun takePhoto() {
        if (!isConnected()) {
            return
        }
        val component = _uiState.value?.component ?: return
        updateState { it.copy(operationInProgress = true) }
        scheduleTimeout(TIMEOUT_CAMERA_OP) {
            updateState { it.copy(operationInProgress = false) }
            showToast(R.string.media_operation_timeout)
        }
        keyManager.setValue(
            KeyTools.createKey(CameraKey.KeyCameraMode, component),
            CameraMode.PHOTO_NORMAL,
            object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    keyManager.performAction(
                        KeyTools.createKey(CameraKey.KeyStartShootPhoto, component),
                        object : CommonCallbacks.CompletionCallbackWithParam<EmptyMsg> {
                            override fun onSuccess(result: EmptyMsg) {
                                clearTimeout(TIMEOUT_CAMERA_OP)
                                updateStateOnMain { it.copy(operationInProgress = false) }
                                showToastOnMain(R.string.media_take_photo_success)
                            }

                            override fun onFailure(error: IDJIError) {
                                clearTimeout(TIMEOUT_CAMERA_OP)
                                updateStateOnMain { it.copy(operationInProgress = false) }
                                showToastOnMain(R.string.media_operation_failed, error.description())
                            }
                        }
                    )
                }

                override fun onFailure(error: IDJIError) {
                    clearTimeout(TIMEOUT_CAMERA_OP)
                    updateStateOnMain { it.copy(operationInProgress = false) }
                    showToastOnMain(R.string.media_operation_failed, error.description())
                }
            }
        )
    }

    fun confirmFormatStorage() {
        if (!isConnected()) {
            return
        }
        val component = _uiState.value?.component ?: return
        updateState { it.copy(operationInProgress = true) }
        scheduleTimeout(TIMEOUT_CAMERA_OP) {
            updateState { it.copy(operationInProgress = false) }
            showToast(R.string.media_operation_timeout)
        }
        keyManager.performAction(
            KeyTools.createKey(CameraKey.KeyFormatStorage, component),
            CameraStorageLocation.SDCARD,
            object : CommonCallbacks.CompletionCallbackWithParam<EmptyMsg> {
                override fun onSuccess(result: EmptyMsg) {
                    clearTimeout(TIMEOUT_CAMERA_OP)
                    updateStateOnMain { it.copy(operationInProgress = false) }
                    showToastOnMain(R.string.media_format_storage_success)
                }

                override fun onFailure(error: IDJIError) {
                    clearTimeout(TIMEOUT_CAMERA_OP)
                    updateStateOnMain { it.copy(operationInProgress = false) }
                    showToastOnMain(R.string.media_operation_failed, error.description())
                }
            }
        )
    }

    // ---------------------------------------------------------------- 提示 / 超时 / 状态

    fun consumeToast() {
        _toast.value = null
    }

    private fun isConnected(): Boolean {
        if (_uiState.value?.isServerConnected != true) {
            showToast(R.string.media_disconnected_error)
            return false
        }
        return true
    }

    /**
     * 挂一个以 [tag] 为键的超时任务，同 tag 会覆盖前一个（即续期）。
     *
     * @param delayMs 默认用一次性请求的整体超时；流式长任务（下载）须显式传空闲超时。
     */
    private fun scheduleTimeout(tag: String, delayMs: Long = OPERATION_TIMEOUT_MS, onTimeout: () -> Unit) {
        clearTimeout(tag)
        val runnable = Runnable {
            timeouts.remove(tag)
            onTimeout()
        }
        timeouts[tag] = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun clearTimeout(tag: String) {
        timeouts.remove(tag)?.let { mainHandler.removeCallbacks(it) }
    }

    private fun clearAllTimeouts() {
        timeouts.values.forEach { mainHandler.removeCallbacks(it) }
        timeouts.clear()
    }

    private fun updateState(transform: (MediaTaskUiState) -> MediaTaskUiState) {
        _uiState.value = transform(_uiState.value ?: MediaTaskUiState())
    }

    private fun updateStateOnMain(transform: (MediaTaskUiState) -> MediaTaskUiState) {
        runOnMain { updateState(transform) }
    }

    /** 已在主线程则直接执行，否则投递到主线程，避免重复 post 造成的时序抖动。 */
    private fun runOnMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    private fun showToast(resId: Int, vararg args: Any) {
        _toast.value = ToastMessage(resId, args.toList())
    }

    private fun showToastOnMain(resId: Int, vararg args: Any) {
        val message = ToastMessage(resId, args.toList())
        if (Looper.myLooper() == Looper.getMainLooper()) {
            _toast.value = message
        } else {
            mainHandler.post { _toast.value = message }
        }
    }
}