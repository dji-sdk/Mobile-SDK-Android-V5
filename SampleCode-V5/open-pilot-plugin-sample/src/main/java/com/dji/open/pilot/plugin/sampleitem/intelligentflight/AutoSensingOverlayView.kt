package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.SparseArray
import android.view.View
import dji.sdk.keyvalue.value.common.DoubleRect
import dji.v5.manager.intelligent.AutoParsingMask
import dji.v5.manager.intelligent.AutoSensingTarget

/** Normalized center rectangles share the preview's FIX_XY coordinate space. */
class AutoSensingOverlayView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        textSize = 25f
        textAlign = Paint.Align.CENTER
    }
    private val paintCache = SparseArray<Paint>()
    private val targetRect = RectF()
    private var targets: List<AutoSensingTarget> = emptyList()
    private var parsingMask: AutoParsingMask? = null
    private var selection: DoubleRect? = null

    fun updateTargets(targets: List<AutoSensingTarget>, mask: AutoParsingMask?) {
        this.targets = targets
        parsingMask = mask
        invalidate()
    }

    fun updateSelection(bound: DoubleRect?) {
        selection = bound
        invalidate()
    }

    fun clear() {
        targets = emptyList()
        parsingMask = null
        selection = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        parsingMask?.maskID?.let { drawMask(canvas, it) }
        selection?.let { drawBound(canvas, it) }
        targets.forEach { target ->
            target.rect?.let { bound ->
                drawBound(canvas, bound)
                canvas.drawText("Id:${target.targetIndex}", targetRect.centerX(), targetRect.centerY(), labelPaint)
                canvas.drawText(target.label.orEmpty(), targetRect.centerX(), targetRect.centerY() + 28f, labelPaint)
            }
        }
    }

    private fun drawBound(canvas: Canvas, bound: DoubleRect) {
        targetRect.set(((bound.x - bound.width / 2) * width).toFloat(), ((bound.y - bound.height / 2) * height).toFloat(),
            ((bound.x + bound.width / 2) * width).toFloat(), ((bound.y + bound.height / 2) * height).toFloat())
        canvas.drawRect(targetRect, borderPaint)
    }

    /** Draw same-ID horizontal runs, avoiding per-pixel allocations even for large segmentation masks. */
    private fun drawMask(canvas: Canvas, mask: Array<IntArray>) {
        val columns = mask.firstOrNull()?.size ?: return
        if (columns == 0) return
        val blockWidth = width.toFloat() / columns
        val blockHeight = height.toFloat() / mask.size
        mask.forEachIndexed { rowIndex, row ->
            var start = 0
            while (start < row.size) {
                val maskId = row[start]
                var end = start + 1
                while (end < row.size && row[end] == maskId) end++
                val paint = paintCache[maskId] ?: Paint().apply {
                    color = MASK_COLORS[maskId] ?: Color.BLACK
                    style = Paint.Style.FILL
                    paintCache.put(maskId, this)
                }
                canvas.drawRect(start * blockWidth, rowIndex * blockHeight,
                    end * blockWidth, (rowIndex + 1) * blockHeight, paint)
                start = end
            }
        }
    }

    companion object {
        // CR810 obstacle palette, identical to the Sample QuickTestConfig (including alpha and ignore ID).
        private val MASK_COLORS = mapOf(
            0 to Color.argb(128, 128, 0, 0), 1 to Color.argb(128, 220, 220, 0),
            2 to Color.argb(128, 128, 128, 128), 3 to Color.argb(128, 0, 0, 128),
            4 to Color.argb(128, 0, 64, 128), 5 to Color.argb(128, 192, 0, 0),
            6 to Color.argb(128, 192, 128, 0), 7 to Color.argb(128, 64, 0, 128),
            8 to Color.argb(128, 128, 64, 0), 9 to Color.argb(128, 64, 0, 0),
            10 to Color.argb(128, 64, 128, 128), 11 to Color.argb(128, 192, 0, 128),
            12 to Color.argb(128, 192, 128, 128), 13 to Color.argb(128, 128, 0, 128),
            14 to Color.argb(128, 128, 128, 0), 15 to Color.argb(128, 0, 192, 0),
            16 to Color.argb(128, 224, 224, 192), 17 to Color.argb(128, 0, 128, 0),
            18 to Color.argb(128, 0, 0, 192), -1 to Color.argb(128, 255, 255, 255)
        )
    }
}
