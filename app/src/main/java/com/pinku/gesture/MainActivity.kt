package com.pinku.gesture

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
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
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 48, 48, 48)
        }
        val info = TextView(this).apply {
            textSize = 16f
            text = "👍 Like\n" +
                    "✊ Play / Pause\n" +
                    "☝️ Agla reel\n" +
                    "✌️ Pichla reel\n" +
                    "🖐️ Volume up (rok ke rakho)\n" +
                    "👎 Volume down (rok ke rakho)\n" +
                    "🤟 Back\n" +
                    "👌 Close (jaldi) / Power off (1.2 sec rok ke)\n" +
                    "🤏 Minimize / Open (jaldi) / Full screen (1.2 sec rok ke)\n\n" +
                    "Step 1: Accessibility ON karo\n" +
                    "Step 2: Camera permission do\n" +
                    "Step 3: Start dabao"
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

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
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
