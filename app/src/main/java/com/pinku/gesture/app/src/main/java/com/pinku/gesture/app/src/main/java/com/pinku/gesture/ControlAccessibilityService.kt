package com.pinku.gesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

class ControlAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: ControlAccessibilityService? = null

        private val CONNECTIONS = arrayOf(
            intArrayOf(0, 1), intArrayOf(1, 2), intArrayOf(2, 3), intArrayOf(3, 4),
            intArrayOf(0, 5), intArrayOf(5, 6), intArrayOf(6, 7), intArrayOf(7, 8),
            intArrayOf(5, 9), intArrayOf(9, 10), intArrayOf(10, 11), intArrayOf(11, 12),
            intArrayOf(9, 13), intArrayOf(13, 14), intArrayOf(14, 15), intArrayOf(15, 16),
            intArrayOf(13, 17), intArrayOf(17, 18), intArrayOf(18, 19), intArrayOf(19, 20),
            intArrayOf(0, 17)
        )
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tracker: TrackerView? = null

    class TrackerView(context: Context) : View(context) {
        private var points: List<Pair<Float, Float>>? = null
        private var fps = 0
        private var gesture = "None"
        private val d = context.resources.displayMetrics.density

        private val bg = Paint().apply { color = Color.argb(160, 0, 0, 0) }
        private val dot = Paint().apply { color = Color.GREEN; isAntiAlias = true }
        private val line = Paint().apply { color = Color.CYAN; strokeWidth = 2f * d; isAntiAlias = true }
        private val text = Paint().apply { color = Color.WHITE; textSize = 12f * d; isAntiAlias = true }
        private val ind = Paint().apply { isAntiAlias = true }

        fun update(p: List<Pair<Float, Float>>?, f: Int, g: String) {
            points = p
            fps = f
            gesture = g
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            c.drawRect(0f, 0f, w, h, bg)

            val pts = points
            ind.color = if (pts != null) Color.GREEN else Color.RED
            c.drawCircle(10f * d, 12f * d, 5f * d, ind)
            c.drawText("FPS: $fps", 22f * d, 17f * d, text)

            val top = 26f * d
            val areaH = h - top - 20f * d

            if (pts != null && pts.size >= 21) {
                for (e in CONNECTIONS) {
                    val a = pts[e[0]]
                    val b = pts[e[1]]
                    c.drawLine(a.first * w, top + a.second * areaH, b.first * w, top + b.second * areaH, line)
                }
                for (p in pts) {
                    c.drawCircle(p.first * w, top + p.second * areaH, 3f * d, dot)
                }
            } else {
                c.drawText("Haath nahi mila", 8f * d, top + areaH / 2f, text)
            }

            c.drawText(gesture, 8f * d, h - 6f * d, text)
        }
    }

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        hideTracker()
        instance = null
        return super.onUnbind(intent)
    }

    fun showTracker() {
        mainHandler.post {
            if (tracker != null) return@post
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val d = resources.displayMetrics.density
                val v = TrackerView(this)
                val lp = WindowManager.LayoutParams(
                    (120 * d).toInt(),
                    (170 * d).toInt(),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT
                )
                lp.gravity = Gravity.TOP or Gravity.END
                lp.x = (8 * d).toInt()
                lp.y = (40 * d).toInt()
                wm.addView(v, lp)
                tracker = v
            } catch (_: Exception) {
            }
        }
    }

    fun hideTracker() {
        mainHandler.post {
            try {
                val v = tracker
                if (v != null) {
                    (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v)
                }
            } catch (_: Exception) {
            }
            tracker = null
        }
    }

    fun updateTracker(points: List<Pair<Float, Float>>?, fps: Int, gesture: String) {
        mainHandler.post { tracker?.update(points, fps, gesture) }
    }

    private fun size(): Pair<Int, Int> {
        val dm = DisplayMetrics()
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun run(path: Path, durationMs: Long) {
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        dispatchGesture(g, null, null)
    }

    fun playPause() {
        val (w, h) = size()
        val p = Path().apply { moveTo(w / 2f, h / 2f) }
        run(p, 50)
    }

    fun like() {
        val (w, h) = size()
        val p = Path().apply { moveTo(w / 2f, h / 2f) }
        val s1 = GestureDescription.StrokeDescription(p, 0, 40)
        val s2 = GestureDescription.StrokeDescription(p, 120, 40)
        dispatchGesture(GestureDescription.Builder().addStroke(s1).addStroke(s2).build(), null, null)
    }

    fun scrollNext() {
        val (w, h) = size()
        val p = Path().apply {
            moveTo(w / 2f, h * 0.75f)
            lineTo(w / 2f, h * 0.25f)
        }
        run(p, 120)
    }

    fun scrollPrevious() {
        val (w, h) = size()
        val p = Path().apply {
            moveTo(w / 2f, h * 0.25f)
            lineTo(w / 2f, h * 0.75f)
        }
        run(p, 120)
    }
}
