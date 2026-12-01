package dji.sampleV5.aircraft.pages

import android.view.Surface
import android.view.SurfaceHolder
import dji.sampleV5.aircraft.models.CameraStreamDetailVM
import dji.v5.manager.interfaces.ICameraStreamManager

/** View-owned surface binding using the existing MultiCameraStreamWidgetModel-backed facade. */
internal class IntelligentFlightCameraHost(private val cameraViewModel: CameraStreamDetailVM) : SurfaceHolder.Callback {
    private var surface: Surface? = null
    private var width = 0
    private var height = 0

    override fun surfaceCreated(holder: SurfaceHolder) {
        surface = holder.surface
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surface = holder.surface
        this.width = width
        this.height = height
        updateCameraStream()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) = detach()

    fun updateCameraStream() {
        val currentSurface = surface ?: return
        if (width <= 0 || height <= 0 || !currentSurface.isValid) {
            cameraViewModel.removeCameraStreamSurface(currentSurface)
            return
        }
        cameraViewModel.putCameraStreamSurface(currentSurface, width, height, ICameraStreamManager.ScaleType.FIX_XY)
    }

    fun detach() {
        surface?.let { cameraViewModel.removeCameraStreamSurface(it) }
        surface = null
        width = 0
        height = 0
    }
}
