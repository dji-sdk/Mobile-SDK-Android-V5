package com.dji.open.pilot.plugin.sampleitem.framesync

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService

enum class FrameCapturePhase { IDLE, WAITING, READY, EXPORTING, CANCELLED, FAILED }
enum class FrameCaptureError { TIMEOUT, SESSION_CHANGED, FRAME_TOO_LARGE, EXPORT_FAILED }

data class FrameCaptureRequest(val cameraName: String, val streamSessionId: Long)
data class FrameCaptureExportPaths(val rawFile: String, val reportFile: String)
data class FrameCaptureState(
    val revision: Long = 0,
    val captureId: Long = 0,
    val phase: FrameCapturePhase = FrameCapturePhase.IDLE,
    val isBusy: Boolean = false,
    val metadata: FrameCaptureMetadata? = null,
    val report: FrameCaptureReport? = null,
    val exportPaths: FrameCaptureExportPaths? = null,
    val error: FrameCaptureError? = null,
    val errorDetail: String? = null
)

internal data class FrameCaptureExecution(
    val worker: ExecutorService = Executors.newSingleThreadExecutor(),
    val timer: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor(),
    val timeoutMillis: Long = 5000
)
