package com.adrien.assistant.domain

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ScreenCaptureEvent {
    data class FrameCaptured(val bitmap: Bitmap, val captureId: Long) : ScreenCaptureEvent
    data class StoppedByUser(val reason: String) : ScreenCaptureEvent
    data class StoppedBySystem(val reason: String) : ScreenCaptureEvent
    data class Error(val reason: String) : ScreenCaptureEvent
}

/**
 * Service de premier plan Android 14+ dédié à MediaProjection.
 * Garde-fous stricts :
 * - Notification synchrone startForeground(FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) AVANT getMediaProjection().
 * - Jeton de consentement strictement à usage unique (EXTRA_SESSION_ID monotone + removeExtra).
 * - Arrêt immédiat sur callback onStop(), verrouillage écran (ACTION_SCREEN_OFF) ou action "Stop partage".
 * - Libération explicite de VirtualDisplay, ImageReader et MediaProjection.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var captureCounter = 0L
    private var screenOffReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                stopAndEmitSystemStop("Partage interrompu (écran verrouillé).")
            }
        }
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopAndEmitSystemStop("Partage arrêté par le système.")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                releaseResources()
                _events.tryEmit(ScreenCaptureEvent.StoppedByUser("Partage d’écran arrêté."))
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SNAPSHOT -> {
                captureSingleFrame()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                // Notification synchrone obligatoire sous Android 14+ AVANT getMediaProjection
                startForegroundWithProjectionType()

                val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, 0L)
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val consentData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                // Efface immédiatement la référence dans l'intent pour éviter toute réutilisation
                intent.removeExtra(EXTRA_RESULT_DATA)

                if (sessionId <= 0L || sessionId <= lastConsumedSessionId) {
                    _isSessionActive.value = false
                    _events.tryEmit(
                        ScreenCaptureEvent.Error(
                            "Jeton de partage déjà utilisé ou expiré. Relance depuis la bulle."
                        )
                    )
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (resultCode != Activity.RESULT_OK || consentData == null) {
                    _isSessionActive.value = false
                    _events.tryEmit(ScreenCaptureEvent.Error("Jeton de partage d’écran invalide."))
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }

                lastConsumedSessionId = sessionId
                startProjectionSession(resultCode, consentData)
                return START_NOT_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        releaseResources()
        super.onDestroy()
    }

    private fun stopAndEmitSystemStop(reason: String) {
        releaseResources()
        _events.tryEmit(ScreenCaptureEvent.StoppedBySystem(reason))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerScreenOffReceiver() {
        if (screenOffReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenOffReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            screenOffReceiverRegistered = true
        }
    }

    private fun unregisterScreenOffReceiver() {
        if (!screenOffReceiverRegistered) return
        runCatching { unregisterReceiver(screenOffReceiver) }
        screenOffReceiverRegistered = false
    }

    private fun startForegroundWithProjectionType() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Partage d’écran ponctuel",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)

        val stopIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            901,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Adrien — Partage d’écran actif")
            .setContentText("Capture ponctuelle à la demande. Touche Stop pour arrêter.")
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, "Stop partage", stopPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startProjectionSession(resultCode: Int, consentData: Intent) {
        releaseResources()
        runCatching {
            registerScreenOffReceiver()

            val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpManager.getMediaProjection(resultCode, consentData)
                ?: throw IllegalStateException("MediaProjection indisponible.")
            projection.registerCallback(projectionCallback, mainHandler)
            mediaProjection = projection

            val (width, height, density) = computeCaptureDimensions()
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            virtualDisplay = projection.createVirtualDisplay(
                "AdrienBubbleCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler,
            )
            _isSessionActive.value = true

            // Capture initiale ponctuelle après un court délai d'amorçage du VirtualDisplay
            mainHandler.postDelayed({ captureSingleFrame() }, 240L)
        }.onFailure { err ->
            releaseResources()
            val message = when (err) {
                is SecurityException -> VisionAnalyzer.PROTECTED_SCREEN_MESSAGE
                else -> "Échec démarrage partage écran : ${err.message ?: "erreur inconnue"}"
            }
            _events.tryEmit(ScreenCaptureEvent.Error(message))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun captureSingleFrame() {
        val reader = imageReader ?: run {
            _isSessionActive.value = false
            _events.tryEmit(ScreenCaptureEvent.Error("Aucune session écran active."))
            return
        }
        runCatching {
            val image = reader.acquireLatestImage()
            if (image == null) {
                mainHandler.postDelayed({
                    val retry = imageReader?.acquireLatestImage()
                    if (retry != null) {
                        val bmp = try {
                            imageToBitmap(retry)
                        } finally {
                            retry.close()
                        }
                        _events.tryEmit(ScreenCaptureEvent.FrameCaptured(bmp, ++captureCounter))
                    } else {
                        _events.tryEmit(ScreenCaptureEvent.Error(VisionAnalyzer.PROTECTED_SCREEN_MESSAGE))
                    }
                }, 180L)
                return
            }
            val bitmap = try {
                imageToBitmap(image)
            } finally {
                image.close()
            }
            _events.tryEmit(ScreenCaptureEvent.FrameCaptured(bitmap, ++captureCounter))
        }.onFailure { err ->
            _events.tryEmit(
                ScreenCaptureEvent.Error(
                    if (err is SecurityException) VisionAnalyzer.PROTECTED_SCREEN_MESSAGE
                    else "Capture indisponible : ${err.message ?: "erreur inconnue"}"
                )
            )
        }
    }

    private fun imageToBitmap(image: android.media.Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val padded = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888,
        )
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) {
            padded
        } else {
            val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
            padded.recycle()
            cropped
        }
    }

    private fun computeCaptureDimensions(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        // Limite la résolution de capture pour maîtriser mémoire et batterie
        val scale = if (metrics.widthPixels > 720) 720f / metrics.widthPixels else 1f
        val w = (metrics.widthPixels * scale).toInt().coerceAtLeast(320)
        val h = (metrics.heightPixels * scale).toInt().coerceAtLeast(480)
        return Triple(w, h, metrics.densityDpi)
    }

    private fun releaseResources() {
        _isSessionActive.value = false
        mainHandler.removeCallbacksAndMessages(null)
        unregisterScreenOffReceiver()
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
    }

    companion object {
        private const val CHANNEL_ID = "adrien_media_projection"
        private const val NOTIFICATION_ID = 1402
        const val ACTION_START = "com.adrien.assistant.action.START_SCREEN_CAPTURE"
        const val ACTION_SNAPSHOT = "com.adrien.assistant.action.SNAPSHOT_SCREEN"
        const val ACTION_STOP = "com.adrien.assistant.action.STOP_SCREEN_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_SESSION_ID = "extra_session_id"

        @Volatile
        private var lastConsumedSessionId = 0L

        private val _isSessionActive = MutableStateFlow(false)
        val isSessionActive: StateFlow<Boolean> = _isSessionActive.asStateFlow()

        private val _events = MutableSharedFlow<ScreenCaptureEvent>(
            replay = 0,
            extraBufferCapacity = 8,
        )
        val events: SharedFlow<ScreenCaptureEvent> = _events.asSharedFlow()

        fun start(context: Context, resultCode: Int, data: Intent, sessionId: Long) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            context.startForegroundService(intent)
        }

        fun requestSnapshot(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_SNAPSHOT
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
