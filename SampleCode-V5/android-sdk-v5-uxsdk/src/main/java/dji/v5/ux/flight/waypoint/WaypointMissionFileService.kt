package dji.v5.ux.flight.waypoint

import android.content.Context
import android.system.Os
import com.dji.wpmzsdk.common.data.HeightMode
import com.dji.wpmzsdk.manager.WPMZManager
import dji.sdk.wpmz.value.mission.Wayline
import dji.sdk.wpmz.value.mission.WaylineActionType
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Blocking file operations: call on an IO worker. Rewrites replace the source only after success. */
class WaypointMissionFileService {
    fun initialize(context: Context) = WPMZManager.getInstance().init(context.applicationContext)

    fun parseWaylines(path: String): List<Wayline> =
        WPMZManager.getInstance().getKMZInfo(path).waylineWaylinesParseInfo.waylines

    fun containsSpecialActions(wayline: Wayline): Boolean = wayline.actionGroups.any { group ->
        group.actions.any { it.actionType == WaylineActionType.MEGAPHONE || it.actionType == WaylineActionType.SEARCHLIGHT }
    }

    fun convertKML(path: String, outputPath: String, heightMode: HeightMode): Boolean =
        WPMZManager.getInstance().transKMLtoKMZ(path, outputPath, heightMode)

    fun generate(path: String, settings: WaypointMissionSettings, drafts: List<WaypointDraft>) {
        require(drafts.isNotEmpty()) { "At least one waypoint is required" }
        val destination = File(path).absoluteFile
        withReplacement(destination) { temporary ->
            WPMZManager.getInstance().generateKMZFile(
                temporary.path, WaypointTemplateBuilder.createWaylineMission(),
                WaypointTemplateBuilder.createMissionConfig(settings), WaypointTemplateBuilder.createTemplate(drafts)
            )
            validateArchive(temporary)
        }
    }

    fun readWPML(path: String): String = ZipFile(path).use { archive ->
        val entry = archive.getEntry(WAYLINES_ENTRY) ?: throw IOException("KMZ is missing $WAYLINES_ENTRY")
        archive.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    fun writeWPML(path: String, content: String) {
        val destination = File(path).absoluteFile
        withReplacement(destination) { temporary ->
            ZipFile(destination).use { archive ->
                requireNotNull(archive.getEntry(WAYLINES_ENTRY)) { "KMZ is missing $WAYLINES_ENTRY" }
                ZipOutputStream(temporary.outputStream().buffered()).use { output ->
                    val entries = archive.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val replacement = ZipEntry(entry.name).apply {
                            time = entry.time
                            comment = entry.comment
                            extra = entry.extra
                        }
                        output.putNextEntry(replacement)
                        if (entry.name == WAYLINES_ENTRY) output.write(content.toByteArray(Charsets.UTF_8))
                        else archive.getInputStream(entry).use { it.copyTo(output) }
                        output.closeEntry()
                    }
                }
            }
            validateArchive(temporary)
        }
    }

    private fun validateArchive(file: File) {
        ZipFile(file).use { archive ->
            requireNotNull(archive.getEntry(WAYLINES_ENTRY)) { "Generated KMZ is missing $WAYLINES_ENTRY" }
        }
    }

    private fun withReplacement(destination: File, write: (File) -> Unit) = synchronized(WRITE_LOCK) {
        val parent = requireNotNull(destination.parentFile)
        require(parent.isDirectory) { "Mission directory does not exist: $parent" }
        val temporary = File.createTempFile("waypoint-", ".kmz", parent)
        try {
            write(temporary)
            // POSIX rename within the same directory atomically replaces the destination.
            Os.rename(temporary.absolutePath, destination.absolutePath)
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                dji.v5.utils.common.LogUtils.e("WaypointMissionFileService", "Could not delete $temporary")
            }
        }
    }

    companion object {
        // Shared by every service instance; bounds memory and serializes the full read/write/replace transaction.
        private val WRITE_LOCK = Any()
        const val WAYLINES_ENTRY = "wpmz/waylines.wpml"
    }
}
