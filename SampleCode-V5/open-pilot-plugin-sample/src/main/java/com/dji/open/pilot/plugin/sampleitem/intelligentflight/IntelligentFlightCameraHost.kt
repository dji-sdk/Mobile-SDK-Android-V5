package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.view.SurfaceHolder
import android.view.SurfaceView
import dji.sdk.keyvalue.value.camera.CameraVideoStreamSourceType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.v5.manager.interfaces.ICameraStreamManager
import dji.v5.ux.media.camerastream.multicamera.MultiCameraStreamWidgetModel

/** Owns this page's preview only; cleanup never releases another consumer's model. */
internal class IntelligentFlightCameraHost(private val view: SurfaceView) : SurfaceHolder.Callback {
    val model = MultiCameraStreamWidgetModel()
    private var cameraIndex = ComponentIndexType.LEFT_OR_MAIN
    private var isActive = false

    init {
        view.holder.addCallback(this)
    }

    fun start() {
        if (isActive) return
        isActive = true
        model.setup()
        model.setActiveCameraIndex(cameraIndex)
        updatePreview()
    }

    fun stop() {
        if (!isActive) return
        isActive = false
        model.removeCameraStreamSurface(view.holder.surface)
        model.cleanup()
    }

    fun selectCamera(index: ComponentIndexType) {
        cameraIndex = index
        model.removeCameraStreamSurface(view.holder.surface)
        model.setActiveCameraIndex(index)
        updatePreview()
    }

    fun selectLens(lens: CameraVideoStreamSourceType) {
        model.changeCameraLens(lens)
        updatePreview()
    }

    fun updatePreview() {
        val surface = view.holder.surface
        if (!isActive || !surface.isValid || view.width <= 0 || view.height <= 0) return
        model.putCameraStreamSurface(surface, view.width, view.height, ICameraStreamManager.ScaleType.FIX_XY)
    }

    override fun surfaceCreated(holder: SurfaceHolder) = updatePreview()
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = updatePreview()
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (isActive) model.removeCameraStreamSurface(holder.surface)
    }

    fun destroy() {
        stop()
        view.holder.removeCallback(this)
    }
}
