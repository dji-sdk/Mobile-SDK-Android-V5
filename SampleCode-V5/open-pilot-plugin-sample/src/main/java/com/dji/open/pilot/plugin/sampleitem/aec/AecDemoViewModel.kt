package com.dji.open.pilot.plugin.sampleitem.aec

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.Event
import dji.open.pilot.base.manager.aec.AecCapabilities
import dji.open.pilot.base.manager.aec.AecProjectionParams
import dji.open.pilot.client.manager.ServerState
import dji.open.pilot.client.manager.aec.AecManager
import dji.open.pilot.client.manager.aec.AecProjectionState
import dji.open.pilot.client.manager.aec.IAecManagerListener
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** AecManager 基础示例；仅将系统选择的 ZIP 复制到缓存，不转换或修改源文件。 */
class AecDemoViewModel(application: Application) : AndroidViewModel(application) {
    enum class PendingOp { IMPORT, START, UPDATE, STOP, REMOVE }

    private val manager = AecManager.getInstance()
    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor()
    private val cache = File(application.cacheDir, "aec_import")
    private var cleared = false
    private var copying = false
    private var selectedFile: File? = null
    private val submittedFiles = HashMap<Long, File>()
    private var sequence = 0L
    private var querySequence = 0L
    private val pending = HashMap<PendingOp, Long>()
    private var preferredModel: String? = null
    private var listening = false
    private var serverState: ServerState? = null
    private val messages = ArrayDeque<String>()

    private val _modelNames = MutableLiveData<List<String>>(emptyList())
    val modelNames: LiveData<List<String>> = _modelNames
    private val _capabilityMax = MutableLiveData<Int?>(null)
    val capabilityMax: LiveData<Int?> = _capabilityMax
    private val _projectionState = MutableLiveData<AecProjectionState>()
    val projectionState: LiveData<AecProjectionState> = _projectionState
    private val _snapshotExpired = MutableLiveData(false)
    val snapshotExpired: LiveData<Boolean> = _snapshotExpired
    private val _pendingOps = MutableLiveData<Set<PendingOp>>(emptySet())
    val pendingOps: LiveData<Set<PendingOp>> = _pendingOps
    private val _selectedFileName = MutableLiveData<String?>(null)
    val selectedFileName: LiveData<String?> = _selectedFileName
    private val _hasSelectedFile = MutableLiveData(false)
    val hasSelectedFile: LiveData<Boolean> = _hasSelectedFile
    private val _isCopying = MutableLiveData(false)
    val isCopying: LiveData<Boolean> = _isCopying
    private val _importProgress = MutableLiveData<Double?>(null)
    val importProgress: LiveData<Double?> = _importProgress
    private val _nameSuggestion = MutableLiveData<Event<String>>()
    val nameSuggestion: LiveData<Event<String>> = _nameSuggestion
    private val _toastEvent = MutableLiveData<Event<Int>>()
    val toastEvent: LiveData<Event<Int>> = _toastEvent
    private val _log = MutableLiveData("")
    val log: LiveData<String> = _log

    private val listener = object : IAecManagerListener {
        override fun onCapabilitiesChanged(capabilities: AecCapabilities) {
            _capabilityMax.postValue(capabilities.maxConcurrentProjectionCount)
            appendLog("onCapabilitiesChanged: maxConcurrentProjectionCount=${capabilities.maxConcurrentProjectionCount}")
        }

        override fun onProjectionStateChanged(state: AecProjectionState) {
            _projectionState.postValue(state)
            appendLog("onProjectionStateChanged: ${state.projections.size} projection(s)")
        }
    }

    fun addListener() {
        if (listening) return
        listening = true
        manager.addAecManagerListener(listener)
        queryModelNames()
    }

    fun removeListener() {
        if (!listening) return
        listening = false
        manager.removeAecManagerListener(listener)
    }

    /** 断连后不重放操作；旧回调仅释放自己的导入副本，不能覆盖新操作状态。 */
    fun onServerStateChanged(state: ServerState) {
        if (state == serverState) return
        val previous = serverState
        serverState = state
        if (state == ServerState.CONNECTED) {
            _snapshotExpired.postValue(false)
            queryModelNames()
        } else {
            synchronized(lock) {
                if (pending.isNotEmpty()) appendLog("Disconnected; operation results unknown: ${pending.keys}")
                pending.clear()
                ++querySequence
                _pendingOps.postValue(emptySet())
                _importProgress.postValue(null)
            }
            _capabilityMax.postValue(null)
            if (previous == ServerState.CONNECTED) _snapshotExpired.postValue(true)
        }
    }

    /** URI 元数据、打开与流式复制均在 worker 执行；成功后才替换旧的已选文件。 */
    fun selectFile(uri: Uri) {
        synchronized(lock) {
            if (cleared || copying || PendingOp.IMPORT in pending) return
            copying = true
            _isCopying.value = true
        }
        executor.execute {
            var temporary: File? = null
            try {
                val resolver = getApplication<Application>().contentResolver
                val displayName = runCatching {
                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }
                }.getOrNull() ?: uri.lastPathSegment ?: "model.zip"
                if (!cache.isDirectory && !cache.mkdirs()) throw IOException("cannot create import cache")
                val file = File.createTempFile("selected-", ".zip", cache)
                temporary = file
                val input = resolver.openInputStream(uri) ?: throw IOException("cannot open selected ZIP")
                input.use { source ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (synchronized(lock) { cleared }) return@execute
                            val count = source.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                    }
                }
                synchronized(lock) {
                    if (cleared) return@execute
                    selectedFile?.takeIf { !submittedFiles.containsValue(it) }?.delete()
                    selectedFile = file
                    temporary = null
                    _selectedFileName.postValue(displayName)
                    _hasSelectedFile.postValue(true)
                    _nameSuggestion.postValue(Event(displayName.replace(Regex("(?i)\\.zip$"), "")))
                }
                appendLog("Selected AEC ZIP: $displayName")
            } catch (error: Exception) {
                if (!synchronized(lock) { cleared }) {
                    appendLog("File selection failed: ${error.message}")
                    _toastEvent.postValue(Event(R.string.aec_toast_copy_failed))
                }
            } finally {
                temporary?.delete()
                synchronized(lock) {
                    copying = false
                    _isCopying.postValue(false)
                }
            }
        }
    }

    fun importModel(name: String) {
        val file: File
        val token: Long
        synchronized(lock) {
            if (copying) return
            file = selectedFile ?: run {
                _toastEvent.postValue(Event(R.string.aec_toast_no_file))
                return
            }
            token = begin(PendingOp.IMPORT) ?: return
            submittedFiles[token] = file
        }
        _importProgress.postValue(0.0)
        manager.importModel(name, file.absolutePath, object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
            override fun onProgressUpdate(progress: Double) {
                synchronized(lock) {
                    if (pending[PendingOp.IMPORT] == token) _importProgress.postValue(progress)
                }
            }

            override fun onSuccess() {
                if (!finishImport(token, file)) return
                synchronized(lock) { preferredModel = name }
                appendLog("importModel($name): SUCCESS")
                queryModelNames()
            }

            override fun onFailure(error: IDJIError) {
                if (finishImport(token, file)) appendError("importModel", error)
            }
        })
    }

    private fun finishImport(token: Long, file: File): Boolean = synchronized(lock) {
        val current = finish(PendingOp.IMPORT, token)
        submittedFiles.remove(token)
        if (current) _importProgress.postValue(null)
        if (current && selectedFile == file) {
            selectedFile = null
            _selectedFileName.postValue(null)
            _hasSelectedFile.postValue(false)
        }
        if (file != selectedFile && !submittedFiles.containsValue(file)) file.delete()
        current
    }

    fun queryModelNames() {
        val token = synchronized(lock) { ++querySequence }
        manager.queryModelNames(object : CommonCallbacks.CompletionCallbackWithParam<List<String>> {
            override fun onSuccess(names: List<String>) {
                synchronized(lock) {
                    if (cleared || token != querySequence) return
                    _modelNames.postValue(names)
                }
                appendLog("queryModelNames: $names")
            }
            override fun onFailure(error: IDJIError) {
                if (synchronized(lock) { !cleared && token == querySequence }) appendError("queryModelNames", error)
            }
        })
    }

    fun consumePreferredModel(names: List<String>): String? = synchronized(lock) {
        preferredModel?.takeIf { it in names }?.also { preferredModel = null }
    }

    fun startProjection(name: String, camera: ComponentIndexType, params: AecProjectionParams) {
        val token = begin(PendingOp.START) ?: return
        if (camera == ComponentIndexType.ALL) {
            manager.startProjection(name, params, completion(PendingOp.START, token))
        } else {
            manager.startProjection(name, camera, params, completion(PendingOp.START, token))
        }
    }

    fun updateProjectionParams(name: String, params: AecProjectionParams) {
        val token = begin(PendingOp.UPDATE) ?: return
        manager.updateProjectionParams(name, params, completion(PendingOp.UPDATE, token))
    }

    fun stopProjection(name: String) {
        val token = begin(PendingOp.STOP) ?: return
        manager.stopProjection(name, completion(PendingOp.STOP, token))
    }

    fun removeModel(name: String) {
        val token = begin(PendingOp.REMOVE) ?: return
        manager.removeModel(name, completion(PendingOp.REMOVE, token))
    }

    private fun begin(op: PendingOp): Long? = synchronized(lock) {
        if (cleared || op in pending) return null
        val token = ++sequence
        pending[op] = token
        _pendingOps.postValue(pending.keys.toSet())
        token
    }

    private fun finish(op: PendingOp, token: Long): Boolean = synchronized(lock) {
        if (cleared || pending[op] != token) return false
        pending.remove(op)
        _pendingOps.postValue(pending.keys.toSet())
        true
    }

    private fun completion(op: PendingOp, token: Long) = object : CommonCallbacks.CompletionCallback {
        override fun onSuccess() {
            if (!finish(op, token)) return
            appendLog("${op.name}: SUCCESS")
            if (op == PendingOp.REMOVE) queryModelNames()
        }
        override fun onFailure(error: IDJIError) {
            if (finish(op, token)) appendError(op.name, error)
        }
    }

    private fun appendError(action: String, error: IDJIError) {
        appendLog("$action: FAILED ${error.errorCode()} ${error.description()}")
    }

    private fun appendLog(message: String) = synchronized(lock) {
        messages.addLast(message)
        if (messages.size > 100) messages.removeFirst()
        _log.postValue(messages.joinToString("\n"))
    }

    override fun onCleared() {
        removeListener()
        synchronized(lock) {
            cleared = true
            selectedFile?.takeIf { !submittedFiles.containsValue(it) }?.delete()
            selectedFile = null
        }
        // 复制中的流在 worker 的 use/finally 中释放；提交中的文件由对应回调释放。
        executor.shutdown()
        super.onCleared()
    }
}
