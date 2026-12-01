package dji.v5.ux.flight.virtualstick.joystick

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import dji.v5.ux.R
import dji.v5.utils.common.LogUtils
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Surface based on-screen joystick that reports normalized knob positions
 * through [OnScreenJoystickListener].
 */
open class OnScreenJoystick(context: Context?, attrs: AttributeSet) : SurfaceView(context, attrs),
    SurfaceHolder.Callback, View.OnTouchListener {

    private val tag = LogUtils.getTag(this)
    private val drawLock = Object()

    private var isDrawRequested = false
    private var isThreadRunning = false

    private var mJoystick: Bitmap? = null
    private lateinit var mHolder: SurfaceHolder
    private var mKnobBounds: Rect? = null
    private var mThread: JoystickThread? = null
    private var mKnobX = 0
    private var mKnobY = 0
    private var mKnobSize = 0
    private var mBackgroundSize = 0
    private var mRadius = 0f
    private var mJoystickListener: OnScreenJoystickListener? = null
    private var isAutoCentering = true

    private fun initGraphics() {
        val res = context.resources
        mJoystick = BitmapFactory.decodeResource(res, R.mipmap.uxsdk_joystick)
    }

    private fun initBounds(canvas: Canvas) {
        mBackgroundSize = canvas.height
        mKnobSize = (mBackgroundSize * 0.4f).roundToInt()
        mKnobBounds = Rect()
        mRadius = mBackgroundSize * 0.5f
        centerKnob()
    }

    private fun init() {
        mHolder = holder
        mHolder.addCallback(this)
        setZOrderOnTop(true)
        mHolder.setFormat(PixelFormat.TRANSPARENT)
        setOnTouchListener(this)
        isEnabled = true
        isAutoCentering = true
    }

    fun setJoystickListener(pJoystickListener: OnScreenJoystickListener?) {
        mJoystickListener = pJoystickListener
    }

    override fun surfaceCreated(arg0: SurfaceHolder) {
        mThread?.setRunning(false)
        val thread = JoystickThread()
        mThread = thread
        thread.setRunning(true)
        thread.start()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        // No implementation required.
    }

    override fun surfaceDestroyed(arg0: SurfaceHolder) {
        val thread = mThread ?: return
        thread.setRunning(false)
        try {
            thread.join()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            LogUtils.e(tag, "Interrupted while stopping joystick thread", e)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mThread?.setRunning(false)
    }

    private fun drawFrame() {
        val canvas = try {
            mHolder.lockCanvas(null)
        } catch (e: Exception) {
            LogUtils.e(tag, "Failed to lock joystick canvas", e)
            return
        } ?: return
        try {
            synchronized(drawLock) {
                doDraw(canvas)
            }
        } finally {
            mHolder.unlockCanvasAndPost(canvas)
        }
    }

    private fun doDraw(canvas: Canvas) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        if (mKnobBounds == null) {
            initBounds(canvas)
        }
        val knobBounds = mKnobBounds ?: return
        knobBounds[mKnobX, mKnobY, mKnobX + mKnobSize] = mKnobY + mKnobSize
        mJoystick?.let { canvas.drawBitmap(it, null, knobBounds, null) }
    }

    override fun onTouch(view: View, pEvent: MotionEvent): Boolean {
        val x = pEvent.x
        val y = pEvent.y
        synchronized(drawLock) {
            when (pEvent.action) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isAutoCentering) {
                        centerKnob()
                    }
                }
                else -> {
                    if (checkBounds(x, y)) {
                        mKnobX = (x - mKnobSize * 0.5f).roundToInt()
                        mKnobY = (y - mKnobSize * 0.5f).roundToInt()
                    } else {
                        clampKnobToCircle(x, y)
                    }
                }
            }
            isDrawRequested = true
            drawLock.notifyAll()
        }
        pushTouchEvent()
        return true
    }

    private fun centerKnob() {
        mKnobX = ((mBackgroundSize - mKnobSize) * 0.5f).roundToInt()
        mKnobY = ((mBackgroundSize - mKnobSize) * 0.5f).roundToInt()
    }

    private fun clampKnobToCircle(pX: Float, pY: Float) {
        val angle = Math.atan2((pY - mRadius).toDouble(), (pX - mRadius).toDouble())
        mKnobX = ((mRadius + (mRadius - mKnobSize * 0.5f) * cos(angle)).roundToInt() - mKnobSize * 0.5f).toInt()
        mKnobY = ((mRadius + (mRadius - mKnobSize * 0.5f) * sin(angle)).roundToInt() - mKnobSize * 0.5f).toInt()
    }

    private fun checkBounds(pX: Float, pY: Float): Boolean {
        return (mRadius - pX).toDouble().pow(2.0) + (mRadius - pY).toDouble().pow(2.0) <=
                (mRadius - mKnobSize * 0.5f).toDouble().pow(2.0)
    }

    private fun pushTouchEvent() {
        val listener = mJoystickListener ?: return
        listener.onTouch(
            this,
            (0.5f - mKnobX.toFloat() / (mBackgroundSize - mKnobSize)) * -2,
            (0.5f - mKnobY.toFloat() / (mBackgroundSize - mKnobSize)) * 2
        )
    }

    private inner class JoystickThread : Thread() {

        fun setRunning(pRunning: Boolean) {
            synchronized(drawLock) {
                isThreadRunning = pRunning
                if (pRunning) {
                    isDrawRequested = true
                }
                drawLock.notifyAll()
            }
        }

        override fun run() {
            while (true) {
                synchronized(drawLock) {
                    while (isThreadRunning && !isDrawRequested) {
                        try {
                            drawLock.wait()
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                            isThreadRunning = false
                        }
                    }
                    if (!isThreadRunning) {
                        return
                    }
                    isDrawRequested = false
                }
                drawFrame()
            }
        }
    }

    init {
        initGraphics()
        init()
    }
}
