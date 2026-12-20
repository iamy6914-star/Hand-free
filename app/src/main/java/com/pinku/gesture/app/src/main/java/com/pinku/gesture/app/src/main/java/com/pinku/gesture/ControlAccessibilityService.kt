package com.pinku.gesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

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

    private var minimizedPkg: String? = null
    private var minimizedAt = 0L

    class TrackerView(context: Context) : View(context) {
        private var points: List<Pair<Float, Float>>? = null
        private var fps = 0
        private var gesture = "None"
        private var action = ""
        private val d = context.resources.displayMetrics.density

        private val bg = Paint().apply { color = Color.argb(160, 0, 0, 0) }
        private val dot = Paint().apply { color = Color.GREEN; isAntiAlias = true }
        private val line = Paint().apply { color = Color.CYAN; strokeWidth = 2f * d; isAntiAlias = true }
        private val text = Paint().apply { color = Color.WHITE; textSize = 12f * d; isAntiAlias = true }
        private val actText = Paint().apply { color = Color.YELLOW; textSize = 11f * d; isAntiAlias = true }
        private val ind = Paint().apply { isAntiAlias = true }

        fun update(p: List<Pair<Float, Float>>?, f: Int, g: String) {
            points = p
            fps = f
            gesture = g
            invalidate()
        }

        fun setAction(a: String) {
            action = a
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
            val areaH = h - top - 36f * d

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

            c.drawText(gesture, 8f * d, h - 22f * d, text)
            c.drawText(action, 8f * d, h - 6f * d, actText)
        }
    }

    override fun onServiceConnected() { instance = this }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (minimizedPkg == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui" || pkg == packageName) return
        if (SystemClock.elapsedRealtime() - minimizedAt > 1500) {
            minimizedPkg = null
        }
    }

    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean {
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
                    (130 * d).toInt(),
                    (190 * d).toInt(),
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

    fun setAction(text: String) {
        mainHandler.post { tracker?.setAction(text) }
    }

    private fun size(): Pair<Int, Int> {
        val dm = DisplayMetrics()
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun dispatch(g: GestureDescription, name: String) {
        val ok = dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                setAction("$name OK")
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                setAction("$name CANCEL")
            }
        }, null)
        if (!ok) setAction("$name FAIL")
    }

    private fun tap(x: Float, y: Float, at: Long, dur: Long): GestureDescription.StrokeDescription {
        val p = Path().apply { moveTo(x, y) }
        return GestureDescription.StrokeDescription(p, at, dur)
    }

    private fun findLike(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        val d = node.contentDescription?.toString()?.trim()?.lowercase()
        if (d != null && d.startsWith("like") && !d.startsWith("liked") && node.isVisibleToUser) {
            return node
        }
        for (i in 0 until node.childCount) {
            val r = findLike(node.getChild(i))
            if (r != null) return r
        }
        return null
    }

    private fun findFullscreen(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        val d = node.contentDescription?.toString()?.lowercase()
        if (d != null && (d.contains("full screen") || d.contains("fullscreen") || d.contains("full-screen"))) {
            return node
        }
        for (i in 0 until node.childCount) {
            val r = findFullscreen(node.getChild(i))
            if (r != null) return r
        }
        return null
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        return n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun findScrollable(
        node: AccessibilityNodeInfo?,
        best: Array<AccessibilityNodeInfo?>,
        bestArea: IntArray
    ) {
        if (node == null) return
        if (node.isScrollable && node.isVisibleToUser) {
            val r = Rect()
            node.getBoundsInScreen(r)
            val area = r.width() * r.height()
            if (area > bestArea[0]) {
                bestArea[0] = area
                best[0] = node
            }
        }
        for (i in 0 until node.childCount) {
            findScrollable(node.getChild(i), best, bestArea)
        }
    }

    fun playPause() {
        val (w, h) = size()
        val g = GestureDescription.Builder().addStroke(tap(w / 2f, h / 2f, 0, 60)).build()
        dispatch(g, "Play/Pause")
    }

    // Ek gesture: app khula ho to minimize, minimize ke baad dobara karo to wahi app open
    fun minimizeOrOpen() {
        val saved = minimizedPkg
        if (saved != null) {
            minimizedPkg = null
            try {
                val i = Intent(Intent.ACTION_MAIN)
                i.addCategory(Intent.CATEGORY_LAUNCHER)
                i.setPackage(saved)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                startActivity(i)
                setAction("Open sent")
                return
            } catch (_: Exception) {
            }
            val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
            setAction(if (ok) "Open (recents)" else "Open FAIL")
            return
        }

        val pkg = try {
            rootInActiveWindow?.packageName?.toString()
        } catch (_: Exception) {
            null
        }
        if (pkg != null && pkg != packageName && pkg != "com.android.systemui") {
            minimizedPkg = pkg
            minimizedAt = SystemClock.elapsedRealtime()
        }
        val ok = performGlobalAction(GLOBAL_ACTION_HOME)
        setAction(if (ok) "Minimize OK" else "Minimize FAIL")
    }

    // Recents kholo, current app ka card upar swipe karke band karo, phir Home
    fun closeApp() {
        minimizedPkg = null
        val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
        if (!ok) {
            setAction("Close FAIL")
            return
        }
        setAction("Close: recents")
        mainHandler.postDelayed({
            val (w, h) = size()
            val x = w / 2f
            val p = Path().apply {
                moveTo(x, h * 0.62f)
                lineTo(x, h * 0.12f)
            }
            val g = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(p, 0, 160))
                .build()
            dispatch(g, "Close")
            mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 700)
        }, 900)
    }

    fun screenOff() {
        if (Build.VERSION.SDK_INT >= 28) {
            val ok = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            setAction(if (ok) "Screen off OK" else "Screen off FAIL")
        } else {
            setAction("Screen off: Android 9+ chahiye")
        }
    }

    fun fullscreen() {
        try {
            val node = findFullscreen(rootInActiveWindow)
            if (node != null && clickNode(node)) {
                setAction("Fullscreen OK")
                return
            }
        } catch (_: Exception) {
        }
        val (w, h) = size()
        val g = GestureDescription.Builder().addStroke(tap(w / 2f, h / 2f, 0, 50)).build()
        dispatch(g, "Controls")
        mainHandler.postDelayed({
            try {
                val node = findFullscreen(rootInActiveWindow)
                if (node != null && clickNode(node)) {
                    setAction("Fullscreen OK")
                } else {
                    setAction("Fullscreen button nahi mila")
                }
            } catch (_: Exception) {
                setAction("Fullscreen FAIL")
            }
        }, 450)
    }

    fun like() {
        try {
            val node = findLike(rootInActiveWindow)
            if (node != null) {
                var n: AccessibilityNodeInfo? = node
                while (n != null && !n.isClickable) n = n.parent
                if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    setAction("Like (button) OK")
                    return
                }
            }
        } catch (_: Exception) {
        }
        val (w, h) = size()
        val g = GestureDescription.Builder()
            .addStroke(tap(w / 2f, h / 2f, 0, 50))
            .addStroke(tap(w / 2f, h / 2f, 110, 50))
            .build()
        dispatch(g, "Like (double tap)")
    }

    private fun swipe(fromY: Float, toY: Float, dur: Long, name: String) {
        val (w, h) = size()
        val x = w / 2f
        val p = Path().apply {
            moveTo(x, h * fromY)
            quadTo(x + w * 0.03f, h * (fromY + toY) / 2f, x, h * toY)
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, dur))
            .build()
        dispatch(g, name)
    }

    fun scrollNext() {
        swipe(0.72f, 0.28f, 220, "Next")
    }

    fun scrollPrevious() {
        try {
            val best = arrayOfNulls<AccessibilityNodeInfo>(1)
            val area = intArrayOf(0)
            findScrollable(rootInActiveWindow, best, area)
            val n = best[0]
            if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
                setAction("Prev (scroll) OK")
                return
            }
        } catch (_: Exception) {
        }
        swipe(0.30f, 0.80f, 160, "Prev")
    }
}
