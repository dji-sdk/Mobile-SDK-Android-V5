package com.dji.open.pilot.plugin.sampleitem.framesync

import dji.v5.manager.datacenter.camera.FrameAiParseResult

data class FrameCaptureMetadata(val captureId: Long, val streamSessionId: Long,
                                val cameraName: String, val callbackSequence: Long)

/** bytes 独立拷贝；AI 对象来自同一次原始帧回调，不重新解析码流或读取另一回调的最新结果。 */
internal data class FrameCaptureSnapshot(val metadata: FrameCaptureMetadata, val bytes: ByteArray,
                                        val aiResults: List<FrameAiParseResult>)

/** 页面和 JSON 共用业务模型，不包含 SEI、时间戳和帧关联核对信息。 */
data class FrameCaptureReport(val metadata: FrameCaptureMetadata, val aiResults: List<FrameAiParseResult>,
                             val schemaVersion: Int = 4)
