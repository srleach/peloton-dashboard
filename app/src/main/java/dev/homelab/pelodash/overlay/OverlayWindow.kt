package dev.homelab.pelodash.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.homelab.pelodash.App
import dev.homelab.pelodash.core.RidePhase
import kotlin.math.abs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One showing of the overlay: create, [show] once, and [dismiss] once if that succeeded. Main thread only. */
internal class OverlayWindow(
    private val app: App,
    /** While true the bar is hidden and takes no touches, but keeps its place. */
    private val covered: StateFlow<Boolean>,
    private val onHome: () -> Unit,
    private val onHide: () -> Unit,
) {
    private val windowManager = app.getSystemService(WindowManager::class.java)
    private val owner = Owner()
    private val root = DragLayout(app)

    // Bottom-centre gravity makes the stored offset (0, 0) the default place, and keeps the bar
    // centred on the same spot when its width changes.
    private val params = LayoutParams(
        LayoutParams.WRAP_CONTENT,
        LayoutParams.WRAP_CONTENT,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        title = "PeloDash overlay"
        x = app.settings.data.value.overlayX
        y = app.settings.data.value.overlayY
    }

    /** Returns false if the system refused the window. */
    fun show(): Boolean {
        val settings = app.settings
        val states = combine(app.ride.metrics, app.heartRate.bpm, settings.data, ::overlayState).stateIn(
            owner.lifecycleScope,
            SharingStarted.Eagerly,
            overlayState(app.ride.metrics.value, app.heartRate.bpm.value, settings.data.value),
        )
        val actions = OverlayActions(
            toggleCompact = { settings.update { it.copy(overlayCompact = !it.overlayCompact) } },
            pause = app.ride::pause,
            resume = app.ride::resume,
            home = onHome,
            hide = onHide,
        )
        // On the root, because Compose looks the owners up from the top of the window.
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.setViewTreeViewModelStoreOwner(owner)
        root.visibility = if (covered.value) View.GONE else View.VISIBLE
        root.addView(ComposeView(app).apply { setContent { OverlayBar(states, actions) } })

        try {
            windowManager.addView(root, params)
        } catch (e: WindowManager.BadTokenException) {
            return refused(e)
        } catch (e: SecurityException) {
            return refused(e)
        }
        owner.resume()

        owner.lifecycleScope.launch {
            app.ride.metrics.map { it.phase == RidePhase.Active }.distinctUntilChanged().collect(::keepScreenOn)
        }
        owner.lifecycleScope.launch {
            covered.collect { root.visibility = if (it) View.GONE else View.VISIBLE }
        }
        owner.lifecycleScope.launch {
            settings.data.map { BarOffset(it.overlayX, it.overlayY) }.distinctUntilChanged().collect(::moveTo)
        }
        return true
    }

    fun dismiss() {
        windowManager.removeViewImmediate(root)
        owner.destroy()
    }

    private fun refused(e: Exception): Boolean {
        Log.w("OverlayWindow", "Overlay window refused", e)
        owner.destroy()
        return false
    }

    private fun keepScreenOn(on: Boolean) {
        val flag = LayoutParams.FLAG_KEEP_SCREEN_ON
        val flags = if (on) params.flags or flag else params.flags and flag.inv()
        if (flags == params.flags) return
        params.flags = flags
        windowManager.updateViewLayout(root, params)
    }

    private fun moveTo(offset: BarOffset) {
        if (offset.x == params.x && offset.y == params.y) return
        params.x = offset.x
        params.y = offset.y
        windowManager.updateViewLayout(root, params)
    }

    private fun clamp(offset: BarOffset): BarOffset {
        val metrics = windowManager.currentWindowMetrics
        val bars = metrics.windowInsets.getInsets(WindowInsets.Type.systemBars())
        return offset.clamped(
            barWidth = root.width,
            barHeight = root.height,
            areaWidth = metrics.bounds.width() - bars.left - bars.right,
            areaHeight = metrics.bounds.height() - bars.top - bars.bottom,
        )
    }

    /**
     * Moves the window when a finger travels past the touch slop; shorter touches reach Compose as
     * taps. Uses raw coordinates, since local ones shift as the window moves under the finger.
     */
    private inner class DragLayout(context: Context) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var start = BarOffset(0, 0)
        private var dragging = false

        /**
         * The system first offers a wrap-content window only 580dp on a tablet, and Compose fits
         * itself into that without asking for more. Offer the full display width instead.
         */
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val displayWidth = resources.displayMetrics.widthPixels
            super.onMeasure(MeasureSpec.makeMeasureSpec(displayWidth, MeasureSpec.AT_MOST), heightMeasureSpec)
        }

        /** The system's own offer is the same after a rotation, so it would reuse the old measurement. */
        override fun onConfigurationChanged(newConfig: Configuration) {
            super.onConfigurationChanged(newConfig)
            requestLayout()
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    dragging = false
                }
                // On a busy tablet the moves can be merged or dropped, so the first sign of a drag
                // may be far from the touch-down point, or only the lift itself.
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP ->
                    if (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop) {
                        // The system keeps the window on screen without telling us, so the
                        // requested offset can lie beyond where the bar really is.
                        start = clamp(BarOffset(params.x, params.y))
                        dragging = true
                        onDrag(event)
                        return true
                    }
            }
            return dragging
        }

        @SuppressLint("ClickableViewAccessibility") // Taps are handled by Compose.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (!dragging) return false
            onDrag(event)
            return true
        }

        private fun onDrag(event: MotionEvent) {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> follow(event)
                // A lifted second finger can change which pointer rawX refers to, so it ends the drag.
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                    if (event.actionMasked == MotionEvent.ACTION_UP) follow(event)
                    dragging = false
                    app.settings.update { it.copy(overlayX = params.x, overlayY = params.y) }
                }
            }
        }

        private fun follow(event: MotionEvent) = moveTo(
            clamp(
                BarOffset(
                    x = start.x + (event.rawX - downX).toInt(),
                    y = start.y - (event.rawY - downY).toInt(),
                ),
            ),
        )
    }

    private class Owner : SavedStateRegistryOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = savedState.savedStateRegistry
        override val viewModelStore = ViewModelStore()

        init {
            savedState.performRestore(null)
            registry.currentState = Lifecycle.State.CREATED
        }

        fun resume() {
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }
}
