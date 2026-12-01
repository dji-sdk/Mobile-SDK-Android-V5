package com.dji.open.pilot.plugin.sampleitem.camerastream

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.viewModels
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity
import com.dji.open.pilot.plugin.common.globalViewModels
import com.dji.open.pilot.plugin.databinding.ActivityCameraStreamDemoBinding
import com.dji.open.pilot.plugin.main.MainViewModel
import dji.sdk.keyvalue.value.common.ComponentIndexType

/**
 * 多路视频解码演示页，对齐 sample 的 `CameraStreamListFragment`。
 *
 * 本页只负责 TopBar、连接状态与相机列表容器：为每个可用相机等分一列 [FrameLayout]，
 * 再用 [CameraStreamCellFragment] 填充（每个 cell 自带 SurfaceView 与全套控件）。
 * 单相机时 cell 换用横向大画面布局。
 *
 * 插件相比 sample 多一项：Pilot 断连时移除所有 cell（跨进程必需，sample 单进程无此场景）。
 */
class MultiCameraStreamDemoActivity : BaseDemoActivity() {

    private lateinit var binding: ActivityCameraStreamDemoBinding

    private val mainViewModel: MainViewModel by globalViewModels()
    private val viewModel: MultiCameraStreamDemoViewModel by viewModels {
        MultiCameraStreamDemoViewModel.factory(mainViewModel)
    }

    private var renderedCameras: List<ComponentIndexType> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCameraStreamDemoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.ivBack.setOnClickListener { finish() }
        observeViewModel()
    }

    private fun observeViewModel() {
        viewModel.availableCameras.observe(this) { cameras -> renderCameras(cameras) }
        viewModel.isConnected.observe(this) { isConnected ->
            binding.tvConnection.setText(
                if (isConnected == true) {
                    R.string.module_camera_stream_connected
                } else {
                    R.string.module_camera_stream_disconnected
                }
            )
            if (isConnected != true) {
                // 断连：移除全部 cell，重连后由相机列表回调重建
                renderCameras(emptyList())
            }
        }
    }

    private fun renderCameras(cameras: List<ComponentIndexType>) {
        if (cameras == renderedCameras) {
            return
        }
        renderedCameras = cameras
        removeAllCells()
        binding.tvMessage.visibility = if (cameras.isEmpty()) View.VISIBLE else View.GONE
        if (cameras.isEmpty()) {
            return
        }
        val transaction = supportFragmentManager.beginTransaction()
        val isOnlyOneCamera = cameras.size == 1
        cameras.forEach { cameraIndex ->
            val cellContainer = FrameLayout(this).apply { id = View.generateViewId() }
            binding.llCameraPreviewList.addView(
                cellContainer,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            )
            transaction.replace(
                cellContainer.id,
                CameraStreamCellFragment.newInstance(cameraIndex, isOnlyOneCamera),
                cameraIndex.name
            )
        }
        transaction.commitAllowingStateLoss()
    }

    private fun removeAllCells() {
        val transaction = supportFragmentManager.beginTransaction()
        supportFragmentManager.fragments.forEach { transaction.remove(it) }
        transaction.commitAllowingStateLoss()
        binding.llCameraPreviewList.removeAllViews()
    }
}
