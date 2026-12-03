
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
    private var lastKnownBall: PointF? = null

    private val liveDetectionRunnable = object : Runnable {
        override fun run() {
            if (isLiveTracking) {
                refreshOverlay()
                mainHandler.postDelayed(this, 160L)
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

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        val resultCode = intent?.getIntExtra("RESULT_CODE", -1) ?: -1

        val dataIntent: Intent? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
            metrics.widthPixels * 0.21f,
            metrics.heightPixels * 0.19f,
            metrics.widthPixels * 0.79f,
            metrics.heightPixels * 0.795f
        )

        rendererView = OverlayRendererView(this).apply {
            updateField(defaultField)
        }

        val rendererParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        windowManager.addView(rendererView, rendererParams)

        bubbleView = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_compass)
            setBackgroundColor(0xCC1E293B.toInt())
            setPadding(28, 28, 28, 28)
            contentDescription = "Plato Rebound Assistant"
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
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()

                        if (kotlin.math.abs(dx) > 12 ||
                            kotlin.math.abs(dy) > 12
                        ) {
                            moved = true
                        }

                        bubbleParams.x = startX + dx
                        bubbleParams.y = startY + dy
                        windowManager.updateViewLayout(bubbleView, bubbleParams)
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            v.performClick()
                            refreshOverlay()
                        }
                        return true
                    }
                }

                return false
            }
        })

        bubbleView.setOnClickListener {
            refreshOverlay()
        }

        windowManager.addView(bubbleView, bubbleParams)
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        releaseProjection()

        val manager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        val projection = manager.getMediaProjection(resultCode, data) ?: return
        mediaProjection = projection

        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    mainHandler.post {
                        releaseProjection()
                    }
                }
            },
            mainHandler
        )

        val metrics = resources.displayMetrics
        val width = metrics.widthPixels / 2
        val height = metrics.heightPixels / 2

        imageReader = ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            3
        )

        virtualDisplay = projection.createVirtualDisplay(
            "PlatoReboundCapture",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            mainHandler
        )

        mainHandler.removeCallbacks(liveDetectionRunnable)
        isLiveTracking = true
        mainHandler.post(liveDetectionRunnable)
    }

    private fun refreshOverlay() {
        val image = imageReader?.acquireLatestImage()

        if (image == null) {
            rendererView.ballPosition = lastKnownBall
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

            val bitmap = Bitmap.createBitmap(
                rawBitmap,
                0,
                0,
                it.width,
                it.height
            )

            rawBitmap.recycle()

            val screenWidth = resources.displayMetrics.widthPixels.toFloat()
            val screenHeight = resources.displayMetrics.heightPixels.toFloat()

            val scaleX = bitmap.width / screenWidth
            val scaleY = bitmap.height / screenHeight

            val field = rendererView.fieldRect

            val scaledField = RectF(
                field.left * scaleX,
                field.top * scaleY,
                field.right * scaleX,
                field.bottom * scaleY
            )

            val detectedBall = analyzer.detectBallPosition(bitmap, scaledField)
            val detectedAim = analyzer.detectAimCandidate(bitmap, scaledField)

            if (detectedBall != null) {
                lastKnownBall = PointF(
                    detectedBall.x / scaleX,
                    detectedBall.y / scaleY
                )
            }

            rendererView.ballPosition = lastKnownBall

            rendererView.aimCandidate = detectedAim?.let { candidate ->
                AimCandidate(
                    first = PointF(
                        candidate.first.x / scaleX,
                        candidate.first.y / scaleY
                    ),
                    second = PointF(
                        candidate.second.x / scaleX,
                        candidate.second.y / scaleY
                    ),
                    confidence = candidate.confidence,
                    length = candidate.length / scaleX
                )
            }

            bitmap.recycle()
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "plato_rebound_channel",
                "Plato Rebound Assistant",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, "plato_rebound_channel")
                .setContentTitle("Plato Rebound Assistant actif")
                .setContentText("Détection du ballon et de la visée")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Plato Rebound Assistant actif")
                .setContentText("Détection du ballon et de la visée")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .build()
        }
    }

    override fun onDestroy() {
        releaseProjection()

        if (::bubbleView.isInitialized) {
            windowManager.removeView(bubbleView)
        }

        if (::rendererView.isInitialized) {
            windowManager.removeView(rendererView)
        }

        super.onDestroy()
    }
}
