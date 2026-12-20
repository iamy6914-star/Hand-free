package com.pinku.gesture

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private var onSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }

    private fun page(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 48, 48, 48)
        }
    }

    private fun actionLabel(id: String): String {
        val i = Actions.IDS.indexOf(id)
        return if (i >= 0) Actions.LABELS[i] else id
    }

    private fun setAllEnabled(value: Boolean) {
        for (k in Actions.SLOT_KEYS) {
            Actions.setEnabled(this, k, value)
        }
        showSettings()
    }

    // Page 1: status aur buttons
    private fun showHome() {
        onSettings = false
        val root = page()

        val sb = StringBuilder()
        for (i in Actions.SLOT_KEYS.indices) {
            val key = Actions.SLOT_KEYS[i]
            if (Actions.isEnabled(this, key)) {
                sb.append("✅ ").append(Actions.SLOT_LABELS[i]).append(" = ")
                    .append(actionLabel(Actions.raw(this, key))).append("\n")
            } else {
                sb.append("❌ ").append(Actions.SLOT_LABELS[i]).append(" (band)\n")
            }
        }
        sb.append("\nStep 1: Accessibility ON karo\nStep 2: Camera permission do\nStep 3: Start dabao")

        val info = TextView(this).apply {
            textSize = 15f
            text = sb.toString()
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
        val btnSettings = Button(this).apply {
            text = "⚙️ Settings (gesture ON/OFF aur kaam chuno)"
            setOnClickListener { showSettings() }
        }

        listOf(info, status, btnAcc, btnStart, btnStop, btnSettings).forEach { root.addView(it) }

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
        refresh()
    }

    // Page 2: har gesture ka ON/OFF switch aur kaam chunne ka dropdown
    private fun showSettings() {
        onSettings = true
        val root = page()

        val title = TextView(this).apply {
            textSize = 16f
            text = "⚙️ Settings\n\n" +
                    "Sirf jo ON hain wahi kaam karenge.\n" +
                    "Pehle \"Sab OFF\" dabao, phir jo chahiye sirf wahi ON karo.\n" +
                    "Neeche dropdown se chuno ki wo kya kare.\n\n" +
                    "Turant save ho jata hai."
            setPadding(0, 0, 0, 24)
        }
        root.addView(title)

        val btnAllOn = Button(this).apply {
            text = "✅ Sab ON"
            setOnClickListener { setAllEnabled(true) }
        }
        val btnAllOff = Button(this).apply {
            text = "❌ Sab OFF"
            setOnClickListener { setAllEnabled(false) }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(btnAllOn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(btnAllOff, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row)

        for (i in Actions.SLOT_KEYS.indices) {
            val key = Actions.SLOT_KEYS[i]
            val enabled = Actions.isEnabled(this, key)

            val sp = Spinner(this)
            sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Actions.LABELS)
            val cur = Actions.IDS.indexOf(Actions.raw(this, key))
            sp.setSelection(if (cur >= 0) cur else 0)
            sp.isEnabled = enabled
            sp.alpha = if (enabled) 1f else 0.4f
            sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    Actions.set(this@MainActivity, key, Actions.IDS[position])
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }

            val sw = Switch(this)
            sw.text = Actions.SLOT_LABELS[i]
            sw.textSize = 16f
            sw.isChecked = enabled
            sw.setPadding(0, 32, 0, 8)
            sw.setOnCheckedChangeListener { _, checked ->
                Actions.setEnabled(this@MainActivity, key, checked)
                sp.isEnabled = checked
                sp.alpha = if (checked) 1f else 0.4f
            }

            root.addView(sw)
            root.addView(sp)
        }

        val btnReset = Button(this).apply {
            text = "Sab default par wapas"
            setOnClickListener {
                Actions.resetAll(this@MainActivity)
                showSettings()
            }
        }
        val btnBack = Button(this).apply {
            text = "⬅ Wapas"
            setOnClickListener { showHome() }
        }
        root.addView(btnReset)
        root.addView(btnBack)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (onSettings) showHome() else super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        if (!onSettings) refresh()
    }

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
