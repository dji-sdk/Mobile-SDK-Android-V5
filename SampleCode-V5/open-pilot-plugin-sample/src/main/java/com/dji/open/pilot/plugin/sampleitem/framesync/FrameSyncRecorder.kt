package com.dji.open.pilot.plugin.sampleitem.framesync

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

enum class FrameSyncRecordingPhase { IDLE, SAVING, CLOSING, FINISHED, FAILED }
enum class FrameSyncSaveError { IO, QUEUE_LIMIT }

data class FrameSyncRecordingState(
    val revision: Long = 0,
    val phase: FrameSyncRecordingPhase = FrameSyncRecordingPhase.IDLE,
    val filePath: String? = null,
    val savedFrames: Long = 0,
    val savedBytes: Long = 0,
    val error: FrameSyncSaveError? = null,
    val errorDetail: String? = null
)

/** 含 SEI 原始帧的串行保存器；所有已接纳帧写入完成后才关闭文件。 */
class FrameSyncRecorder internal constructor(
    private val onStateChanged: (FrameSyncRecordingState) -> Unit,
    private val executor: ExecutorService = Executors.newSingleThreadExecutor(),
    private val openOutput: (File) -> OutputStream = { FileOutputStream(it) }
) {
    private class SaveSession(val output: OutputStream) {
        var isStopping = false
        var error: FrameSyncSaveError? = null
    }

    private val lock = Any()
    private var session: SaveSession? = null
    private var state = FrameSyncRecordingState()
    private var pendingFrames = 0
    private var pendingBytes = 0L
    private var isClosed = false

    fun snapshot(): FrameSyncRecordingState = synchronized(lock) { state }

    fun start(file: File): Boolean {
        val outcome = synchronized(lock) {
            if (isClosed || state.phase == FrameSyncRecordingPhase.SAVING
                || state.phase == FrameSyncRecordingPhase.CLOSING) return false
            try {
                val parent = file.parentFile
                if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
                    throw IOException("无法创建码流保存目录")
                }
                session = SaveSession(openOutput(file))
                state = FrameSyncRecordingState(
                    revision = state.revision + 1,
                    phase = FrameSyncRecordingPhase.SAVING,
                    filePath = file.absolutePath
                )
                true to state
            } catch (error: IOException) {
                state = FrameSyncRecordingState(
                    revision = state.revision + 1,
                    phase = FrameSyncRecordingPhase.FAILED,
                    filePath = file.absolutePath,
                    error = FrameSyncSaveError.IO,
                    errorDetail = error.message
                )
                false to state
            }
        }
        onStateChanged(outcome.second)
        return outcome.first
    }

    /** frame 必须是可持有的完整帧数组，入队后调用方不可修改。 */
    fun append(frame: ByteArray): Boolean {
        var rejectedState: FrameSyncRecordingState? = null
        val isAccepted = synchronized(lock) {
            val current = session ?: return false
            if (isClosed || current.isStopping) return false
            if (pendingFrames >= MAX_PENDING_FRAMES || frame.size > MAX_PENDING_BYTES - pendingBytes) {
                current.error = FrameSyncSaveError.QUEUE_LIMIT
                rejectedState = stopLocked(current, FrameSyncSaveError.QUEUE_LIMIT)
                false
            } else {
                pendingFrames++
                pendingBytes += frame.size
                executor.execute { writeFrame(current, frame) }
                true
            }
        }
        rejectedState?.let(onStateChanged)
        return isAccepted
    }

    fun stop(): Boolean {
        val snapshot = synchronized(lock) {
            val current = session ?: return false
            if (current.isStopping) return false
            stopLocked(current, state.error)
        }
        onStateChanged(snapshot)
        return true
    }

    fun close() {
        val snapshot = synchronized(lock) {
            if (isClosed) return
            isClosed = true
            val current = session
            if (current != null && !current.isStopping) stopLocked(current, state.error) else null
        }
        executor.shutdown()
        snapshot?.let(onStateChanged)
    }

    private fun stopLocked(current: SaveSession, error: FrameSyncSaveError?): FrameSyncRecordingState {
        current.isStopping = true
        state = state.copy(
            revision = state.revision + 1,
            phase = FrameSyncRecordingPhase.CLOSING,
            error = error
        )
        executor.execute { closeOutput(current) }
        return state
    }

    private fun writeFrame(current: SaveSession, frame: ByteArray) {
        var snapshot: FrameSyncRecordingState? = null
        try {
            val canWrite = synchronized(lock) { current.error != FrameSyncSaveError.IO }
            if (canWrite) {
                current.output.write(frame)
                snapshot = synchronized(lock) {
                    state = state.copy(
                        revision = state.revision + 1,
                        savedFrames = state.savedFrames + 1,
                        savedBytes = state.savedBytes + frame.size
                    )
                    state
                }
            }
        } catch (error: IOException) {
            snapshot = synchronized(lock) {
                current.error = FrameSyncSaveError.IO
                state = state.copy(error = FrameSyncSaveError.IO, errorDetail = error.message)
                if (!current.isStopping) stopLocked(current, FrameSyncSaveError.IO) else {
                    state = state.copy(revision = state.revision + 1)
                    state
                }
            }
        } finally {
            synchronized(lock) {
                pendingFrames--
                pendingBytes -= frame.size
            }
        }
        snapshot?.let(onStateChanged)
    }

    private fun closeOutput(current: SaveSession) {
        var failure: IOException? = null
        try {
            current.output.flush()
        } catch (error: IOException) {
            failure = error
        } finally {
            try {
                current.output.close()
            } catch (error: IOException) {
                failure = error
            }
        }
        val snapshot = synchronized(lock) {
            if (failure != null) {
                current.error = FrameSyncSaveError.IO
                state = state.copy(error = FrameSyncSaveError.IO, errorDetail = failure.message)
            }
            state = state.copy(
                revision = state.revision + 1,
                phase = if (current.error == null) FrameSyncRecordingPhase.FINISHED else FrameSyncRecordingPhase.FAILED
            )
            state
        }
        onStateChanged(snapshot)
    }

    private companion object {
        const val MAX_PENDING_BYTES = 8L * 1024 * 1024
        const val MAX_PENDING_FRAMES = 120
    }
}
