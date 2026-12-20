package com.pinku.gesture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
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

class GestureService : LifecycleService() {

    private var recognizer: GestureRecognizer? = null
    private lateinit var executor: ExecutorService

    private var lastGesture = ""
    private var stableCount = 0
    private var lastFire = 0L

    private var firedOnce = ""
    private var releaseCount = 0

    private var frames = 0
    private var fpsNow = 0
    private var fpsStart = 0L

    private val STABLE_FRAMES = 2
    private val COOLDOWN_MS = 600L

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

    private fun analyze(proxy: ImageProxy) {
        try {
            val bitmap = brighten(proxy.toBitmap())
            val mpImage = BitmapImageBuilder(bitmap).build()
            val result = recognizer?.recognize(mpImage)
            val name = result?.gestures()?.firstOrNull()?.firstOrNull()?.categoryName() ?: "None"
            val score = result?.gestures()?.firstOrNull()?.firstOrNull()?.score() ?: 0f
            val shown = if (score > 0.45f) name else "None"

            frames++
            val t = SystemClock.elapsedRealtime()
            if (t - fpsStart >= 1000) {
                fpsNow = frames
                frames = 0
                fpsStart = t
            }
            val lm = result?.landmarks()?.firstOrNull()
            val pts: List<Pair<Float, Float>>? = lm?.map { Pair(1f - it.x(), it.y()) }
            ControlAccessibilityService.instance?.updateTracker(pts, fpsNow, shown)

            handle(shown)
        } catch (_: Exception) {
        } finally {
            proxy.close()
        }
    }

    private fun handle(g: String) {
        if (g == lastGesture) stableCount++ else { lastGesture = g; stableCount = 1 }

        // Like / Play-Pause ek baar chalenge, dobara tabhi jab haath hatake wapas karo
        if (firedOnce.isNotEmpty()) {
            if (g == firedOnce) {
                releaseCount = 0
            } else {
                releaseCount++
                if (releaseCount >= 4) { firedOnce = ""; releaseCount = 0 }
            }
        }

        if (g == "None" || stableCount < STABLE_FRAMES) return
        val oneShot = g == "Thumb_Up" || g == "Closed_Fist"
        if (oneShot && g == firedOnce) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastFire < COOLDOWN_MS) return

        val acc = ControlAccessibilityService.instance ?: return
        when (g) {
            "Thumb_Up"    -> acc.like()
            "Closed_Fist" -> acc.playPause()
            "Victory"     -> acc.scrollPrevious()
            "Pointing_Up" -> acc.scrollNext()
            else -> return
        }
        lastFire = now
        stableCount = 0
        if (oneShot) { firedOnce = g; releaseCount = 0 }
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
