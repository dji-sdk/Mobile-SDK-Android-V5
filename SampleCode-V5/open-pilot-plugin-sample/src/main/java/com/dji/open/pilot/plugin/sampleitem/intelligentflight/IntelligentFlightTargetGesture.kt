package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.SurfaceView
import dji.sdk.keyvalue.value.common.DoubleRect
import dji.v5.ux.flight.intelligent.GestureCoordinates
import dji.v5.ux.flight.intelligent.GestureViewSize
import dji.v5.ux.flight.intelligent.IntelligentFlightInputMapper
import dji.v5.ux.flight.intelligent.TargetGesture

internal class IntelligentFlightTargetGesture(private val overlay: AutoSensingOverlayView) {
    private var startX = 0.0
    private var startY = 0.0

    @SuppressLint("ClickableViewAccessibility")
    fun bind(view: SurfaceView, onSelection: (DoubleRect) -> Unit) {
        view.setOnTouchListener { touchedView, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x.toDouble()
                    startY = event.y.toDouble()
                    overlay.updateSelection(null)
                }
                MotionEvent.ACTION_MOVE -> overlay.updateSelection(map(event, touchedView.width, touchedView.height))
                MotionEvent.ACTION_UP -> {
                    map(event, touchedView.width, touchedView.height)?.let(onSelection)
                    overlay.updateSelection(null)
                    touchedView.performClick()
                }
                MotionEvent.ACTION_CANCEL -> overlay.updateSelection(null)
            }
            true
        }
    }

    private fun map(event: MotionEvent, width: Int, height: Int): DoubleRect? {
        val coordinates = GestureCoordinates(startX, startY, event.x.toDouble(), event.y.toDouble())
        if (IntelligentFlightInputMapper.manhattanDistance(coordinates) < MIN_MANHATTAN_DISTANCE) return null
        return IntelligentFlightInputMapper.mapTargetGesture(TargetGesture(coordinates, GestureViewSize(width, height)))
    }

    companion object {
        private const val MIN_MANHATTAN_DISTANCE = 20
    }
}
