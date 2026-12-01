package com.dji.open.pilot.plugin.sampleitem.simulator

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.databinding.ActivitySimulatorDemoBinding
import dji.v5.ux.util.ToastUtils.showToast

/**
 * 模拟器演示页，功能对齐 android-sdk-v5-sample 的 SimulatorFragment。
 */
class SimulatorDemoActivity : BaseDemoActivity() {

    private lateinit var binding: ActivitySimulatorDemoBinding
    private val viewModel: SimulatorDemoViewModel by viewModels {
        SimulatorDemoViewModel.factory(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySimulatorDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initViews()
        observeViewModel()
    }

    override fun onStart() {
        super.onStart()
        viewModel.onStart()
    }

    override fun onStop() {
        viewModel.onStop()
        super.onStop()
    }

    private fun initViews() {
        binding.ivBack.setOnClickListener { finish() }
        binding.etLatitude.setText(SimulatorDemoViewModel.DEFAULT_LATITUDE)
        binding.etLongitude.setText(SimulatorDemoViewModel.DEFAULT_LONGITUDE)
        binding.etGps.setText(SimulatorDemoViewModel.DEFAULT_SATELLITE_COUNT)
        binding.etAreaCode.setText(SimulatorDemoViewModel.DEFAULT_AREA_CODE)
        binding.btnEnable.setOnClickListener {
            viewModel.enableSimulator(
                binding.etLatitude.text.toString(),
                binding.etLongitude.text.toString(),
                binding.etGps.text.toString()
            )
        }
        binding.btnDisable.setOnClickListener { viewModel.disableSimulator() }
        binding.btnSetAreaCode.setOnClickListener {
            viewModel.updateAreaCode(binding.etAreaCode.text.toString())
        }
        binding.btnQuickArea.setOnClickListener { showQuickAreaDialog() }
    }

    private fun observeViewModel() {
        viewModel.statusText.observe(this) { status -> binding.tvStatus.text = status }
        viewModel.isEnabled.observe(this) { isEnabled ->
            binding.btnEnable.isEnabled = !isEnabled
            binding.btnDisable.isEnabled = isEnabled
        }
        viewModel.messageEvent.observe(this) { event ->
            event.getContentIfNotHandled()?.let { messageRes -> showToast(getString(messageRes)) }
        }
        viewModel.quickAreaEvent.observe(this) { event ->
            event.getContentIfNotHandled()?.let { area ->
                binding.etLatitude.setText(area.latitude.toString())
                binding.etLongitude.setText(area.longitude.toString())
                binding.etAreaCode.setText(area.areaCode)
            }
        }
    }

    private fun showQuickAreaDialog() {
        val areas = SimulatorDemoViewModel.quickAreas
        val names = areas.map { getString(it.nameRes) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.module_simulator_quick_area)
            .setItems(names) { _, which ->
                viewModel.selectQuickArea(areas[which], binding.etGps.text.toString())
            }
            .show()
    }
}
