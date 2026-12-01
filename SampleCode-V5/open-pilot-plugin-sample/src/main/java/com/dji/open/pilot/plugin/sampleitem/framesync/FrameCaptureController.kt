package com.dji.open.pilot.plugin.sampleitem.framesync

import dji.v5.manager.datacenter.camera.FrameRawData
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** 管理独立的单帧快照，不操作码流订阅、预览或连续保存。 */
internal class FrameCaptureController(
    private val onStateChanged: (FrameCaptureState) -> Unit,
    directory: File,
    private val execution: FrameCaptureExecution = FrameCaptureExecution()
) {
    private val lock = Any()
    private val exporter = FrameCaptureExportWriter(File(directory, "captures"))
    private var state = FrameCaptureState()
    private var request: FrameCaptureRequest? = null
    private var captured: FrameCaptureSnapshot? = null
    private var deadline: ScheduledFuture<*>? = null
    private var isWorking = false
    private var isClosed = false

    fun snapshot(): FrameCaptureState = synchronized(lock) { state }

    fun arm(next: FrameCaptureRequest): Boolean {
        val changed = synchronized(lock) {
            if (isClosed || state.isBusy) return false
            captured = null
            request = next
            state = FrameCaptureState(
                revision = state.revision + 1, captureId = state.captureId + 1,
                phase = FrameCapturePhase.WAITING, isBusy = true
            )
            val id = state.captureId
            deadline = execution.timer.schedule({ timeout(id) }, execution.timeoutMillis, TimeUnit.MILLISECONDS)
            state
        }
        onStateChanged(changed)
        return true
    }

    /** 冻结同一次回调的编码帧和只读 AI 对象，不重新解析 SEI，不写文件。 */
    fun offer(sessionId: Long, sequence: Long, frame: FrameRawData) {
        val changed = synchronized(lock) {
            val pending = request ?: return
            if (isClosed || state.phase != FrameCapturePhase.WAITING || pending.streamSessionId != sessionId) return
            deadline?.cancel(false)
            deadline = null
            request = null
            if (frame.frame.size > MAX_CAPTURE_BYTES) {
                state = state.copy(revision = state.revision + 1, phase = FrameCapturePhase.FAILED,
                    isBusy = false, error = FrameCaptureError.FRAME_TOO_LARGE)
            } else {
                val metadata = FrameCaptureMetadata(
                    captureId = state.captureId, streamSessionId = sessionId, cameraName = pending.cameraName,
                    callbackSequence = sequence
                )
                val frozen = FrameCaptureSnapshot(metadata, frame.frame.copyOf(),
                    Collections.unmodifiableList(ArrayList(frame.aiResults)))
                captured = frozen
                state = state.copy(revision = state.revision + 1, phase = FrameCapturePhase.READY,
                    isBusy = false, metadata = metadata, report = FrameCaptureReport(metadata, frozen.aiResults))
            }
            state
        }
        onStateChanged(changed)
    }

    fun cancelPending() {
        val changed = synchronized(lock) {
            if (state.phase != FrameCapturePhase.WAITING && state.phase != FrameCapturePhase.EXPORTING) return
            deadline?.cancel(false)
            deadline = null
            request = null
            captured = null
            state = state.copy(revision = state.revision + 1, phase = FrameCapturePhase.CANCELLED,
                isBusy = isWorking, error = FrameCaptureError.SESSION_CHANGED)
            state
        }
        onStateChanged(changed)
    }

    fun export(): Boolean {
        val changed = synchronized(lock) {
            val frozen = captured ?: return false
            val report = state.report ?: return false
            if (isClosed || state.isBusy || state.phase != FrameCapturePhase.READY) return false
            isWorking = true
            state = state.copy(revision = state.revision + 1, phase = FrameCapturePhase.EXPORTING,
                isBusy = true, error = null, errorDetail = null)
            execution.worker.execute { exportFrame(frozen, report) }
            state
        }
        onStateChanged(changed)
        return true
    }

    fun close() {
        synchronized(lock) {
            if (isClosed) return
            isClosed = true
            deadline?.cancel(false)
            deadline = null
            request = null
            captured = null
        }
        execution.timer.shutdownNow()
        execution.worker.shutdown()
    }

    private fun timeout(id: Long) {
        val changed = synchronized(lock) {
            if (isClosed || state.captureId != id || state.phase != FrameCapturePhase.WAITING) return
            request = null
            deadline = null
            state = state.copy(revision = state.revision + 1, phase = FrameCapturePhase.FAILED,
                isBusy = false, error = FrameCaptureError.TIMEOUT)
            state
        }
        onStateChanged(changed)
    }

    private fun exportFrame(frozen: FrameCaptureSnapshot, report: FrameCaptureReport) {
        var paths: FrameCaptureExportPaths? = null
        var failure: String? = null
        try {
            paths = exporter.write(frozen, report)
        } catch (error: IOException) {
            failure = error.toString()
        } catch (error: RuntimeException) {
            failure = error.toString()
        }
        val changed = synchronized(lock) {
            if (isClosed || state.captureId != frozen.metadata.captureId || state.phase != FrameCapturePhase.EXPORTING) null else {
                isWorking = false
                state = state.copy(revision = state.revision + 1, phase = FrameCapturePhase.READY, isBusy = false,
                    exportPaths = paths, error = if (failure == null) null else FrameCaptureError.EXPORT_FAILED,
                    errorDetail = failure)
                state
            }
        }
        if (changed != null) onStateChanged(changed) else {
            paths?.let(exporter::remove)
            val settled = synchronized(lock) {
                isWorking = false
                if (isClosed) null else {
                    state = state.copy(revision = state.revision + 1, isBusy = false)
                    state
                }
            }
            settled?.let(onStateChanged)
        }
    }

    private companion object { const val MAX_CAPTURE_BYTES = 8 * 1024 * 1024 }
}
