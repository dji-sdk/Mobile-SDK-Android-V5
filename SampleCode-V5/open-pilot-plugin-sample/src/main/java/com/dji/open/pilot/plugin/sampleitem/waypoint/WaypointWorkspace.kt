package com.dji.open.pilot.plugin.sampleitem.waypoint

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.lifecycle.MutableLiveData
import com.dji.wpmzsdk.common.data.HeightMode
import dji.v5.ux.flight.waypoint.WaypointMissionModel
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** URI staging only; all KMZ/WPML business remains in the shared file service. */
class WaypointWorkspace(context: Context, private val model: WaypointMissionModel) {
    private val application = context.applicationContext
    private val root = File(application.filesDir, "waypoint/session-${UUID.randomUUID()}")
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isClosed = AtomicBoolean(false)
    val isBusy = MutableLiveData(false)

    init { model.files.initialize(application) }

    fun newVersion(basename: String): File {
        val directory = File(root, UUID.randomUUID().toString())
        check(directory.mkdirs()) { "Cannot create mission directory" }
        return File(directory, basename)
    }

    fun importUri(uri: Uri, mode: HeightMode): File {
        val displayName = application.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        } ?: uri.lastPathSegment ?: "route.kmz"
        val basename = displayName.substringAfterLast('/').substringAfterLast('\\')
        require(basename.isNotBlank() && basename != "." && basename != "..") { "Invalid filename" }
        val extension = basename.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        require(extension == "kmz" || extension == "kml") { "Select a KMZ or KML file" }
        val staged = newVersion(basename)
        requireNotNull(application.contentResolver.openInputStream(uri)) { "Cannot read selected document" }.use { source ->
            staged.outputStream().use { destination -> source.copyTo(destination) }
        }
        if (extension == "kmz") return staged
        val converted = File(staged.parentFile, basename.substringBeforeLast('.') + ".kmz")
        check(model.files.convertKML(staged.path, converted.path, mode) && converted.isFile) { "KML conversion failed" }
        return converted
    }

    fun <T> submit(work: () -> T, callback: (Result<T>) -> Unit) {
        if (isClosed.get() || isBusy.value == true) return
        isBusy.value = true
        try {
            executor.execute {
                val outcome = runCatching(work)
                mainHandler.post {
                    if (!isClosed.get()) {
                        isBusy.value = false
                        callback(outcome)
                    }
                }
            }
        } catch (error: java.util.concurrent.RejectedExecutionException) {
            isBusy.value = false
            callback(Result.failure(error))
        }
    }

    fun close() {
        isClosed.set(true)
        executor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
    }
}
