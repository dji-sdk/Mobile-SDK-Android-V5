package com.dji.open.pilot.plugin.sampleitem.camerastream

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.main.MainViewModel
import dji.sdk.keyvalue.value.airlink.ChannelPriority
import dji.sdk.keyvalue.value.camera.CameraMode
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.camerastream.multicamera.model.CameraStreamCapability
import dji.v5.ux.media.camerastream.multicamera.model.CapabilityState
import dji.v5.ux.util.ToastUtils.showToast

/**
 * 单个相机的预览与控制 cell，对齐 sample 的 `CameraStreamDetailFragment`。
 *
 * 画面用裸 [SurfaceView] + `putCameraStreamSurface`（不经 FPVWidget），
 * `surfaceCreated / surfaceChanged / surfaceDestroyed` 成对 put/remove。
 *
 * 与 sample 的三处刻意差异：
 * 1. 镜头 RadioButton 按 `availableLensList` 动态生成，不在 XML 里静态写 13 项；
 * 2. 码率用内联 `et_bitrate`，sample 用 `KeyValueDialogUtil` 弹窗（插件无该工具类）；
 * 3. **不在进入页面时自动调 enableStream**（sample 会调一次）。远程模式下该能力被 MSDK 屏蔽，
 *    自动调用只会在开页时弹一条「不支持」提示，无任何收益。
 */
class CameraStreamCellFragment : Fragment() {

    private val mainViewModel: MainViewModel by globalViewModels()

    /**
     * cell 作用域的 ViewModel。
     * 插件只引了 `androidx.fragment:fragment`（非 ktx），没有 `by viewModels()` 扩展，
     * 因此这里直接用 [ViewModelProvider]；作用域仍是本 Fragment，销毁即 onCleared。
     */
    private val viewModel: CameraStreamCellViewModel by lazy {
        ViewModelProvider(
            this,
            CameraStreamCellViewModel.factory(mainViewModel)
        )[CameraStreamCellViewModel::class.java]
    }

    private lateinit var tvCameraName: TextView
    private lateinit var cameraSurfaceView: SurfaceView
    private lateinit var rgScale: RadioGroup
    private lateinit var rgLensType: RadioGroup
    private lateinit var rgAssistViewDirection: RadioGroup
    private lateinit var rgStreamPriority: RadioGroup
    private lateinit var tvCapabilityReason: TextView
    private lateinit var btnDownloadYuv: TextView
    private lateinit var btnCloseOrOpen: TextView
    private lateinit var btnVisionAssistCloseOrOpen: TextView
    private lateinit var btnBeginDownloadStream: TextView
    private lateinit var btnStopDownloadStream: TextView
    private lateinit var etBitrate: EditText
    private lateinit var btnSetStreamEncodeBitrate: TextView
    private lateinit var btnGetStreamEncodeBitrate: TextView
    private lateinit var btnChangeCameraMode: TextView

    private lateinit var cameraIndex: ComponentIndexType
    private var isOnlyOneCamera = false

    private var surface: Surface? = null
    private var surfaceWidth = -1
    private var surfaceHeight = -1
    private var scaleType = ICameraStreamManager.ScaleType.CENTER_INSIDE

    private var capabilities: Map<CameraStreamCapability, CapabilityState> = emptyMap()
    private var isOperationsEnabled = false
    private var isStreamOn = false
    private var isVisionAssistOn = false
    private var currentLens = CameraVideoStreamSourceType.DEFAULT_CAMERA
    private val checkingHintShownCapabilities = mutableSetOf<CameraStreamCapability>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraIndex = ComponentIndexType.find(arguments?.getInt(KEY_CAMERA_INDEX, 0) ?: 0)
        isOnlyOneCamera = arguments?.getBoolean(KEY_ONLY_ONE_CAMERA, false) ?: false
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val layoutId = if (isOnlyOneCamera) {
            R.layout.fragment_camera_stream_cell_single
        } else {
            R.layout.fragment_camera_stream_cell
        }
        return inflater.inflate(layoutId, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindViews(view)
        bindListeners()
        applyVisionAssistVisibility()
        viewModel.setCameraIndex(cameraIndex)
        observeViewModel()
    }

    override fun onDestroyView() {
        surface?.let { viewModel.removeCameraStreamSurface(it) }
        surface = null
        surfaceWidth = 0
        surfaceHeight = 0
        super.onDestroyView()
    }

    //region 视图绑定

    private fun bindViews(view: View) {
        tvCameraName = view.findViewById(R.id.tv_camera_name)
        cameraSurfaceView = view.findViewById(R.id.sv_camera)
        rgScale = view.findViewById(R.id.rg_scale)
        rgLensType = view.findViewById(R.id.rg_lens_type)
        rgAssistViewDirection = view.findViewById(R.id.rg_assist_view_direction)
        rgStreamPriority = view.findViewById(R.id.rg_stream_priority)
        tvCapabilityReason = view.findViewById(R.id.tv_capability_reason)
        btnDownloadYuv = view.findViewById(R.id.btn_download_yuv)
        btnCloseOrOpen = view.findViewById(R.id.btn_close_or_open)
        btnVisionAssistCloseOrOpen = view.findViewById(R.id.btn_vision_assist_close_or_open)
        btnBeginDownloadStream = view.findViewById(R.id.btn_begin_download_stream)
        btnStopDownloadStream = view.findViewById(R.id.btn_stop_download_stream)
        etBitrate = view.findViewById(R.id.et_bitrate)
        btnSetStreamEncodeBitrate = view.findViewById(R.id.btn_set_stream_encode_bitrate)
        btnGetStreamEncodeBitrate = view.findViewById(R.id.btn_get_stream_encode_bitrate)
        btnChangeCameraMode = view.findViewById(R.id.btn_change_camera_mode)
    }

    private fun bindListeners() {
        cameraSurfaceView.holder.addCallback(cameraSurfaceCallback)
        rgScale.setOnCheckedChangeListener(onScaleChangeListener)
        rgLensType.setOnCheckedChangeListener(onLensChangeListener)
        rgAssistViewDirection.setOnCheckedChangeListener(onAssistViewDirectionChangeListener)
        rgStreamPriority.setOnCheckedChangeListener(onStreamPriorityChangeListener)

        btnDownloadYuv.setOnClickListener { showYuvFormatDialog() }
        btnCloseOrOpen.setOnClickListener {
            notifyIfChecking(CameraStreamCapability.STREAM_ENABLE)
            viewModel.enableStream(!isStreamOn)
        }
        btnVisionAssistCloseOrOpen.setOnClickListener {
            notifyIfChecking(CameraStreamCapability.VISION_ASSIST)
            viewModel.enableVisionAssist(!isVisionAssistOn)
        }
        btnBeginDownloadStream.setOnClickListener {
            notifyIfChecking(CameraStreamCapability.RAW)
            viewModel.beginRawCapture()
        }
        btnStopDownloadStream.setOnClickListener { viewModel.stopRawCapture() }
        btnSetStreamEncodeBitrate.setOnClickListener { setBitrateFromInput() }
        btnGetStreamEncodeBitrate.setOnClickListener { showBitrate() }
        btnChangeCameraMode.setOnClickListener { showCameraModeDialog() }
    }

    /** 仅 VISION_ASSIST / FPV 两路相机支持辅助视觉，对齐 sample 的显隐规则 */
    private fun applyVisionAssistVisibility() {
        val isVisionAssistCamera = cameraIndex == ComponentIndexType.VISION_ASSIST ||
            cameraIndex == ComponentIndexType.FPV
        val visibility = if (isVisionAssistCamera) View.VISIBLE else View.GONE
        rgAssistViewDirection.visibility = visibility
        btnVisionAssistCloseOrOpen.visibility = visibility
    }

    //endregion
    //region 状态订阅

    private fun observeViewModel() {
        viewModel.cameraName.observe(viewLifecycleOwner) { name ->
            if (name.isNotEmpty()) {
                tvCameraName.text = name
            }
        }
        viewModel.availableLensList.observe(viewLifecycleOwner) { renderLensOptions(it) }
        viewModel.currentLens.observe(viewLifecycleOwner) { lens ->
            currentLens = lens
            checkLens(lens)
        }
        viewModel.cameraStreamEnableMap.observe(viewLifecycleOwner) { enableMap ->
            enableMap[cameraIndex]?.let { applyStreamEnableState(it) }
        }
        viewModel.isVisionAssistEnabled.observe(viewLifecycleOwner) { isEnabled ->
            isVisionAssistOn = isEnabled == true
            btnVisionAssistCloseOrOpen.setText(
                if (isVisionAssistOn) {
                    R.string.module_camera_stream_vision_assist_on
                } else {
                    R.string.module_camera_stream_vision_assist_off
                }
            )
        }
        viewModel.visionAssistViewDirection.observe(viewLifecycleOwner) { direction ->
            checkByTag(rgAssistViewDirection, direction.name, onAssistViewDirectionChangeListener)
        }
        viewModel.visionAssistViewDirectionRange.observe(viewLifecycleOwner) {
            renderVisionAssistDirections(it)
        }
        viewModel.capabilityStates.observe(viewLifecycleOwner) { states ->
            capabilities = states
            applyControlStates()
        }
        viewModel.isOperationsEnabled.observe(viewLifecycleOwner) { isEnabled ->
            onOperationsEnabledChanged(isEnabled == true)
        }
        viewModel.messageEvent.observe(viewLifecycleOwner) { event ->
            event.getContentIfNotHandled()?.let { messageRes ->
                showToast(getString(messageRes, *event.arguments.toTypedArray()))
            }
        }
    }

    /** 重连后 model 已重新 setup 并还原 activeCameraIndex，此处补回 Surface 绑定 */
    private fun onOperationsEnabledChanged(isEnabled: Boolean) {
        val wasEnabled = isOperationsEnabled
        isOperationsEnabled = isEnabled
        applyControlStates()
        if (isEnabled && !wasEnabled) {
            updateCameraStream()
        }
    }

    private fun applyStreamEnableState(isEnabled: Boolean) {
        isStreamOn = isEnabled
        btnCloseOrOpen.setText(
            if (isEnabled) {
                R.string.module_camera_stream_enable_on
            } else {
                R.string.module_camera_stream_enable_off
            }
        )
        tvCameraName.setTextColor(if (isEnabled) Color.GREEN else Color.RED)
    }

    //endregion
    //region 镜头与方向选项

    /**
     * 按可用镜头动态重建 RadioButton。
     * tag 取 [CameraVideoStreamSourceType.value]、text 取枚举名，两者直接由枚举导出，
     * 不会与 XML 里手写的字面量漂移。
     */
    private fun renderLensOptions(lensList: List<CameraVideoStreamSourceType>) {
        rgLensType.setOnCheckedChangeListener(null)
        if (rgLensType.childCount > 1) {
            rgLensType.removeViews(1, rgLensType.childCount - 1)
        }
        if (lensList.isEmpty()) {
            rgLensType.visibility = View.GONE
            rgLensType.setOnCheckedChangeListener(onLensChangeListener)
            return
        }
        rgLensType.visibility = View.VISIBLE
        lensList.forEach { rgLensType.addView(createLensRadioButton(it)) }
        rgLensType.setOnCheckedChangeListener(onLensChangeListener)
        applyGateToGroup(rgLensType, CameraStreamCapability.LENS)
        checkLens(currentLens)
    }

    private fun createLensRadioButton(lens: CameraVideoStreamSourceType): RadioButton {
        return (LayoutInflater.from(requireContext()).inflate(
            R.layout.item_camera_stream_radio_button,
            rgLensType,
            false
        ) as RadioButton).apply {
            id = View.generateViewId()
            tag = lens.value().toString()
            text = lens.name
        }
    }

    private fun checkLens(lens: CameraVideoStreamSourceType) {
        checkByTag(rgLensType, lens.value().toString(), onLensChangeListener)
    }

    private fun renderVisionAssistDirections(directions: List<VisionAssistDirection>) {
        if (cameraIndex != ComponentIndexType.VISION_ASSIST &&
            cameraIndex != ComponentIndexType.FPV
        ) {
            return
        }
        forEachRadioButton(rgAssistViewDirection) { it.visibility = View.GONE }
        if (directions.isEmpty()) {
            rgAssistViewDirection.visibility = View.GONE
            return
        }
        rgAssistViewDirection.visibility = View.VISIBLE
        directions.forEach { direction ->
            rgAssistViewDirection.findViewWithTag<View>(direction.name)?.visibility = View.VISIBLE
        }
    }

    /** 选中 tag 对应项时先摘掉监听，避免把「同步 UI」误当成「用户操作」下发到底层 */
    private fun checkByTag(
        group: RadioGroup,
        tag: String,
        listener: RadioGroup.OnCheckedChangeListener
    ) {
        val target = group.findViewWithTag<View>(tag)
        if (target !is RadioButton) {
            return
        }
        group.setOnCheckedChangeListener(null)
        group.check(target.id)
        group.setOnCheckedChangeListener(listener)
        target.visibility = View.VISIBLE
    }

    private fun forEachRadioButton(group: RadioGroup, action: (RadioButton) -> Unit) {
        for (index in 0 until group.childCount) {
            (group.getChildAt(index) as? RadioButton)?.let(action)
        }
    }

    //endregion
    //region Surface 绑定

    private val cameraSurfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            surface = holder.surface
        }

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            surfaceWidth = width
            surfaceHeight = height
            updateCameraStream()
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            surfaceWidth = 0
            surfaceHeight = 0
            updateCameraStream()
        }
    }

    private fun updateCameraStream() {
        val currentSurface = surface
        if (surfaceWidth <= 0 || surfaceHeight <= 0 || currentSurface == null) {
            currentSurface?.let { viewModel.removeCameraStreamSurface(it) }
            return
        }
        updateStreamPriority()
        viewModel.putCameraStreamSurface(currentSurface, surfaceWidth, surfaceHeight, scaleType)
    }

    private fun updateStreamPriority() {
        checkByTag(
            rgStreamPriority,
            viewModel.getStreamPriority().name,
            onStreamPriorityChangeListener
        )
    }

    //endregion
    //region 能力门禁

    /**
     * 门禁三档，口径与 [CapabilityState.isUsable] 一致：
     * SUPPORTED 正常、CHECKING 可点但视觉弱化、UNSUPPORTED 禁用。
     * 只有 UNSUPPORTED 才禁用，否则 YUV / 裸码流 / 码率会因「要点了才支持」而永久点不动。
     */
    private fun applyControlStates() {
        applyGateToGroup(rgScale, null)
        applyGateToGroup(rgLensType, CameraStreamCapability.LENS)
        applyGateToGroup(rgAssistViewDirection, CameraStreamCapability.VISION_ASSIST)
        applyGateToGroup(rgStreamPriority, CameraStreamCapability.STREAM_PRIORITY)

        btnDownloadYuv.applyGate(CameraStreamCapability.YUV)
        btnCloseOrOpen.applyGate(CameraStreamCapability.STREAM_ENABLE)
        btnVisionAssistCloseOrOpen.applyGate(CameraStreamCapability.VISION_ASSIST)
        btnBeginDownloadStream.applyGate(CameraStreamCapability.RAW)
        btnStopDownloadStream.applyGate(CameraStreamCapability.RAW)
        etBitrate.applyGate(CameraStreamCapability.BITRATE)
        btnSetStreamEncodeBitrate.applyGate(CameraStreamCapability.BITRATE)
        btnGetStreamEncodeBitrate.applyGate(CameraStreamCapability.BITRATE)
        btnChangeCameraMode.applyGate(CameraStreamCapability.CAMERA_MODE)

        updateCapabilityReason()
    }

    /** [capability] 为 null 表示只受连接门禁约束（如缩放，只影响本地渲染参数） */
    private fun View.applyGate(capability: CameraStreamCapability?) {
        val state = capability?.let { capabilityStateOf(it) }
        val isAllowed = isOperationsEnabled && state?.isUsable != false
        isEnabled = isAllowed
        alpha = when {
            !isAllowed -> DISABLED_ALPHA
            state is CapabilityState.CHECKING -> UNCONFIRMED_ALPHA
            else -> ENABLED_ALPHA
        }
    }

    private fun applyGateToGroup(group: RadioGroup, capability: CameraStreamCapability?) {
        group.applyGate(capability)
        forEachRadioButton(group) { it.applyGate(capability) }
    }

    /** 只展示 UNSUPPORTED 的确定性原因；CHECKING 不常驻刷屏，改为点击时提示一次 */
    private fun updateCapabilityReason() {
        val reasons = GATED_CAPABILITIES
            .mapNotNull { capabilityStateOf(it) as? CapabilityState.UNSUPPORTED }
            .map { getString(it.reasonResId) }
            .distinct()
        tvCapabilityReason.visibility = if (reasons.isEmpty()) View.GONE else View.VISIBLE
        tvCapabilityReason.text = reasons.joinToString("\n")
    }

    private fun notifyIfChecking(capability: CameraStreamCapability) {
        if (capabilityStateOf(capability) !is CapabilityState.CHECKING) {
            return
        }
        if (!checkingHintShownCapabilities.add(capability)) {
            return
        }
        showToast(getString(R.string.module_camera_stream_capability_checking))
    }

    private fun capabilityStateOf(capability: CameraStreamCapability): CapabilityState =
        capabilities[capability] ?: CapabilityState.CHECKING

    //endregion
    //region 控件事件

    private val onScaleChangeListener = RadioGroup.OnCheckedChangeListener { _, checkedId ->
        scaleType = when (checkedId) {
            R.id.rb_center_crop -> ICameraStreamManager.ScaleType.CENTER_CROP
            R.id.rb_fix_xy -> ICameraStreamManager.ScaleType.FIX_XY
            else -> ICameraStreamManager.ScaleType.CENTER_INSIDE
        }
        updateCameraStream()
    }

    private val onLensChangeListener = RadioGroup.OnCheckedChangeListener { group, checkedId ->
        val tag = group.findViewById<RadioButton>(checkedId)?.tag as? String
            ?: return@OnCheckedChangeListener
        val lensValue = tag.toIntOrNull() ?: return@OnCheckedChangeListener
        notifyIfChecking(CameraStreamCapability.LENS)
        viewModel.changeLens(CameraVideoStreamSourceType.find(lensValue))
    }

    private val onAssistViewDirectionChangeListener =
        RadioGroup.OnCheckedChangeListener { group, checkedId ->
            val tag = group.findViewById<RadioButton>(checkedId)?.tag as? String
                ?: return@OnCheckedChangeListener
            notifyIfChecking(CameraStreamCapability.VISION_ASSIST)
            viewModel.setVisionAssistDirection(VisionAssistDirection.valueOf(tag))
        }

    private val onStreamPriorityChangeListener =
        RadioGroup.OnCheckedChangeListener { group, checkedId ->
            val tag = group.findViewById<RadioButton>(checkedId)?.tag as? String
                ?: return@OnCheckedChangeListener
            notifyIfChecking(CameraStreamCapability.STREAM_PRIORITY)
            viewModel.setStreamPriority(ChannelPriority.valueOf(tag))
        }

    private fun showYuvFormatDialog() {
        notifyIfChecking(CameraStreamCapability.YUV)
        val labels = YUV_FORMAT_LABELS.map { getString(it) }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.module_camera_stream_yuv_dialog_title)
            .setItems(labels) { _, which ->
                viewModel.captureYuv(YUV_FORMATS[which], labels[which])
            }
            .show()
    }

    private fun showCameraModeDialog() {
        notifyIfChecking(CameraStreamCapability.CAMERA_MODE)
        val labels = arrayOf(
            getString(R.string.module_camera_stream_camera_mode_photo),
            getString(R.string.module_camera_stream_camera_mode_video)
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.module_camera_stream_camera_mode)
            .setItems(labels) { _, which -> viewModel.changeCameraMode(CAMERA_MODES[which]) }
            .show()
    }

    private fun setBitrateFromInput() {
        val bitrate = etBitrate.text.toString().trim().toIntOrNull()
        if (bitrate == null || bitrate <= 0) {
            showToast(getString(R.string.module_camera_stream_bitrate_invalid))
            return
        }
        notifyIfChecking(CameraStreamCapability.BITRATE)
        viewModel.setBitrate(bitrate)
    }

    private fun showBitrate() {
        val bitrate = viewModel.getBitrate() ?: return
        showToast(getString(R.string.module_camera_stream_bitrate) + ": " + bitrate)
    }

    //endregion

    companion object {
        private const val KEY_CAMERA_INDEX = "cameraIndex"
        private const val KEY_ONLY_ONE_CAMERA = "onlyOneCamera"

        private const val ENABLED_ALPHA = 1f
        private const val UNCONFIRMED_ALPHA = 0.7f
        private const val DISABLED_ALPHA = 0.5f

        private val YUV_FORMAT_LABELS = listOf(
            R.string.module_camera_stream_yuv_format_i420,
            R.string.module_camera_stream_yuv_format_i444,
            R.string.module_camera_stream_yuv_format_nv21,
            R.string.module_camera_stream_yuv_format_yuy2,
            R.string.module_camera_stream_yuv_format_rgba
        )

        private val YUV_FORMATS = listOf(
            ICameraStreamManager.FrameFormat.YUV420_888,
            ICameraStreamManager.FrameFormat.YUV444_888,
            ICameraStreamManager.FrameFormat.NV21,
            ICameraStreamManager.FrameFormat.YUY2,
            ICameraStreamManager.FrameFormat.RGBA_8888
        )

        private val CAMERA_MODES = listOf(CameraMode.PHOTO_NORMAL, CameraMode.VIDEO_NORMAL)

        private val GATED_CAPABILITIES = listOf(
            CameraStreamCapability.LENS,
            CameraStreamCapability.VISION_ASSIST,
            CameraStreamCapability.STREAM_ENABLE,
            CameraStreamCapability.STREAM_PRIORITY,
            CameraStreamCapability.YUV,
            CameraStreamCapability.RAW,
            CameraStreamCapability.BITRATE,
            CameraStreamCapability.CAMERA_MODE
        )

        fun newInstance(
            cameraIndex: ComponentIndexType,
            isOnlyOneCamera: Boolean
        ): CameraStreamCellFragment {
            return CameraStreamCellFragment().apply {
                arguments = Bundle().apply {
                    putInt(KEY_CAMERA_INDEX, cameraIndex.value())
                    putBoolean(KEY_ONLY_ONE_CAMERA, isOnlyOneCamera)
                }
            }
        }
    }
}
