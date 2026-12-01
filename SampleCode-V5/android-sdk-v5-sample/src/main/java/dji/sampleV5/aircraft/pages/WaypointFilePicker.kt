package dji.sampleV5.aircraft.pages

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.activity.result.contract.ActivityResultContracts
import com.dji.industry.mission.DocumentsUtils
import dji.v5.utils.common.DocumentUtil
import java.io.File

/** Sample-owned Android file picker and storage permission flow. */
internal class WaypointFilePicker(private val fragment: WayPointV3Fragment, private val onPicked: (String) -> Unit) {
    private val launcher = fragment.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        if (response.resultCode == android.app.Activity.RESULT_OK) {
            response.data?.data?.let { uri ->
                val path = DocumentUtil.getPath(fragment.requireContext(), uri)
                if (!path.isNullOrEmpty()) onPicked(path)
            }
        }
    }

    fun show() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            fragment.startActivityForResult(Intent("android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"), REQUEST_STORAGE)
        } else launchPicker()
    }

    private fun launchPicker() = launcher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
        type = "application/*"
        addCategory(Intent.CATEGORY_OPENABLE)
    })

    fun requestWritePermission(path: String) {
        if (DocumentsUtils.checkWritableRootPath(fragment.context, path) || Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) return
        val storage = fragment.requireActivity().getSystemService(Context.STORAGE_SERVICE) as StorageManager
        storage.getStorageVolume(File(path))?.let {
            fragment.startActivityForResult(it.createOpenDocumentTreeIntent(), REQUEST_TREE)
        }
    }

    fun onActivityResult(requestCode: Int, response: Intent?) {
        when (requestCode) {
            REQUEST_STORAGE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) launchPicker()
            REQUEST_TREE -> {
                val intent = response ?: return
                val uri = intent.data ?: return
                val flags = intent.flags and (Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                fragment.requireContext().contentResolver.takePersistableUriPermission(uri, flags)
            }
        }
    }

    companion object {
        private const val REQUEST_TREE = 1
        private const val REQUEST_STORAGE = 2
    }
}
