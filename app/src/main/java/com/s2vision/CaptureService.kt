package com.s2vision

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast

class CaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private lateinit var windowManager: WindowManager
    private var espView: EspView? = null
    private var toggleButton: ToggleButton? = null
    private var lastFrame = 0L
    private var frameBytes: ByteArray? = null

    private val thread = HandlerThread("capture").apply { start() }
    private val handler = Handler(thread.looper)
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun toast(msg: String) {
        mainHandler.post { Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show() }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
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

    private fun displaySize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = windowManager.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun addOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            toast("Нет разрешения «Поверх других приложений»")
            return
        }
        try {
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

            val tb = ToggleButton(
                this,
                onToggleAim = { Config.aimOn = !Config.aimOn },
                onToggleEsp = { Config.espOn = !Config.espOn }
            )
            tb.attach(windowManager)
            toggleButton = tb
        } catch (t: Throwable) {
            toast("Ошибка оверлея: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val resultCode = intent?.getIntExtra("rc", 0) ?: 0
            val data: Intent? = intent?.getParcelableExtra("data")
            if (resultCode == 0 || data == null) {
                stopSelf()
                return START_NOT_STICKY
            }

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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(1, notification)
            }

            addOverlay()

            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = mgr.getMediaProjection(resultCode, data)

            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSelf()
                }
            }, handler)

            val (w, h) = displaySize()
            frameBytes = ByteArray(w * h * 4)
            imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
            virtualDisplay = projection!!.createVirtualDisplay(
                "s2vision",
                w,
                h,
                resources.displayMetrics.densityDpi,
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
        } catch (t: Throwable) {
            toast("Старт упал: ${t.javaClass.simpleName}: ${t.message}")
        }

        return START_NOT_STICKY
    }

    private fun onFrame(image: Image) {
        try {
            val w = image.width
            val h = image.height
            val plane = image.planes[0]
            val buffer = plane.buffer
            var bytes = frameBytes
            if (bytes == null || bytes.size != w * h * 4) {
                bytes = ByteArray(w * h * 4)
                frameBytes = bytes
            }

            buffer.rewind()
            val need = w * 4
            if (plane.pixelStride == 4 && plane.rowStride == need && buffer.remaining() >= bytes.size) {
                buffer.position(0)
                buffer.get(bytes)
            } else {
                val row = ByteArray(need)
                for (y in 0 until h) {
                    val pos = y * plane.rowStride
                    if (pos + need <= buffer.limit()) {
                        buffer.position(pos)
                        buffer.get(row, 0, need)
                        System.arraycopy(row, 0, bytes, y * need, need)
                    }
                }
            }

            val targets = if (Config.espOn || Config.aimOn) Vision.analyze(bytes, w, h) else emptyList()

            mainHandler.post {
                if (Config.espOn) {
                    espView?.targets = targets
                    espView?.invalidate()
                } else if (espView?.targets?.isNotEmpty() == true) {
                    espView?.targets = emptyList()
                    espView?.invalidate()
                }
                toggleButton?.updateStatus(targets.size, AimService.instance != null)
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
        } catch (_: Throwable) {
        }
    }

    override fun onDestroy() {
        try {
            virtualDisplay?.release()
            imageReader?.close()
            projection?.stop()
        } catch (_: Throwable) {}
        mainHandler.post {
            try { toggleButton?.detach(windowManager) } catch (_: Throwable) {}
            try { espView?.let { windowManager.removeView(it) } } catch (_: Throwable) {}
        }
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
