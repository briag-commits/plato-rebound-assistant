package com.example.platobound

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var rendererView: OverlayRendererView
    private lateinit var bubbleView: ImageView

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val analyzer = FrameAnalyzer()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isLiveTracking = false

    private val liveDetectionRunnable = object : Runnable {
        override fun run() {
            if (isLiveTracking) {
                triggerAutoDetection(rotateAngleOnRun = false)
                mainHandler.postDelayed(this, 250L)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(101, buildNotification())
        setupOverlayViews()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("RESULT_CODE", -1) ?: -1
        val dataIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("DATA_INTENT", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra("DATA_INTENT")
        }

        if (resultCode != -1 && dataIntent != null) {
            setupMediaProjection(resultCode, dataIntent)
        }
        return START_NOT_STICKY
    }

    private fun setupOverlayViews() {
        val metrics = resources.displayMetrics
        val defaultField = RectF(
            metrics.widthPixels * 0.205f,
            metrics.heightPixels * 0.185f,
            metrics.widthPixels * 0.795f,
            metrics.heightPixels * 0.805f
        )

        rendererView = OverlayRendererView(this).apply {
            updateField(defaultField)
        }

        val trajectoryParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(rendererView, trajectoryParams)

        bubbleView = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_compass)
            setBackgroundColor(0xCC1E293B.toInt())
            val pad = 28
            setPadding(pad, pad, pad, pad)
        }

        val bubbleParams = WindowManager.LayoutParams(
            136,
            136,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 220
        }

        bubbleView.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var moved = false

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = bubbleParams.x
                        startY = bubbleParams.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false

                        bubbleView.setBackgroundColor(0xCC00E5FF.toInt())
                        bubbleView.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).start()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()
                        if (kotlin.math.abs(dx) > 12 || kotlin.math.abs(dy) > 12) {
                            moved = true
                        }
                        bubbleParams.x = startX + dx
                        bubbleParams.y = startY + dy
                        windowManager.updateViewLayout(bubbleView, bubbleParams)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        bubbleView.animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                        mainHandler.postDelayed({
                            bubbleView.setBackgroundColor(0xCC1E293B.toInt())
                        }, 150)

                        if (!moved) {
                            v.performClick()
                            triggerAutoDetection(rotateAngleOnRun = true)
                        }
                        return true
                    }
                }
                return false
            }
        })

        windowManager.addView(bubbleView, bubbleParams)
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        releaseProjection()

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, data) ?: return
        mediaProjection = projection

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post { releaseProjection() }
            }
        }, mainHandler)

        val metrics = resources.displayMetrics
        val width = metrics.widthPixels / 2
        val height = metrics.heightPixels / 2
        val density = metrics.densityDpi

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "PlatoReboundCapture",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler
        )

        mainHandler.removeCallbacks(liveDetectionRunnable)
        isLiveTracking = true
        mainHandler.postDelayed(liveDetectionRunnable, 250L)
    }

    private fun triggerAutoDetection(rotateAngleOnRun: Boolean = true) {
        val reader = imageReader
        val image = reader?.acquireLatestImage()

        if (image == null) {
            rendererView.ballPosition = PointF(
                rendererView.fieldRect.centerX(),
                rendererView.fieldRect.centerY()
            )
            if (rotateAngleOnRun) {
                rendererView.aimAngleDeg = (rendererView.aimAngleDeg + 15f).let {
                    if (it > 180f) it - 360f else it
                }
            }
            rendererView.invalidate()
            return
        }

        image.use {
            val plane = it.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * it.width

            val rawBitmap = Bitmap.createBitmap(
                it.width + rowPadding / pixelStride,
                it.height,
                Bitmap.Config.ARGB_8888
            )
            rawBitmap.copyPixelsFromBuffer(buffer)

            val fullBitmap = Bitmap.createBitmap(rawBitmap, 0, 0, it.width, it.height)
            rawBitmap.recycle()

            val scaleX = fullBitmap.width.toFloat() / resources.displayMetrics.widthPixels
            val scaleY = fullBitmap.height.toFloat() / resources.displayMetrics.heightPixels

            val scaledField = RectF(
                rendererView.fieldRect.left * scaleX,
                rendererView.fieldRect.top * scaleY,
                rendererView.fieldRect.right * scaleX,
                rendererView.fieldRect.bottom * scaleY
            )

            val detected = analyzer.detectBallPosition(fullBitmap, scaledField)
            fullBitmap.recycle()

            rendererView.ballPosition = if (detected != null) {
                PointF(detected.x / scaleX, detected.y / scaleY)
            } else {
                PointF(
                    rendererView.fieldRect.centerX(),
                    rendererView.fieldRect.centerY()
                )
            }
            if (rotateAngleOnRun) {
                rendererView.aimAngleDeg = (rendererView.aimAngleDeg + 15f).let {
                    if (it > 180f) it - 360f else it
                }
            }
            rendererView.invalidate()
        }
    }

    private fun releaseProjection() {
        isLiveTracking = false
        mainHandler.removeCallbacks(liveDetectionRunnable)
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.stop()
        mediaProjection = null
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "plato_rebound_channel",
            "Plato Rebound Assistant",
            NotificationManager.IMPORTANCE_LOW
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return Notification.Builder(this, "plato_rebound_channel")
            .setContentTitle("Plato Rebound Assistant actif")
            .setContentText("Touchez la bulle pour analyser le ballon et les rebonds")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
    }

    override fun onDestroy() {
        releaseProjection()
        if (::bubbleView.isInitialized) windowManager.removeView(bubbleView)
        if (::rendererView.isInitialized) windowManager.removeView(rendererView)
        super.onDestroy()
    }
}
