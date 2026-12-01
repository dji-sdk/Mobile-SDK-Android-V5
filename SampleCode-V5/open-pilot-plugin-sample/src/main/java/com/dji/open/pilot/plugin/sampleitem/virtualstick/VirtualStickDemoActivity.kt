package com.dji.open.pilot.plugin.sampleitem.virtualstick

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.databinding.ActivityVirtualStickDemoBinding
import com.dji.open.pilot.plugin.main.MainViewModel
import com.dji.open.pilot.plugin.sampleitem.keymanager.keyvalue.KeyValueDialogUtil
import dji.v5.ux.flight.virtualstick.joystick.OnScreenJoystick
import dji.v5.ux.flight.virtualstick.joystick.OnScreenJoystickListener
import dji.v5.ux.flight.virtualstick.model.JoystickInputMapper
import dji.v5.ux.util.ToastUtils.showToast

/**
 * 虚拟摇杆演示页，功能对齐 android-sdk-v5-sample 的 VirtualStickFragment。
 */
class VirtualStickDemoActivity : BaseDemoActivity() {

    private lateinit var binding: ActivityVirtualStickDemoBinding
    private val mainViewModel: MainViewModel by globalViewModels()
    private val viewModel: VirtualStickDemoViewModel by viewModels {
        VirtualStickDemoViewModel.factory(applicationContext, mainViewModel)
    }

    private var isStopRequestedForFinish = false
    private var isServerConnected = false
    private var isVirtualStickEnabled = false
    private var isRcStickActive = false

    private val stopFinishTimeout = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityVirtualStickDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initViews()
        observeViewModel()
    }

    override fun onStart() {
        super.onStart()
        viewModel.onStart()
    }

    override fun onStop() {
        // 页面离开无条件触发安全停控
        viewModel.onStop()
        super.onStop()
    }

    private fun initViews() {
        binding.ivBack.setOnClickListener { requestStopAndFinish() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                requestStopAndFinish()
            }
        })
        binding.btnEnable.setOnClickListener { viewModel.enable() }
        binding.btnDisable.setOnClickListener { viewModel.disable() }
        binding.btnSpeed.setOnClickListener { showSpeedDialog() }
        binding.btnUseRcStick.setOnClickListener {
            viewModel.setUseRcStick(viewModel.useRcStick.value != true)
        }
        binding.btnAdvancedEnable.setOnClickListener { viewModel.enableAdvancedMode() }
        binding.btnAdvancedDisable.setOnClickListener { viewModel.disableAdvancedMode() }
        binding.btnSetParam.setOnClickListener { showParamDialog() }
        binding.btnSendParam.setOnClickListener { viewModel.sendAdvancedParam() }
        binding.btnTakeoff.setOnClickListener { viewModel.takeoff() }
        binding.btnLanding.setOnClickListener { viewModel.landing() }
        binding.leftStickView.setJoystickListener(object : OnScreenJoystickListener {
            override fun onTouch(joystick: OnScreenJoystick?, pX: Float, pY: Float) {
                val position = JoystickInputMapper.map(pX, pY)
                viewModel.setLeftPosition(position.horizontal, position.vertical)
            }
        })
        binding.rightStickView.setJoystickListener(object : OnScreenJoystickListener {
            override fun onTouch(joystick: OnScreenJoystick?, pX: Float, pY: Float) {
                val position = JoystickInputMapper.map(pX, pY)
                viewModel.setRightPosition(position.horizontal, position.vertical)
            }
        })
        binding.widgetHorizontalSituationIndicator.setSimpleModeEnable(false)
    }

    private fun observeViewModel() {
        viewModel.statusText.observe(this) { binding.tvStatus.text = it }
        viewModel.simulatorStatusText.observe(this) { binding.tvSimulatorStatus.text = it }
        viewModel.isEnabled.observe(this) { isEnabled ->
            isVirtualStickEnabled = isEnabled
            applyControlState()
        }
        viewModel.isConnected.observe(this) { isConnected ->
            isServerConnected = isConnected
            binding.tvServerState.text = getString(
                if (isConnected) {
                    R.string.module_virtual_stick_server_connected
                } else {
                    R.string.module_virtual_stick_server_disconnected
                }
            )
            applyControlState()
        }
        viewModel.useRcStick.observe(this) { isActive ->
            isRcStickActive = isActive
            binding.btnUseRcStick.alpha = if (isActive) 1f else 0.6f
            applyControlState()
        }
        viewModel.messageEvent.observe(this) { event ->
            event.getContentIfNotHandled()?.let { messageRes -> showToast(getString(messageRes)) }
        }
        viewModel.stopCompletedEvent.observe(this) { event ->
            event.getContentIfNotHandled()
            if (isStopRequestedForFinish) {
                binding.root.removeCallbacks(stopFinishTimeout)
                finish()
            }
        }
    }

    private fun applyControlState() {
        binding.btnEnable.isEnabled = isServerConnected && !isVirtualStickEnabled
        binding.btnDisable.isEnabled = isServerConnected && isVirtualStickEnabled
        binding.btnSpeed.isEnabled = isServerConnected
        binding.btnUseRcStick.isEnabled = isServerConnected
        binding.btnAdvancedEnable.isEnabled = isServerConnected
        binding.btnAdvancedDisable.isEnabled = isServerConnected
        binding.btnSetParam.isEnabled = isServerConnected
        binding.btnSendParam.isEnabled = isServerConnected
        binding.btnTakeoff.isEnabled = isServerConnected
        binding.btnLanding.isEnabled = isServerConnected
        val canTouchStick = isServerConnected && isVirtualStickEnabled && !isRcStickActive
        binding.leftStickView.isEnabled = canTouchStick
        binding.rightStickView.isEnabled = canTouchStick
    }

    private fun showSpeedDialog() {
        val speedLevels = VirtualStickDemoViewModel.SPEED_LEVELS
        val labels = speedLevels.map { it.toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.module_virtual_stick_speed)
            .setItems(labels) { _, which -> viewModel.setSpeedLevel(speedLevels[which]) }
            .show()
    }

    private fun showParamDialog() {
        KeyValueDialogUtil.showInputDialog(
            this,
            getString(R.string.module_virtual_stick_param_hint),
            viewModel.paramJson.value.orEmpty(),
            "",
            false
        ) { value -> value?.let { viewModel.updateAdvancedParam(it) } }
    }

    private fun requestStopAndFinish() {
        if (isStopRequestedForFinish) {
            return
        }
        isStopRequestedForFinish = true
        viewModel.triggerSafetyStop()
        binding.root.postDelayed(stopFinishTimeout, STOP_FINISH_TIMEOUT_MS)
    }

    companion object {
        private const val STOP_FINISH_TIMEOUT_MS = 1500L
    }
}
