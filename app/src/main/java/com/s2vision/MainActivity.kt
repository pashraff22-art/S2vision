package com.s2vision

import android.content.Intent
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val requestCode = 100
    private lateinit var statusOverlay: TextView
    private lateinit var statusAccess: TextView
    private lateinit var btnOverlay: Button
    private lateinit var btnAccess: Button
    private lateinit var btnStart: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.BLACK)
        }

        val title = TextView(this).apply {
            text = "S2Vision"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 32)
        }

        statusOverlay = TextView(this).apply { textSize = 15f; setTextColor(Color.LTGRAY) }
        statusAccess = TextView(this).apply { textSize = 15f; setTextColor(Color.LTGRAY) }

        btnOverlay = Button(this).apply {
            text = "1. Разрешить поверх окон"
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        btnAccess = Button(this).apply {
            text = "2. Включить Спец. возможности"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        btnStart = Button(this).apply {
            text = "3. СТАРТ ЗАХВАТА"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Сначала дай разрешение поверх окон", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(mgr.createScreenCaptureIntent(), requestCode)
            }
        }

        root.addView(title)
        root.addView(statusOverlay)
        root.addView(btnOverlay)
        root.addView(statusAccess)
        root.addView(btnAccess)
        root.addView(btnStart)

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val overlayOk = Settings.canDrawOverlays(this)
        statusOverlay.text = "Оверлей: ${if (overlayOk) "РАЗРЕШЁН" else "нет"}"
        btnOverlay.isEnabled = !overlayOk

        val accessOk = isAccessibilityEnabled()
        statusAccess.text = "Спец. возможности: ${if (accessOk) "ВКЛ" else "выкл"}"
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = "$packageName/com.s2vision.AimService"
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == this.requestCode && resultCode == RESULT_OK && data != null) {
            val intent = Intent(this, CaptureService::class.java)
                .putExtra("rc", resultCode)
                .putExtra("data", data)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            Toast.makeText(this, "Захват запускается...", Toast.LENGTH_SHORT).show()
        }
    }
}
