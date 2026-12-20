package com.pinku.gesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

class ControlAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: ControlAccessibilityService? = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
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
        run(p, 250)
    }

    fun scrollPrevious() {
        val (w, h) = size()
        val p = Path().apply {
            moveTo(w / 2f, h * 0.25f)
            lineTo(w / 2f, h * 0.75f)
        }
        run(p, 250)
    }
}
