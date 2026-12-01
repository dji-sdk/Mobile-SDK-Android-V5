package com.dji.open.pilot.plugin.sampleitem.filetransfer

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import dji.open.pilot.base.manager.file.FileTransferDestination
import dji.open.pilot.client.manager.file.FileTransferManager
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError

class FileTransferDemoViewModel : ViewModel() {

    val selectedDestination = MutableLiveData(FileTransferDestination.PLUGIN_PRIVATE)
    val deleteCandidates = MutableLiveData<List<String>?>()
    val toastMessage = MutableLiveData<String?>()
    val isOperating = MutableLiveData(false)

    fun selectDestination(destination: FileTransferDestination) {
        selectedDestination.value = destination
    }

    fun upload(filePath: String, fileName: String) {
        if (isOperating.value == true) {
            return
        }
        val destination = selectedDestination.value ?: FileTransferDestination.PLUGIN_PRIVATE
        isOperating.value = true
        toastMessage.value = "Uploading $fileName"
        FileTransferManager.getInstance().pushFileToRemoteDest(
            filePath,
            destination,
            object : CommonCallbacks.CompletionCallbackWithProgress<Double> {
                override fun onProgressUpdate(progress: Double) = Unit

                override fun onSuccess() {
                    isOperating.postValue(false)
                    toastMessage.postValue("Upload succeeded: $fileName -> ${destination.name}")
                }

                override fun onFailure(error: IDJIError) {
                    isOperating.postValue(false)
                    toastMessage.postValue("Upload failed: ${error.errorCode()} ${error.description()}")
                }
            }
        )
    }

    fun queryDeleteCandidates() {
        if (isOperating.value == true) {
            return
        }
        val destination = selectedDestination.value ?: FileTransferDestination.PLUGIN_PRIVATE
        isOperating.value = true
        FileTransferManager.getInstance().queryFileListFromRemote(
            destination,
            object : CommonCallbacks.CompletionCallbackWithParam<List<String>> {
                override fun onSuccess(files: List<String>) {
                    isOperating.postValue(false)
                    if (files.isEmpty()) {
                        toastMessage.postValue("${destination.name} is empty")
                    } else {
                        deleteCandidates.postValue(files.sorted())
                    }
                }

                override fun onFailure(error: IDJIError) {
                    isOperating.postValue(false)
                    toastMessage.postValue("Query failed: ${error.errorCode()} ${error.description()}")
                }
            }
        )
    }

    fun delete(fileName: String) {
        if (isOperating.value == true) {
            return
        }
        val destination = selectedDestination.value ?: FileTransferDestination.PLUGIN_PRIVATE
        isOperating.value = true
        FileTransferManager.getInstance().deleteFileFromRemote(
            fileName,
            destination,
            object : CommonCallbacks.CompletionCallback {
                override fun onSuccess() {
                    isOperating.postValue(false)
                    toastMessage.postValue("Delete succeeded: $fileName from ${destination.name}")
                }

                override fun onFailure(error: IDJIError) {
                    isOperating.postValue(false)
                    toastMessage.postValue("Delete failed: ${error.errorCode()} ${error.description()}")
                }
            }
        )
    }

    fun consumeDeleteCandidates() {
        deleteCandidates.value = null
    }

    fun consumeToast() {
        toastMessage.value = null
    }
}
