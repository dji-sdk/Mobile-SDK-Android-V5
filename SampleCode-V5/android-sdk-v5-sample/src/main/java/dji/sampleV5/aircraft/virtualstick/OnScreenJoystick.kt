package dji.sampleV5.aircraft.virtualstick

import android.content.Context
import android.util.AttributeSet
import dji.v5.ux.flight.virtualstick.joystick.OnScreenJoystick as UxsdkOnScreenJoystick
import dji.v5.ux.flight.virtualstick.joystick.OnScreenJoystickListener as UxsdkOnScreenJoystickListener

/**
 * Sample compatibility wrapper that keeps the original class name and
 * [setJoystickListener] signature while delegating drawing and touch handling
 * to the UXSDK [UxsdkOnScreenJoystick].
 */
class OnScreenJoystick : UxsdkOnScreenJoystick {

    constructor(context: Context?, attrs: AttributeSet) : super(context, attrs)

    fun setJoystickListener(pJoystickListener: OnScreenJoystickListener?) {
        super.setJoystickListener(
            pJoystickListener?.let { SampleJoystickListenerAdapter(this, it) }
        )
    }

    private class SampleJoystickListenerAdapter(
        private val joystick: OnScreenJoystick,
        private val listener: OnScreenJoystickListener
    ) : UxsdkOnScreenJoystickListener {
        override fun onTouch(joystick: UxsdkOnScreenJoystick?, pX: Float, pY: Float) {
            listener.onTouch(this.joystick, pX, pY)
        }
    }
}
