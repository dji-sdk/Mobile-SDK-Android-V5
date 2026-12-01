package dji.v5.ux.flight.intelligent

import dji.sdk.keyvalue.value.common.DoubleRect
import dji.sdk.keyvalue.value.common.LocationCoordinate3D
import dji.v5.manager.intelligent.flyto.FlyToTarget
import kotlin.math.abs

data class FlyToInput(val maxSpeed: Int = 14, val securityTakeoffHeight: Int = 20, val targetHeight: Int = 50)

data class GestureCoordinates(val startX: Double, val startY: Double, val endX: Double, val endY: Double)

data class GestureViewSize(val width: Int, val height: Int)

data class TargetGesture(val coordinates: GestureCoordinates, val viewSize: GestureViewSize)

/** Shared input conventions; invalid input is distinct from SDK capability/state. */
object IntelligentFlightInputMapper {
    const val DEFAULT_FLY_TO_INPUT = "14,20,50"
    val circleSpeeds: List<Double> = (-10..10).map { it / 10.0 }

    fun parseFlyToInput(text: String?): FlyToInput? {
        val fields = text?.split(",") ?: return null
        if (fields.size != 3) return null
        val maxSpeed = fields[0].trim().toIntOrNull() ?: return null
        val securityHeight = fields[1].trim().toIntOrNull() ?: return null
        val targetHeight = fields[2].trim().toIntOrNull() ?: return null
        return FlyToInput(maxSpeed, securityHeight, targetHeight)
    }

    fun createFlyToTarget(location: LocationCoordinate3D, input: FlyToInput): FlyToTarget = FlyToTarget().apply {
        targetLocation = LocationCoordinate3D(location.latitude, location.longitude, input.targetHeight.toDouble())
        maxSpeed = input.maxSpeed
        securityTakeoffHeight = input.securityTakeoffHeight
    }

    /** SDK rectangles use normalized center coordinates, rather than top-left coordinates. */
    fun mapTargetGesture(gesture: TargetGesture): DoubleRect? {
        val (coordinates, viewSize) = gesture
        if (viewSize.width <= 0 || viewSize.height <= 0) return null
        with(coordinates) {
            if (!listOf(startX, startY, endX, endY).all { it.isFinite() }) return null
            val left = minOf(startX, endX).coerceIn(0.0, viewSize.width.toDouble())
            val right = maxOf(startX, endX).coerceIn(0.0, viewSize.width.toDouble())
            val top = minOf(startY, endY).coerceIn(0.0, viewSize.height.toDouble())
            val bottom = maxOf(startY, endY).coerceIn(0.0, viewSize.height.toDouble())
            if (left == right || top == bottom) return null
            return DoubleRect(
                (left + right) / 2 / viewSize.width, (top + bottom) / 2 / viewSize.height,
                (right - left) / viewSize.width, (bottom - top) / viewSize.height
            )
        }
    }

    fun manhattanDistance(coordinates: GestureCoordinates): Double = with(coordinates) {
        abs(startX - endX) + abs(startY - endY)
    }
}
