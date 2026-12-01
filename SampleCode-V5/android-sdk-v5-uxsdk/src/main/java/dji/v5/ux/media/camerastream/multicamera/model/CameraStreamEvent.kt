package dji.v5.ux.media.camerastream.multicamera.model

import dji.sdk.keyvalue.value.flightassistant.VisionAssistDirection
import dji.v5.common.error.IDJIError

sealed class CameraStreamEvent {

    data class CaptureStarted(val fileName: String) : CameraStreamEvent() {
        val filePath: String
            get() = fileName
    }

    data class CaptureStopped(val fileName: String) : CameraStreamEvent() {
        val filePath: String
            get() = fileName
    }

    object CaptureAlreadyRunning : CameraStreamEvent()

    object CaptureNotRunning : CameraStreamEvent()

    data class FrameSaved(val filePath: String) : CameraStreamEvent()

    data class SaveFailed(val reason: String) : CameraStreamEvent()

    data class VisionAssistResult(
        val isSuccess: Boolean,
        val isEnabled: Boolean,
        val error: IDJIError?
    ) : CameraStreamEvent()

    data class VisionAssistDirectionResult(
        val isSuccess: Boolean,
        val direction: VisionAssistDirection,
        val error: IDJIError?
    ) : CameraStreamEvent()
}
