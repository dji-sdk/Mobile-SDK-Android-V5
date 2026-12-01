package dji.v5.ux.flight.virtualstick.model

import dji.v5.manager.aircraft.virtualstick.Stick
import kotlin.math.abs

/**
 * Converts normalized joystick touches ([pX], [pY] in `[-1, 1]`) into the integer
 * stick coordinates used by [dji.v5.manager.aircraft.virtualstick.VirtualStickManager].
 */
object JoystickInputMapper {

    const val DEFAULT_DEAD_ZONE = 0.02

    /**
     * Applies the dead zone per axis and scales to [Stick.MAX_STICK_POSITION_ABS].
     */
    fun map(pX: Float, pY: Float, deadZone: Double = DEFAULT_DEAD_ZONE): StickPosition {
        return StickPosition(
            horizontal = toStickValue(pX, deadZone),
            vertical = toStickValue(pY, deadZone)
        )
    }

    private fun toStickValue(value: Float, deadZone: Double): Int {
        val filtered = if (abs(value) >= deadZone) value else 0f
        return (filtered * Stick.MAX_STICK_POSITION_ABS).toInt()
    }
}

data class StickPosition(
    val horizontal: Int,
    val vertical: Int
)
