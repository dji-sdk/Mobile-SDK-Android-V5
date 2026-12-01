package dji.v5.ux.media.camerastream.multicamera.model

import androidx.annotation.StringRes

enum class CameraStreamCapability {
    CAMERA_LIST,
    SURFACE,
    LENS,
    VISION_ASSIST,
    STREAM_ENABLE,
    STREAM_PRIORITY,
    YUV,
    RAW,
    BITRATE,
    CAMERA_MODE
}

sealed class CapabilityState {

    /**
     * 是否已确认支持。仅用于展示与断言，**不要**用它做操作门禁 —— 门禁用 [isUsable]。
     */
    val isSupported: Boolean
        get() = this is SUPPORTED

    /**
     * 是否允许尝试下发该能力。
     *
     * 口径是「仅 [UNSUPPORTED] 拦截」，而不是「必须 [SUPPORTED]」。原因：
     * YUV / RAW / BITRATE 这几项只能靠「操作成功后的回调」才会被翻成 [SUPPORTED]，
     * 若要求必须 [SUPPORTED] 才能下发，就会形成「要点了才支持，但不支持所以点不动」的自锁
     * （远程模式下这三项初始都是 [CHECKING]，本地模式全是 [SUPPORTED] 所以不复现）。
     *
     * [CHECKING] 放行不等于伪成功：底层失败仍由真实 error 回调呈现。
     * model 门禁、ViewModel 门禁、UI 按钮可用性必须统一走本属性。
     */
    val isUsable: Boolean
        get() = this !is UNSUPPORTED

    object CHECKING : CapabilityState()

    object SUPPORTED : CapabilityState()

    data class UNSUPPORTED(@StringRes val reasonResId: Int) : CapabilityState()
}
