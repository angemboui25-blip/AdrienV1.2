package com.adrien.assistant.domain

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.adrien.assistant.MainActivity
import com.adrien.assistant.data.preferences.AvatarBubbleStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Service de bulle flottante hors application (SYSTEM_ALERT_WINDOW / TYPE_APPLICATION_OVERLAY).
 * Règles strictes :
 * - JAMAIS affichée lorsque Adrien est au premier plan (masquée dès onStart / onResume).
 * - N'active jamais le micro ni aucune capture automatiquement.
 * - "Masquer la bulle" ferme UNIQUEMENT l'overlay (la notification Stop de ScreenCaptureService reste active).
 * - "Stop partage" (visible uniquement si ScreenCaptureService.isSessionActive == true) arrête MediaProjection.
 * - Style visuel fidèle à ThemeProfile (Barre Normale vs Nuage Manga Liquide Glace).
 */
class FloatingBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var panelView: LinearLayout? = null
    private var stopShareButton: Button? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isPanelExpanded = false
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var style: AvatarBubbleStyle = AvatarBubbleStyle.MANGA_LIQUID_GLASS
    private var isDark: Boolean = true
    private var primaryColor: Int = Color.parseColor("#06B6D4")
    private var secondaryColor: Int = Color.parseColor("#D946EF")
    private var accentColor: Int = Color.parseColor("#6366F1")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                removeOverlay()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SHOW -> {
                if (!Settings.canDrawOverlays(this)) {
                    removeOverlay()
                    stopSelf()
                    return START_NOT_STICKY
                }
                style = runCatching {
                    AvatarBubbleStyle.valueOf(
                        intent.getStringExtra(EXTRA_STYLE) ?: AvatarBubbleStyle.MANGA_LIQUID_GLASS.name
                    )
                }.getOrDefault(AvatarBubbleStyle.MANGA_LIQUID_GLASS)
                isDark = intent.getBooleanExtra(EXTRA_IS_DARK, true)
                primaryColor = intent.getIntExtra(EXTRA_PRIMARY_ARGB, primaryColor)
                secondaryColor = intent.getIntExtra(EXTRA_SECONDARY_ARGB, secondaryColor)
                accentColor = intent.getIntExtra(EXTRA_ACCENT_ARGB, accentColor)

                showOrRefreshOverlay()
                observeScreenShareState()
                return START_NOT_STICKY
            }
            else -> {
                removeOverlay()
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        removeOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeScreenShareState() {
        serviceScope.launch {
            ScreenCaptureService.isSessionActive.collect { active ->
                stopShareButton?.visibility = if (active) View.VISIBLE else View.GONE
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOrRefreshOverlay() {
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as WindowManager).also {
            windowManager = it
        }
        removeOverlayViewOnly()
        isPanelExpanded = false

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        // Handle principal (sphère Liquide Glace ou barre discrète)
        val handleView = buildHandleView()
        container.addView(handleView)

        // Mini-panneau compact dépliable au toucher simple
        val panel = buildExpandedPanel()
        panel.visibility = View.GONE
        panelView = panel
        container.addView(panel)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(140)
        }

        // Glisser pour déplacer la bulle, appui court pour ouvrir/replier le mini-panneau
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        val slopPx = dp(8)

        handleView.setOnTouchListener { _, event ->
            val currentParams = layoutParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = currentParams.x
                    initialY = currentParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > slopPx || abs(dy) > slopPx) moved = true
                    currentParams.x = (initialX + dx).coerceAtLeast(0)
                    currentParams.y = (initialY + dy).coerceAtLeast(dp(48))
                    runCatching { wm.updateViewLayout(container, currentParams) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        isPanelExpanded = !isPanelExpanded
                        panelView?.visibility = if (isPanelExpanded) View.VISIBLE else View.GONE
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(container, params)
            rootView = container
            layoutParams = params
            _isOverlayVisible.value = true
        }.onFailure {
            _isOverlayVisible.value = false
            stopSelf()
        }
    }

    private fun buildHandleView(): View {
        val labelColor = if (isDark) Color.WHITE else Color.parseColor("#0F172A")
        return when (style) {
            AvatarBubbleStyle.MANGA_LIQUID_GLASS -> {
                TextView(this).apply {
                    text = "✦"
                    gravity = Gravity.CENTER
                    setTextColor(labelColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                    typeface = Typeface.DEFAULT_BOLD
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(
                            withAlpha(primaryColor, 0.88f),
                            withAlpha(accentColor, 0.88f),
                            withAlpha(secondaryColor, 0.82f),
                        ),
                    ).apply {
                        shape = GradientDrawable.OVAL
                        setStroke(dp(2), Color.argb(210, 255, 255, 255))
                    }
                    val size = dp(52)
                    layoutParams = LinearLayout.LayoutParams(size, size)
                }
            }
            AvatarBubbleStyle.NORMAL_BAR -> {
                TextView(this).apply {
                    text = "Adrien"
                    gravity = Gravity.CENTER
                    setTextColor(labelColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(dp(14), dp(8), dp(14), dp(8))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(18).toFloat()
                        setColor(if (isDark) Color.argb(232, 17, 24, 46) else Color.argb(242, 246, 249, 255))
                        setStroke(dp(1), withAlpha(primaryColor, 0.85f))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                }
            }
        }
    }

    private fun buildExpandedPanel(): LinearLayout {
        val textColor = if (isDark) Color.WHITE else Color.parseColor("#0F172A")
        val panelBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(if (isDark) Color.argb(238, 12, 18, 36) else Color.argb(245, 246, 249, 255))
            setStroke(dp(1), withAlpha(primaryColor, 0.72f))
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBg
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(6)
            }
        }

        val openButton = Button(this).apply {
            text = "Ouvrir Adrien"
            isAllCaps = false
            setTextColor(textColor)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                val openIntent = Intent(this@FloatingBubbleService, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                startActivity(openIntent)
                removeOverlay()
                stopSelf()
            }
        }
        panel.addView(openButton)

        // Choix confirmé : Masquer la bulle ferme uniquement l'overlay (notification Stop active)
        val hideButton = Button(this).apply {
            text = "Masquer la bulle"
            isAllCaps = false
            setTextColor(textColor)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                removeOverlay()
                stopSelf()
            }
        }
        panel.addView(hideButton)

        // Visible uniquement pendant un partage d'écran actif
        val stopButton = Button(this).apply {
            text = "Stop partage"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#DC2626"))
            }
            visibility = if (ScreenCaptureService.isSessionActive.value) View.VISIBLE else View.GONE
            setOnClickListener {
                ScreenCaptureService.stop(this@FloatingBubbleService)
                visibility = View.GONE
            }
        }
        stopShareButton = stopButton
        panel.addView(stopButton)

        return panel
    }

    private fun removeOverlayViewOnly() {
        val view = rootView
        val wm = windowManager
        if (view != null && wm != null) {
            runCatching { wm.removeViewImmediate(view) }
        }
        rootView = null
        panelView = null
        stopShareButton = null
        layoutParams = null
        _isOverlayVisible.value = false
    }

    private fun removeOverlay() {
        removeOverlayViewOnly()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    private fun withAlpha(color: Int, factor: Float): Int {
        val alpha = (255f * factor.coerceIn(0f, 1f)).toInt()
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    companion object {
        const val ACTION_SHOW = "com.adrien.assistant.action.SHOW_FLOATING_BUBBLE"
        const val ACTION_HIDE = "com.adrien.assistant.action.HIDE_FLOATING_BUBBLE"
        const val EXTRA_STYLE = "extra_bubble_style"
        const val EXTRA_IS_DARK = "extra_is_dark"
        const val EXTRA_PRIMARY_ARGB = "extra_primary_argb"
        const val EXTRA_SECONDARY_ARGB = "extra_secondary_argb"
        const val EXTRA_ACCENT_ARGB = "extra_accent_argb"

        private val _isOverlayVisible = MutableStateFlow(false)
        val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

        fun show(
            context: Context,
            style: AvatarBubbleStyle,
            isDark: Boolean,
            primaryArgb: Int,
            secondaryArgb: Int,
            accentArgb: Int,
        ) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBubbleService::class.java).apply {
                action = ACTION_SHOW
                putExtra(EXTRA_STYLE, style.name)
                putExtra(EXTRA_IS_DARK, isDark)
                putExtra(EXTRA_PRIMARY_ARGB, primaryArgb)
                putExtra(EXTRA_SECONDARY_ARGB, secondaryArgb)
                putExtra(EXTRA_ACCENT_ARGB, accentArgb)
            }
            runCatching { context.startService(intent) }
        }

        fun hide(context: Context) {
            if (!_isOverlayVisible.value) return
            val intent = Intent(context, FloatingBubbleService::class.java).apply {
                action = ACTION_HIDE
            }
            runCatching { context.startService(intent) }
        }
    }
}
