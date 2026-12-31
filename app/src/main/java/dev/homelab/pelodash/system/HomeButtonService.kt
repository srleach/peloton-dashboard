package dev.homelab.pelodash.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView
import dev.homelab.pelodash.R

/**
 * Draws PeloDash's icon over the Peloton logo on the system Home button. The button itself belongs
 * to Peloton's system app and can't be changed; only an accessibility window may sit above it.
 * Touches pass through to the real button, and the service asks for no events or screen content.
 */
class HomeButtonService : AccessibilityService() {
    private var cover: View? = null

    @SuppressLint("RtlHardcoded")
    override fun onServiceConnected() {
        val density = resources.displayMetrics.density
        val padding = (7 * density).toInt()
        val view = ImageView(this).apply {
            setImageResource(R.drawable.ic_home_button)
            setBackgroundColor(Color.BLACK)
            setPadding(padding, padding, padding, padding)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            // Full-screen video hides the bar, and the icon has to go with it.
            setOnApplyWindowInsetsListener { v, insets ->
                v.alpha = if (insets.isVisible(WindowInsets.Type.navigationBars())) 1f else 0f
                insets
            }
        }
        val params = LayoutParams(
            (64 * density).toInt(),
            (48 * density).toInt(),
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or
                LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            title = "PeloDash home icon"
            fitInsetsTypes = 0
        }
        getSystemService(WindowManager::class.java).addView(view, params)
        cover = view
    }

    override fun onDestroy() {
        cover?.let { getSystemService(WindowManager::class.java).removeViewImmediate(it) }
        cover = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit
    override fun onInterrupt() = Unit
}
