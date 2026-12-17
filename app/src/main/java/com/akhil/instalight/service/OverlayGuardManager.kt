package com.akhil.instalight.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Displays a brief, non-intrusive blocking shield banner strictly inside the
 * AccessibilityService's own TYPE_ACCESSIBILITY_OVERLAY window (requires zero
 * SYSTEM_ALERT_WINDOW permission).
 */
class OverlayGuardManager(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var currentOverlay: View? = null

    private val dismissRunnable = Runnable { dismiss() }

    fun showTransientShield(message: String, durationMs: Long = 1_400L) {
        handler.post {
            dismissInternal()

            val view = buildBannerView(message)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(48)
            }

            runCatching {
                windowManager.addView(view, params)
                currentOverlay = view
                handler.removeCallbacks(dismissRunnable)
                handler.postDelayed(dismissRunnable, durationMs)
            }
        }
    }

    fun dismiss() {
        handler.post { dismissInternal() }
    }

    private fun dismissInternal() {
        handler.removeCallbacks(dismissRunnable)
        val view = currentOverlay ?: return
        currentOverlay = null
        runCatching { windowManager.removeViewImmediate(view) }
    }

    private fun buildBannerView(message: String): View {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0F172A"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#FF14B8A6"))
            }
            elevation = dp(8).toFloat()
        }

        val title = TextView(context).apply {
            text = "ZeroScroll. Restricted Mode"
            setTextColor(Color.parseColor("#FF2DD4BF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        val body = TextView(context).apply {
            text = message
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(3), 0, 0)
        }

        container.addView(title)
        container.addView(body)

        return LinearLayout(context).apply {
            setPadding(dp(16), 0, dp(16), 0)
            addView(
                container,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
