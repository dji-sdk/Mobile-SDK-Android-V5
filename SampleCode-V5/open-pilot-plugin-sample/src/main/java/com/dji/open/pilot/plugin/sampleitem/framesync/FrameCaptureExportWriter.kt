package com.dji.open.pilot.plugin.sampleitem.framesync

import com.google.gson.GsonBuilder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** 单帧与 JSON 共用唯一目录；失败或任务失效时仅清理本任务创建的文件。 */
internal class FrameCaptureExportWriter(private val directory: File) {
    fun write(snapshot: FrameCaptureSnapshot, report: FrameCaptureReport): FrameCaptureExportPaths {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建截帧导出目录")
        val camera = snapshot.metadata.cameraName.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val folder = File(directory, "capture_${camera}_${snapshot.metadata.captureId}_${System.nanoTime()}")
        if (!folder.mkdir()) throw IOException("无法创建本次截帧目录")
        val paths = FrameCaptureExportPaths(File(folder, "frame.raw").absolutePath, File(folder, "report.json").absolutePath)
        try {
            FileOutputStream(paths.rawFile).use { it.write(snapshot.bytes); it.flush() }
            val json = GsonBuilder().serializeNulls().setPrettyPrinting().create().toJson(report)
            FileOutputStream(paths.reportFile).use { it.write(json.toByteArray(Charsets.UTF_8)); it.flush() }
            return paths
        } catch (error: IOException) {
            remove(paths)
            throw error
        } catch (error: RuntimeException) {
            remove(paths)
            throw error
        }
    }

    fun remove(paths: FrameCaptureExportPaths) {
        val raw = File(paths.rawFile)
        File(paths.reportFile).delete()
        raw.delete()
        raw.parentFile?.delete()
    }

}
