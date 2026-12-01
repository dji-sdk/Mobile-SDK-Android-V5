package dji.v5.ux.media.livestream.model

import dji.v5.common.error.IDJIError

/**
 * 直播错误包装。SDK 错误保留原始 [IDJIError]；本地校验错误使用 [detail] 描述。
 * 禁止把密码或 token 写入 [detail]。
 */
data class LiveStreamError(
    val sdkError: IDJIError? = null,
    val detail: String = ""
) {
    val description: String
        get() = sdkError?.description() ?: detail
}
