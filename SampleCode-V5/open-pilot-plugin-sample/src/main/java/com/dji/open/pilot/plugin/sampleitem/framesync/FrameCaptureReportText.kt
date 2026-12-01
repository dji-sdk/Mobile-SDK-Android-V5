package com.dji.open.pilot.plugin.sampleitem.framesync

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import com.dji.open.pilot.plugin.R
import dji.v5.manager.datacenter.camera.FrameAiInfo
import dji.v5.manager.datacenter.camera.FrameAiParseError
import dji.v5.manager.datacenter.camera.FrameAiParseResult
import java.util.Locale

/** 只展示原始帧回调提供的 AI 目标/计数/分割对象与必要状态。 */
internal object FrameCaptureReportText {
    private const val MAX_RECORDS = 4
    private const val MAX_TARGETS = 8

    fun format(context: Context, report: FrameCaptureReport): CharSequence {
        val writer = Writer(context)
        writer.title(R.string.frame_objects_ai)
        if (report.aiResults.isEmpty()) writer.note(R.string.frame_objects_no_ai)
        report.aiResults.take(MAX_RECORDS).forEach { appendAi(writer, it) }
        if (report.aiResults.size > MAX_RECORDS) writer.more()
        writer.note(R.string.frame_objects_note)
        return writer.text
    }

    private fun appendAi(writer: Writer, ai: FrameAiParseResult) {
        val body = ai.info
        if (body == null) {
            writer.line(R.string.frame_objects_status, writer.context.getString(errorResource(ai.error)))
            return
        }
        appendObjects(writer, body)
    }

    private fun appendObjects(writer: Writer, body: FrameAiInfo) {
        writer.line(R.string.frame_objects_target_count, body.targetGroups.sumOf { it.targets.size }.toString())
        if (body.targetGroups.all { it.targets.isEmpty() } && body.counterGroups.isEmpty() && body.masks.isEmpty()) {
            writer.note(R.string.frame_objects_empty)
        }
        body.targetGroups.take(MAX_RECORDS).forEach { group ->
            writer.model(group.modelIndex, group.rawFrameSource)
            group.targets.take(MAX_TARGETS).forEach { target ->
                writer.line(R.string.frame_objects_target, writer.context.getString(R.string.frame_objects_target_format,
                    target.targetId, target.rawType, target.state))
                writer.line(R.string.frame_objects_box, String.format(Locale.US,
                    "cx=%.4f, cy=%.4f, w=%.4f, h=%.4f", target.box.centerX, target.box.centerY,
                    target.box.width, target.box.height))
                writer.line(R.string.frame_objects_distance, target.distanceRaw.toString())
            }
            if (group.targets.size > MAX_TARGETS) writer.more()
        }
        body.counterGroups.take(MAX_RECORDS).forEach { group ->
            writer.model(group.modelIndex, group.rawFrameSource)
            writer.line(R.string.frame_objects_counts, group.counts.entries.take(MAX_TARGETS)
                .joinToString(", ") { "type=${it.key}: ${it.value}" })
            if (group.counts.size > MAX_TARGETS) writer.more()
        }
        body.masks.take(MAX_RECORDS).forEach { mask ->
            val geometry = mask.geometry
            writer.line(R.string.frame_objects_mask, "${geometry.width} × ${geometry.height}")
            writer.line(R.string.frame_objects_mask_scale, "${geometry.widthScale} × ${geometry.heightScale}")
            writer.line(R.string.frame_objects_mask_labels, mask.labelPixelCounts.entries.take(MAX_TARGETS)
                .joinToString(", ") { "label=${it.key}: ${it.value}" })
            if (mask.labelPixelCounts.size > MAX_TARGETS) writer.more()
        }
        if (body.targetGroups.size > MAX_RECORDS || body.counterGroups.size > MAX_RECORDS || body.masks.size > MAX_RECORDS) {
            writer.more()
        }
    }

    private fun errorResource(error: FrameAiParseError?): Int = when (error) {
        FrameAiParseError.UNSUPPORTED_VERSION -> R.string.frame_objects_unsupported_version
        FrameAiParseError.UNSUPPORTED_FRAME_TYPE -> R.string.frame_objects_unsupported_frame_type
        FrameAiParseError.UNSUPPORTED_GROUP, FrameAiParseError.UNSUPPORTED_MODEL_INFO -> R.string.frame_objects_unsupported
        FrameAiParseError.INVALID_MASK -> R.string.frame_objects_invalid_mask
        FrameAiParseError.TOO_LARGE -> R.string.frame_objects_limit
        else -> R.string.frame_objects_incomplete
    }

    private class Writer(val context: Context) {
        val text = SpannableStringBuilder()
        val missing: String get() = context.getString(R.string.frame_objects_missing)
        fun title(resource: Int) {
            if (text.isNotEmpty()) text.append('\n')
            val start = text.length
            text.append(context.getString(resource)).append('\n')
            text.setSpan(StyleSpan(Typeface.BOLD), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        fun line(resource: Int, value: String) {
            text.append(context.getString(resource))
                .append(context.getString(R.string.frame_objects_separator)).append(value).append('\n')
        }
        fun note(resource: Int) { text.append(context.getString(resource)).append('\n') }
        fun more() = note(R.string.frame_objects_more)
        fun model(index: Int?, source: Int?) {
            line(R.string.frame_objects_model, "${index ?: missing} · rawSource=${source ?: missing}")
        }
    }
}
