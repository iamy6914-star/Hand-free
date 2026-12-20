package com.pinku.gesture

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        val info = TextView(this).apply {
            textSize = 16f
            text = "👍 Like (double tap)\n✊ Play / Pause\n🤟 Up (pichla reel)\n☝️ Scroll (agla reel)\n\n" +
                    "Step 1: Accessibility ON karo\nStep 2: Camera permission do\nStep 3: Start dabao"
        }
        status = TextView(this).apply { textSize = 14f; setPadding(0, 32, 0, 32) }

        val btnAcc = Button(this).apply {
            text = "1) Accessibility ON karo"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val btnStart = Button(this).apply {
            text = "2) Start"
            setOnClickListener { start() }
        }
        val btnStop = Button(this).apply {
            text = "Stop"
            setOnClickListener { stopService(Intent(this@MainActivity, GestureService::class.java)); refresh() }
        }
        listOf(info, status, btnAcc, btnStart, btnStop).forEach { root.addView(it) }
        setContentView(root)
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val acc = ControlAccessibilityService.instance != null
        status.text = "Accessibility: " + (if (acc) "ON ✅" else "OFF ❌")
    }

    private fun start() {
        if (ControlAccessibilityService.instance == null) {
            status.text = "Pehle Accessibility ON karo ❌"; return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 10)
            return
        }
        ContextCompat.startForegroundService(this, Intent(this, GestureService::class.java))
        status.text = "Chalu ho gaya ✅ ab Instagram/YouTube kholo (app band mat karo, home dabao)"
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (rc == 10 && r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) start()
    }
}
