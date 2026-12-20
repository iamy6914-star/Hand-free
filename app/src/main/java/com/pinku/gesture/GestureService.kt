package com.pinku.gesture

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// Settings page aur service dono yahi list use karte hain
object Actions {
    val IDS = arrayOf(
        "none", "like", "playpause", "next", "prev", "volup", "voldown", "back",
        "home", "minopen", "close", "screenoff", "fullscreen", "recents", "notif", "shot"
    )
    val LABELS = arrayOf(
        "Kuch nahi", "Like", "Play / Pause", "Agla reel", "Pichla reel", "Volume up", "Volume down", "Back",
        "Home (minimize)", "Minimize / Open", "Close app", "Screen off", "Full screen",
        "Recent apps", "Notification panel", "Screenshot"
    )

    val SLOT_KEYS = arrayOf(
        "thumbup", "fist", "point", "victory", "palm", "thumbdown", "ily",
        "ok_short", "ok_long", "pinch_short", "pinch_long"
    )
    val SLOT_LABELS = arrayOf(
        "👍 Thumbs up", "✊ Mutthi", "☝️ Ek ungli", "✌️ Victory", "🖐️ Khula haath", "👎 Thumbs down", "🤟 I love you",
        "👌 OK (jaldi)", "👌 OK (1.2 sec rok ke)", "🤏 Pinch (jaldi)", "🤏 Pinch (1.2 sec rok ke)"
    )
    val SLOT_DEFAULTS = arrayOf(
        "like", "playpause", "next", "prev", "volup", "voldown", "back",
        "close", "screenoff", "minopen", "fullscreen"
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("gesture_prefs", Context.MODE_PRIVATE)

    // Dropdown me jo kaam chuna hai (switch OFF ho tab bhi)
    fun raw(ctx: Context, key: String): String {
        val i = SLOT_KEYS.indexOf(key)
        val def = if (i >= 0) SLOT_DEFAULTS[i] else "none"
        return prefs(ctx).getString(key, def) ?: def
    }

    fun isEnabled(ctx: Context, key: String): Boolean {
        return prefs(ctx).getBoolean("en_" + key, true)
    }

    fun setEnabled(ctx: Context, key: String, value: Boolean) {
        prefs(ctx).edit().putBoolean("en_" + key, value).apply()
    }

    // Service yahi use karti hai: switch OFF ho to "none" milta hai
    fun get(ctx: Context, key: String): String {
        if (!isEnabled(ctx, key)) return "none"
        return raw(ctx, key)
    }

    fun set(ctx: Context, key: String, value: String) {
        prefs(ctx).edit().putString(key, value).apply()
    }

    fun resetAll(ctx: Context) {
        prefs(ctx).edit().clear().apply()
    }
}

class GestureService : LifecycleService() {

    private class Dual {
        var since = 0L
        var missing = 0
        var longDone = false
    }

    private var recognizer: GestureRecognizer? = null
    private lateinit var executor: ExecutorService

    private var lastGesture = ""
    private var stableCount = 0
    private var lastFire = 0L
    private var lastVolume = 0L

    private var firedOnce = ""
    private var releaseCount = 0

    private val okState = Dual()
    private val pinchState = Dual()

    private var frames = 0
    private var fpsNow = 0
    private var fpsStart = 0L

    private val STABLE_FRAMES = 2
    private val MID_FRAMES = 4
    private val PALM_FRAMES = 5
    private val COOLDOWN_MS = 600L
    private val VOLUME_REPEAT_MS = 400L
    private val LONG_HOLD_MS = 1200L
    private val SHORT_MIN_MS = 300L

    // Tracker me gesture ke saath jo r=0.xx dikhta hai wahi ye ratio hai
    private val OK_RATIO = 0.28f
    private val PINCH_RATIO = 0.20f

    override fun onCreate() {
        super.onCreate()
        executor = Executors.newSingleThreadExecutor()
        startForeground(1, buildNotification())
        fpsStart = SystemClock.elapsedRealtime()
        ControlAccessibilityService.instance?.showTracker()

        try {
            val options = GestureRecognizer.GestureRecognizerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("gesture_recognizer.task").build())
                .setRunningMode(RunningMode.IMAGE)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.3f)
                .setMinHandPresenceConfidence(0.3f)
                .build()
            recognizer = GestureRecognizer.createFromOptions(this, options)
        } catch (e: Exception) {
            stopSelf()
            return
        }
        startCamera()
    }

    private fun buildNotification(): Notification {
        val chId = "gesture"
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(chId, "Gesture Control", NotificationManager.IMPORTANCE_LOW))
        }
        return Notification.Builder(this, chId)
            .setContentTitle("Gesture Control chalu hai")
            .setContentText("Camera haath dekh raha hai")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageRotationEnabled(true)
                .setTargetResolution(Size(360, 480))
                .build()
            analysis.setAnalyzer(executor) { proxy -> analyze(proxy) }
            try {
                provider.unbindAll()
                val camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
                val ev = camera.cameraInfo.exposureState
                if (ev.isExposureCompensationSupported) {
                    val idx = (ev.exposureCompensationRange.upper * 2) / 3
                    camera.cameraControl.setExposureCompensationIndex(idx)
                }
            } catch (e: Exception) {
                stopSelf()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun brighten(src: Bitmap): Bitmap {
        val stepX = maxOf(1, src.width / 20)
        val stepY = maxOf(1, src.height / 20)
        var sum = 0L
        var n = 0
        for (y in 0 until src.height step stepY) {
            for (x in 0 until src.width step stepX) {
                val c = src.getPixel(x, y)
                sum += (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                n++
            }
        }
        if (n == 0) return src
        val avg = sum.toFloat() / n
        if (avg >= 90f || avg < 1f) return src

        val gain = minOf(3.5f, 110f / avg)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val cm = ColorMatrix(
            floatArrayOf(
                gain, 0f, 0f, 0f, 0f,
                0f, gain, 0f, 0f, 0f,
                0f, 0f, gain, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint()
        paint.colorFilter = ColorMatrixColorFilter(cm)
        Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun dist(xs: FloatArray, ys: FloatArray, a: Int, b: Int): Float {
        val dx = xs[a] - xs[b]
        val dy = ys[a] - ys[b]
        return Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
    }

    // 👌 aur 🤏 ke liye: angutha aur index ki tip kitni paas hain, aur baaki ungliyan khuli hain ya band
    private fun customLabel(xs: FloatArray, ys: FloatArray): Pair<String, Float> {
        val palm = dist(xs, ys, 0, 9)
        if (palm < 1f) return Pair("", 1f)
        val ratio = dist(xs, ys, 4, 8) / palm

        val tips = intArrayOf(12, 16, 20)
        val pips = intArrayOf(10, 14, 18)
        var ext = 0
        for (i in 0..2) {
            if (dist(xs, ys, 0, tips[i]) > dist(xs, ys, 0, pips[i]) * 1.1f) ext++
        }

        if (ratio < OK_RATIO && ext >= 2) return Pair("OK", ratio)
        if (ratio < PINCH_RATIO && ext <= 1) return Pair("Pinch", ratio)
        return Pair("", ratio)
    }

    private fun analyze(proxy: ImageProxy) {
        try {
            val bitmap = brighten(proxy.toBitmap())
            val mpImage = BitmapImageBuilder(bitmap).build()
            val result = recognizer?.recognize(mpImage)
            val name = result?.gestures()?.firstOrNull()?.firstOrNull()?.categoryName() ?: "None"
            val score = result?.gestures()?.firstOrNull()?.firstOrNull()?.score() ?: 0f
            var label = if (score > 0.45f) name else "None"
            var info = ""

            val lm = result?.landmarks()?.firstOrNull()
            if (lm != null && lm.size >= 21) {
                val bw = bitmap.width.toFloat()
                val bh = bitmap.height.toFloat()
                val xs = FloatArray(lm.size) { lm[it].x() * bw }
                val ys = FloatArray(lm.size) { lm[it].y() * bh }
                val c = customLabel(xs, ys)
                info = " r=" + String.format("%.2f", c.second)
                if (c.first.isNotEmpty()) label = c.first
            }

            frames++
            val t = SystemClock.elapsedRealtime()
            if (t - fpsStart >= 1000) {
                fpsNow = frames
                frames = 0
                fpsStart = t
            }
            val pts: List<Pair<Float, Float>>? = lm?.map { Pair(1f - it.x(), it.y()) }
            ControlAccessibilityService.instance?.updateTracker(pts, fpsNow, label + info)

            handle(label)
        } catch (_: Exception) {
        } finally {
            proxy.close()
        }
    }

    // Jaldi chhodo = onShort, 1.2 second rok ke rakho = onLong
    private fun processDual(s: Dual, active: Boolean, now: Long, onShort: () -> Unit, onLong: () -> Unit) {
        if (active) {
            s.missing = 0
            if (s.since == 0L) {
                s.since = now
                s.longDone = false
            }
            if (!s.longDone && now - s.since >= LONG_HOLD_MS) {
                s.longDone = true
                if (now - lastFire >= COOLDOWN_MS) {
                    onLong()
                    lastFire = now
                }
            }
            return
        }
        if (s.since == 0L) return
        s.missing++
        if (s.missing >= 4) {
            val held = now - s.since
            val wasLong = s.longDone
            s.since = 0L
            s.missing = 0
            s.longDone = false
            if (!wasLong && held >= SHORT_MIN_MS && now - lastFire >= COOLDOWN_MS) {
                onShort()
                lastFire = now
            }
        }
    }

    private fun volume(up: Boolean) {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
            ControlAccessibilityService.instance?.setAction(if (up) "Volume +" else "Volume -")
        } catch (_: Exception) {
            ControlAccessibilityService.instance?.setAction("Volume FAIL")
        }
    }

    private fun glob(acc: ControlAccessibilityService, action: Int, name: String) {
        val ok = acc.performGlobalAction(action)
        acc.setAction(if (ok) "$name OK" else "$name FAIL")
    }

    // Settings me jo kaam chuna hai wo yahan chalta hai
    private fun runAction(a: String) {
        val acc = ControlAccessibilityService.instance ?: return
        when (a) {
            "like" -> acc.like()
            "playpause" -> acc.playPause()
            "next" -> acc.scrollNext()
            "prev" -> acc.scrollPrevious()
            "volup" -> volume(true)
            "voldown" -> volume(false)
            "back" -> glob(acc, AccessibilityService.GLOBAL_ACTION_BACK, "Back")
            "home" -> glob(acc, AccessibilityService.GLOBAL_ACTION_HOME, "Home")
            "minopen" -> acc.minimizeOrOpen()
            "close" -> acc.closeApp()
            "screenoff" -> acc.screenOff()
            "fullscreen" -> acc.fullscreen()
            "recents" -> glob(acc, AccessibilityService.GLOBAL_ACTION_RECENTS, "Recents")
            "notif" -> glob(acc, AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Notifications")
            "shot" -> {
                if (Build.VERSION.SDK_INT >= 28) {
                    glob(acc, AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "Screenshot")
                } else {
                    acc.setAction("Screenshot: Android 9+ chahiye")
                }
            }
            else -> {}
        }
    }

    private fun slotFor(g: String): String? {
        return when (g) {
            "Thumb_Up" -> "thumbup"
            "Closed_Fist" -> "fist"
            "Pointing_Up" -> "point"
            "Victory" -> "victory"
            "Open_Palm" -> "palm"
            "Thumb_Down" -> "thumbdown"
            "ILoveYou" -> "ily"
            else -> null
        }
    }

    private fun handle(g: String) {
        val now = SystemClock.elapsedRealtime()

        if (g == lastGesture) stableCount++ else { lastGesture = g; stableCount = 1 }

        // Ek baar chalne wale kaam dobara tabhi chalenge jab haath hatake wapas karo
        if (firedOnce.isNotEmpty()) {
            if (g == firedOnce) {
                releaseCount = 0
            } else {
                releaseCount++
                if (releaseCount >= 4) { firedOnce = ""; releaseCount = 0 }
            }
        }

        processDual(okState, g == "OK", now,
            { runAction(Actions.get(this, "ok_short")) },
            { runAction(Actions.get(this, "ok_long")) })
        processDual(pinchState, g == "Pinch", now,
            { runAction(Actions.get(this, "pinch_short")) },
            { runAction(Actions.get(this, "pinch_long")) })
        if (g == "OK" || g == "Pinch") return

        val slot = slotFor(g) ?: return
        val action = Actions.get(this, slot)
        if (action == "none") return

        val need = when (g) {
            "Open_Palm" -> PALM_FRAMES
            "Thumb_Up", "Thumb_Down", "ILoveYou" -> MID_FRAMES
            else -> STABLE_FRAMES
        }
        if (stableCount < need) return

        // Volume: haath rokoge to baar baar badhega / ghatega
        if (action == "volup" || action == "voldown") {
            if (now - lastVolume >= VOLUME_REPEAT_MS) {
                runAction(action)
                lastVolume = now
            }
            return
        }

        val repeatable = action == "next" || action == "prev"
        if (!repeatable && g == firedOnce) return
        if (now - lastFire < COOLDOWN_MS) return

        runAction(action)
        lastFire = now
        stableCount = 0
        if (!repeatable) { firedOnce = g; releaseCount = 0 }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onDestroy() {
        ControlAccessibilityService.instance?.hideTracker()
        recognizer?.close()
        executor.shutdown()
        super.onDestroy()
    }
}
