package dji.v5.ux.media.camerastream.multicamera.internal

import dji.v5.utils.common.LogUtils
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

internal data class FrameSaveResult(val file: File?, val error: Exception?)

internal class CameraStreamCaptureStore(
    private val directoryProvider: () -> File = { File(LogUtils.getLogPath()) },
    private val yuvDirectoryProvider: () -> File = { File(LogUtils.getLogPath() + "STREAM_PIC") },
    // 每次调用须返回新的执行器实例；close() 会关闭当前实例并在下次写入时重新创建
    private val executorFactory: () -> Executor = { Executors.newSingleThreadExecutor() }
) {

    private var streamFile: File? = null
    private var streamOutputStream: FileOutputStream? = null

    // 惰性创建：close() 释放后置空，下一次写入会按需重建，避免 cleanup 后写入抛 RejectedExecutionException
    private var streamExecutor: Executor? = null
    private val executor: Executor
        get() = streamExecutor ?: executorFactory().also { streamExecutor = it }

    val isStreamCaptureActive: Boolean
        get() = streamFile != null

    fun startStreamCapture(fileName: String): File {
        val directory = directoryProvider()
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val file = File(directory, fileName)
        streamFile = file
        streamOutputStream = FileOutputStream(file)
        return file
    }

    fun writeStreamFrame(data: ByteArray, offset: Int, length: Int) {
        val outputStream = streamOutputStream ?: return
        try {
            executor.execute {
                try {
                    outputStream.write(data, offset, length)
                } catch (e: Exception) {
                    LogUtils.e(TAG, "writeStreamFrame failed", e)
                }
            }
        } catch (e: Exception) {
            // 例如 close() 后执行器被释放或拒绝，必须记录而非静默吞掉
            LogUtils.e(TAG, "submit stream frame failed", e)
        }
    }

    fun stopStreamCapture(): File? {
        val file = streamFile
        try {
            streamOutputStream?.flush()
            streamOutputStream?.close()
        } catch (e: Exception) {
            LogUtils.e(TAG, "stopStreamCapture failed", e)
        } finally {
            streamOutputStream = null
            streamFile = null
        }
        return file
    }

    fun saveYuvFrame(
        frameData: ByteArray,
        offset: Int,
        length: Int,
        fileName: String
    ): File {
        val directory = yuvDirectoryProvider()
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val file = File(directory.absolutePath, fileName)
        FileOutputStream(file).use { outputStream ->
            outputStream.write(frameData, offset, length)
            outputStream.flush()
        }
        return file
    }

    /**
     * 将 YUV 帧写入提交到后台执行器，避免在相机回调线程做文件 IO。
     * 单线程执行器保证写入顺序；执行器在 [close] 后按需重建。
     */
    fun saveYuvFrameAsync(
        frameData: ByteArray,
        offset: Int,
        length: Int,
        fileName: String,
        onResult: (FrameSaveResult) -> Unit
    ) {
        try {
            executor.execute {
                try {
                    val file = saveYuvFrame(frameData, offset, length, fileName)
                    onResult(FrameSaveResult(file, null))
                } catch (e: Exception) {
                    LogUtils.e(TAG, "saveYuvFrameAsync failed", e)
                    onResult(FrameSaveResult(null, e))
                }
            }
        } catch (e: Exception) {
            LogUtils.e(TAG, "submit yuv frame failed", e)
            onResult(FrameSaveResult(null, e))
        }
    }

    fun close() {
        stopStreamCapture()
        (streamExecutor as? ExecutorService)?.shutdownNow()
        streamExecutor = null
    }

    private companion object {
        private const val TAG = "CameraStreamCaptureStore"
    }
}
