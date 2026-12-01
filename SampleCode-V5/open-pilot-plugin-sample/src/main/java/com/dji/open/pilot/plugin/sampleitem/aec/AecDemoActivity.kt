package com.dji.open.pilot.plugin.sampleitem.aec

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.databinding.ActivityAecDemoBinding
import com.dji.open.pilot.plugin.main.MainViewModel
import com.dji.open.pilot.plugin.sampleitem.aec.AecDemoViewModel.PendingOp
import dji.open.pilot.base.manager.aec.AecProjectionParams
import dji.open.pilot.base.manager.aec.AecProjectionStatus
import dji.open.pilot.client.manager.ServerState
import dji.sdk.keyvalue.value.common.ComponentIndexType

/** 保留文件选择、模型选择和投射操作的基础交互，不提供本地转换工具。 */
class AecDemoActivity : BaseDemoActivity() {
    private lateinit var binding: ActivityAecDemoBinding
    private val viewModel: AecDemoViewModel by viewModels()
    private val mainViewModel: MainViewModel by globalViewModels()
    private val cameras = listOf(ComponentIndexType.ALL) + ComponentIndexType.values().filter {
        it != ComponentIndexType.ALL && it != ComponentIndexType.UNKNOWN && it != ComponentIndexType.AGGREGATION
    }
    private lateinit var modelAdapter: ArrayAdapter<String>
    private var currentModels: List<String> = emptyList()
    private var restoredModel: String? = null
    private var connected = false
    private val filePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(viewModel::selectFile)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAecDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        restoredModel = savedInstanceState?.getString("aec_selected_model")
        binding.ivBack.setOnClickListener { finish() }
        binding.spinnerCamera.adapter = adapter(cameras.map { it.name })
        modelAdapter = adapter(mutableListOf())
        binding.spinnerModel.adapter = modelAdapter
        binding.spinnerModel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { refreshControls() }
            override fun onNothingSelected(parent: AdapterView<*>?) { refreshControls() }
        }
        binding.btnSelectFile.setOnClickListener { filePicker.launch("application/zip") }
        binding.btnImport.setOnClickListener { importModel() }
        binding.btnRefresh.setOnClickListener { viewModel.queryModelNames() }
        binding.btnStart.setOnClickListener {
            val name = selectedModel() ?: return@setOnClickListener
            val params = params() ?: return@setOnClickListener
            viewModel.startProjection(name, cameras[binding.spinnerCamera.selectedItemPosition], params)
        }
        binding.btnUpdate.setOnClickListener {
            val name = selectedModel() ?: return@setOnClickListener
            val params = params() ?: return@setOnClickListener
            viewModel.updateProjectionParams(name, params)
        }
        binding.btnStop.setOnClickListener { selectedModel()?.let(viewModel::stopProjection) }
        binding.btnRemove.setOnClickListener {
            val name = selectedModel() ?: return@setOnClickListener
            AlertDialog.Builder(this)
                .setTitle(R.string.aec_remove_confirm_title)
                .setMessage(getString(R.string.aec_remove_confirm_message, name))
                .setPositiveButton(R.string.aec_confirm) { _, _ -> viewModel.removeModel(name) }
                .setNegativeButton(R.string.aec_cancel, null).show()
        }

        mainViewModel.serverState.observe(this) { state ->
            connected = state == ServerState.CONNECTED
            binding.tvServerState.text = getString(R.string.aec_server_state,
                getString(if (connected) R.string.aec_server_connected else R.string.aec_server_disconnected))
            viewModel.onServerStateChanged(state)
            refreshControls()
        }
        viewModel.selectedFileName.observe(this) { renderSelectedFile(); refreshControls() }
        viewModel.isCopying.observe(this) { renderSelectedFile(); refreshControls() }
        viewModel.hasSelectedFile.observe(this) { refreshControls() }
        viewModel.importProgress.observe(this) { progress ->
            binding.tvImportProgress.visibility = if (progress == null) View.GONE else View.VISIBLE
            if (progress != null) binding.tvImportProgress.text = getString(R.string.aec_progress, progress)
        }
        viewModel.capabilityMax.observe(this) { max ->
            binding.tvCapability.text = if (max == null) getString(R.string.aec_capability_unknown)
                else getString(R.string.aec_capability_format, max)
            refreshControls()
        }
        viewModel.projectionState.observe(this) { renderProjectionState(); refreshControls() }
        viewModel.snapshotExpired.observe(this) { renderProjectionState() }
        viewModel.pendingOps.observe(this) { refreshControls() }
        viewModel.log.observe(this) { log ->
            binding.tvConsole.text = log
            binding.svConsole.post { binding.svConsole.fullScroll(View.FOCUS_DOWN) }
        }
        viewModel.toastEvent.observe(this) { event ->
            event.getContentIfNotHandled()?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
        }
        renderSelectedFile()
        renderProjectionState()
        refreshControls()
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        // 在系统恢复输入框之后应用文件名建议，配置重建不覆盖用户已经填写的名称。
        viewModel.nameSuggestion.observe(this) { event ->
            event.getContentIfNotHandled()?.let {
                if (binding.etModelName.text.isNullOrBlank()) binding.etModelName.setText(it)
            }
        }
        viewModel.modelNames.observe(this) { names ->
            val previous = viewModel.consumePreferredModel(names) ?: selectedModel() ?: restoredModel
            currentModels = names
            modelAdapter.clear()
            modelAdapter.addAll(names)
            modelAdapter.notifyDataSetChanged()
            if (names.isNotEmpty()) {
                binding.spinnerModel.setSelection(names.indexOf(previous).takeIf { it >= 0 } ?: 0)
                restoredModel = null
            }
            refreshControls()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("aec_selected_model", selectedModel())
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        viewModel.addListener()
    }

    override fun onStop() {
        viewModel.removeListener()
        super.onStop()
    }

    private fun importModel() {
        val name = binding.etModelName.text.toString().trim()
        if (name.isEmpty()) {
            Toast.makeText(this, R.string.aec_toast_name_required, Toast.LENGTH_SHORT).show()
            return
        }
        if (viewModel.hasSelectedFile.value != true) {
            Toast.makeText(this, R.string.aec_toast_no_file, Toast.LENGTH_SHORT).show()
            return
        }
        if (name in currentModels) {
            AlertDialog.Builder(this)
                .setTitle(R.string.aec_import_confirm_title)
                .setMessage(getString(R.string.aec_import_confirm_message, name))
                .setPositiveButton(R.string.aec_confirm) { _, _ -> viewModel.importModel(name) }
                .setNegativeButton(R.string.aec_cancel, null).show()
        } else viewModel.importModel(name)
    }

    private fun selectedModel(): String? = currentModels.getOrNull(binding.spinnerModel.selectedItemPosition)

    private fun renderSelectedFile() {
        binding.tvSelectedFile.text = if (viewModel.isCopying.value == true) getString(R.string.aec_copying)
            else viewModel.selectedFileName.value ?: getString(R.string.aec_no_file_selected)
    }

    private fun renderProjectionState() {
        val projections = viewModel.projectionState.value?.projections.orEmpty()
        binding.tvSnapshot.text = buildString {
            if (viewModel.snapshotExpired.value == true) append(getString(R.string.aec_snapshot_expired)).append('\n')
            if (projections.isEmpty()) append(getString(R.string.aec_snapshot_empty))
            projections.forEach {
                val status = when (it.status) {
                    AecProjectionStatus.STARTING -> R.string.aec_status_starting
                    AecProjectionStatus.PROJECTING -> R.string.aec_status_projecting
                    AecProjectionStatus.STOPPING -> R.string.aec_status_stopping
                    else -> R.string.aec_status_unknown
                }
                append("• ${it.modelName}\n  ${getString(status)}\n  camera=${it.componentIndex.name}")
                append("  offset(${it.params.offsetX}, ${it.params.offsetY}, ${it.params.offsetZ})\n")
            }
        }.trimEnd()
    }

    private fun refreshControls() {
        val pending = viewModel.pendingOps.value.orEmpty()
        val copying = viewModel.isCopying.value == true
        val importing = PendingOp.IMPORT in pending
        val ready = connected && viewModel.capabilityMax.value != null
        val name = selectedModel()
        val status = viewModel.projectionState.value?.projections?.firstOrNull { it.modelName == name }?.status
        setEnabled(binding.btnSelectFile, !copying && !importing)
        binding.etModelName.isEnabled = !copying && !importing
        setEnabled(binding.btnImport, ready && viewModel.hasSelectedFile.value == true && !copying && !importing)
        setEnabled(binding.btnRefresh, ready && pending.isEmpty())
        setEnabled(binding.spinnerModel, !copying && !importing && currentModels.isNotEmpty())
        setEnabled(binding.spinnerCamera, pending.isEmpty())
        listOf(binding.etOffsetX, binding.etOffsetY, binding.etOffsetZ).forEach { it.isEnabled = pending.isEmpty() }
        setEnabled(binding.btnStart, ready && pending.isEmpty() && name != null && status == null)
        setEnabled(binding.btnUpdate, ready && pending.isEmpty() && status == AecProjectionStatus.PROJECTING)
        setEnabled(binding.btnStop, connected && PendingOp.STOP !in pending && status != null)
        setEnabled(binding.btnRemove, ready && pending.isEmpty() && name != null && status == null)
    }

    private fun setEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        view.alpha = if (enabled) 1f else 0.5f
    }

    private fun params(): AecProjectionParams? {
        val values = listOf(binding.etOffsetX, binding.etOffsetY, binding.etOffsetZ).map {
            val text = it.text.toString().trim()
            if (text.isEmpty()) 0f else text.toFloatOrNull()
        }
        if (values.any { it == null || !it.isFinite() }) {
            Toast.makeText(this, R.string.aec_toast_offset_invalid, Toast.LENGTH_SHORT).show()
            return null
        }
        return AecProjectionParams.Builder()
            .setOffsetX(values[0]!!).setOffsetY(values[1]!!).setOffsetZ(values[2]!!).build()
    }

    private fun adapter(items: List<String>) = ArrayAdapter(this, android.R.layout.simple_spinner_item, items).apply {
        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
    }
}
