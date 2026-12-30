package com.s2vision

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager

class CaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private lateinit var windowManager: WindowManager
    private var espView: EspView? = null
    private var toggleButton: ToggleButton? = null
    private var lastFrame = 0L

    private val thread = HandlerThread("capture").apply { start() }
    private val handler = Handler(thread.looper)

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        addOverlay()

        val tb = ToggleButton(
            this,
            onToggleAim = { Config.aimOn = !Config.aimOn },
            onToggleEsp = { Config.espOn = !Config.espOn }
        )
        tb.attach(windowManager)
        toggleButton = tb
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "s2vision",
                "S2Vision",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun addOverlay() {
        val view = EspView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        windowManager.addView(view, lp)
        espView = view
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("rc", 0) ?: return START_NOT_STICKY
        val data: Intent = intent.getParcelableExtra("data") ?: return START_NOT_STICKY

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, "s2vision")
        } else {
            Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle("S2Vision")
            .setContentText("Захват экрана активен")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        startForeground(1, notification)

        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mgr.getMediaProjection(resultCode, data)

        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels

        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        virtualDisplay = projection!!.createVirtualDisplay(
            "s2vision",
            w,
            h,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            handler
        )

        imageReader!!.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            val now = SystemClock.uptimeMillis()
            if (now - lastFrame >= 30) {
                lastFrame = now
                onFrame(image)
            }
            image.close()
        }, handler)

        return START_STICKY
    }

    private fun onFrame(image: Image) {
        val w = image.width
        val h = image.height
        val plane = image.planes[0]
        val buffer = plane.buffer
        val bytes = ByteArray(w * h * 4)

        if (plane.pixelStride == 4 && plane.rowStride == w * 4) {
            buffer.get(bytes)
        } else {
            for (y in 0 until h) {
                buffer.position(y * plane.rowStride)
                buffer.get(bytes, y * w * 4, w * 4)
            }
        }

        val targets = if (Config.espOn || Config.aimOn) Vision.analyze(bytes, w, h) else emptyList()

        if (Config.espOn) {
            espView?.targets = targets
            handler.post { espView?.invalidate() }
        } else if (espView?.targets?.isNotEmpty() == true) {
            espView?.targets = emptyList()
            handler.post { espView?.invalidate() }
        }

        val aim = AimService.instance
        if (aim != null) {
            val c = aim.controller
            c.screen(w, h)
            if (!c.wasStarted()) {
                c.start()
                c.markStarted()
            }

            if (Config.aimOn && targets.isNotEmpty()) {
                val px = w / 2f
                val py = h / 2f
                val nearest = targets.minByOrNull {
                    val dx = it.center.x - px
                    val dy = it.center.y - py
                    dx * dx + dy * dy
                }
                if (nearest != null) {
                    val dx = nearest.center.x - px
                    val dy = nearest.center.y - py
                    if (dx * dx + dy * dy < Config.aimFov * Config.aimFov) {
                        c.update(nearest.center.x, nearest.center.y)
                    } else {
                        c.targetLost(SystemClock.uptimeMillis())
                    }
                }
            } else {
                c.targetLost(SystemClock.uptimeMillis())
            }
        }
    }

    override fun onDestroy() {
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        toggleButton?.detach(windowManager)
        espView?.let { windowManager.removeView(it) }
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
