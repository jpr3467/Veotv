package com.example.ui.components

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PrimeCyan
import kotlin.math.roundToInt

/**
 * True on Android TV devices so composables can skip costly visual layers/allocations
 * and keep D-pad / pointer scrolling at a steady 60fps.
 */
val LocalTvMode = compositionLocalOf { false }

object TvPointerMath {
    fun clamp(value: Float, min: Float, max: Float): Float {
        if (max <= min) return min
        return value.coerceIn(min, max)
    }

    /**
     * Smooth acceleration curve: slow precision at the start of a key hold,
     * ramping up smoothly so crossing a 1080p/4K TV screen feels fast and effortless.
     */
    fun speedDpPerSecond(heldMillis: Long): Float {
        val t = (heldMillis.coerceAtLeast(0L) / 420f).coerceIn(0f, 1f)
        val eased = t * t * (3f - 2f * t) // smoothstep
        return 270f + (560f * eased)
    }
}

/**
 * Virtual Air-Mouse / selection dot controlled with Android TV D-pad arrows + OK/Enter.
 * Uses mutableFloatStateOf + graphicsLayer so moving the dot triggers ZERO recompositions.
 */
class TvPointerController(
    val isTvDevice: Boolean
) {
    var isEnabled by mutableStateOf(isTvDevice)
        private set

    var isVisible by mutableStateOf(false)
        private set

    var xPx by mutableFloatStateOf(0f)
        private set

    var yPx by mutableFloatStateOf(0f)
        private set

    var clickScale by mutableFloatStateOf(1f)
        private set

    var modeToastText by mutableStateOf<String?>(null)
        private set

    private var hasInitializedPosition = false
    private var viewWidthPx = 0
    private var viewHeightPx = 0
    private var density = 1f

    private var heldKeyCode: Int = 0
    private var heldStartUptimeMs: Long = 0L
    private var lastFrameUptimeMs: Long = 0L
    private var lastScrollUptimeMs: Long = 0L
    private var isDispatchingSyntheticTouch = false

    private val handler = Handler(Looper.getMainLooper())
    private var activeDecorView: View? = null

    private val hideToastRunnable = Runnable { modeToastText = null }
    private val autoFadeRunnable = Runnable { isVisible = false }
    private val resetClickScaleRunnable = Runnable { clickScale = 1f }

    private val moveLoopRunnable = object : Runnable {
        override fun run() {
            val view = activeDecorView ?: return
            val key = heldKeyCode
            if (key == 0 || !isEnabled) return

            val now = SystemClock.uptimeMillis()
            val dtSec = ((now - lastFrameUptimeMs).coerceIn(8L, 48L)) / 1000f
            lastFrameUptimeMs = now

            val speedPx = TvPointerMath.speedDpPerSecond(now - heldStartUptimeMs) * density
            val step = speedPx * dtSec
            val edgeMargin = 10f * density
            val scrollTriggerMargin = 58f * density

            when (key) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    val prevY = yPx
                    yPx = TvPointerMath.clamp(yPx - step, edgeMargin, viewHeightPx - edgeMargin)
                    if (yPx <= scrollTriggerMargin && (prevY <= scrollTriggerMargin || yPx == edgeMargin)) {
                        maybeAutoScroll(view, deltaY = 72f * density, now = now)
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val prevY = yPx
                    yPx = TvPointerMath.clamp(yPx + step, edgeMargin, viewHeightPx - edgeMargin)
                    if (yPx >= viewHeightPx - scrollTriggerMargin &&
                        (prevY >= viewHeightPx - scrollTriggerMargin || yPx == viewHeightPx - edgeMargin)
                    ) {
                        maybeAutoScroll(view, deltaY = -72f * density, now = now)
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    xPx = TvPointerMath.clamp(xPx - step, edgeMargin, viewWidthPx - edgeMargin)
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    xPx = TvPointerMath.clamp(xPx + step, edgeMargin, viewWidthPx - edgeMargin)
                }
            }

            scheduleAutoFade()
            handler.postDelayed(this, 16L)
        }
    }

    fun updateBounds(widthPx: Int, heightPx: Int, densityValue: Float) {
        if (widthPx <= 0 || heightPx <= 0) return
        viewWidthPx = widthPx
        viewHeightPx = heightPx
        density = densityValue.coerceAtLeast(1f)
        val margin = 10f * density
        if (!hasInitializedPosition) {
            hasInitializedPosition = true
            xPx = widthPx * 0.5f
            yPx = heightPx * 0.45f
            if (isEnabled && isTvDevice) {
                isVisible = true
                scheduleAutoFade()
            }
        } else {
            xPx = TvPointerMath.clamp(xPx, margin, widthPx - margin)
            yPx = TvPointerMath.clamp(yPx, margin, heightPx - margin)
        }
    }

    fun toggleEnabled() {
        setEnabled(!isEnabled, showToast = true)
    }

    fun setEnabled(enabled: Boolean, showToast: Boolean = false) {
        stopMovement()
        isEnabled = enabled
        if (enabled && hasInitializedPosition) {
            isVisible = true
            scheduleAutoFade()
        } else {
            isVisible = false
        }
        if (showToast) {
            handler.removeCallbacks(hideToastRunnable)
            modeToastText = if (enabled) "Puntero TV activado" else "Modo control clásico"
            handler.postDelayed(hideToastRunnable, 1600L)
        }
    }

    fun stopMovement() {
        heldKeyCode = 0
        handler.removeCallbacks(moveLoopRunnable)
    }

    fun release() {
        stopMovement()
        handler.removeCallbacks(autoFadeRunnable)
        handler.removeCallbacks(hideToastRunnable)
        handler.removeCallbacks(resetClickScaleRunnable)
        activeDecorView = null
    }

    /**
     * Handles TV remote keys. Returns true when consumed by the virtual selection dot.
     * Never intercepts BACK, dialogs (handled in Activity), IME input, or fullscreen video.
     */
    fun onDispatchKeyEvent(
        event: KeyEvent,
        decorView: View,
        isTemporarilyBypassed: Boolean
    ): Boolean {
        if (!isTvDevice || isDispatchingSyntheticTouch) return false

        val keyCode = event.keyCode
        // Allow toggling pointer mode anytime with Menu / Info / Guide keys on TV remotes
        if (keyCode == KeyEvent.KEYCODE_MENU ||
            keyCode == KeyEvent.KEYCODE_INFO ||
            keyCode == KeyEvent.KEYCODE_GUIDE
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !isTemporarilyBypassed) {
                toggleEnabled()
                return true
            }
            return false
        }

        if (!isEnabled || isTemporarilyBypassed || viewWidthPx <= 0 || viewHeightPx <= 0) {
            if (event.action == KeyEvent.ACTION_UP && keyCode == heldKeyCode) {
                stopMovement()
            }
            return false
        }

        activeDecorView = decorView

        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    isVisible = true
                    scheduleAutoFade()
                    if (heldKeyCode != keyCode) {
                        val now = SystemClock.uptimeMillis()
                        heldKeyCode = keyCode
                        heldStartUptimeMs = now
                        lastFrameUptimeMs = now
                        applyTapNudge(keyCode, decorView)
                        handler.removeCallbacks(moveLoopRunnable)
                        handler.postDelayed(moveLoopRunnable, 16L)
                    }
                    return true
                } else if (event.action == KeyEvent.ACTION_UP) {
                    if (heldKeyCode == keyCode) {
                        stopMovement()
                    }
                    return true
                }
            }

            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    stopMovement()
                    isVisible = true
                    scheduleAutoFade()
                    dispatchTap(decorView, xPx, yPx)
                    return true
                } else if (event.action == KeyEvent.ACTION_UP) {
                    return true
                }
            }
        }
        return false
    }

    private fun applyTapNudge(keyCode: Int, decorView: View) {
        val margin = 10f * density
        val nudge = 18f * density
        val scrollMargin = 58f * density
        val now = SystemClock.uptimeMillis()
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                val atTop = yPx <= scrollMargin
                yPx = TvPointerMath.clamp(yPx - nudge, margin, viewHeightPx - margin)
                if (atTop) maybeAutoScroll(decorView, deltaY = 84f * density, now = now)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val atBottom = yPx >= viewHeightPx - scrollMargin
                yPx = TvPointerMath.clamp(yPx + nudge, margin, viewHeightPx - margin)
                if (atBottom) maybeAutoScroll(decorView, deltaY = -84f * density, now = now)
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                xPx = TvPointerMath.clamp(xPx - nudge, margin, viewWidthPx - margin)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                xPx = TvPointerMath.clamp(xPx + nudge, margin, viewWidthPx - margin)
            }
        }
    }

    private fun scheduleAutoFade() {
        handler.removeCallbacks(autoFadeRunnable)
        handler.postDelayed(autoFadeRunnable, 12_000L)
    }

    private fun dispatchTap(decorView: View, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        clickScale = 0.72f
        handler.removeCallbacks(resetClickScaleRunnable)
        handler.postDelayed(resetClickScaleRunnable, 110L)

        isDispatchingSyntheticTouch = true
        try {
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
            val up = MotionEvent.obtain(now, now + 24L, MotionEvent.ACTION_UP, x, y, 0)
            decorView.dispatchTouchEvent(down)
            decorView.dispatchTouchEvent(up)
            down.recycle()
            up.recycle()
        } catch (_: Exception) {
            // Safe guard against window teardown races
        } finally {
            isDispatchingSyntheticTouch = false
        }
    }

    private fun maybeAutoScroll(decorView: View, deltaY: Float, now: Long) {
        if (now - lastScrollUptimeMs < 130L) return
        lastScrollUptimeMs = now
        val startX = (viewWidthPx * 0.52f).coerceIn(120f, (viewWidthPx - 40f).coerceAtLeast(120f))
        val startY = (viewHeightPx * 0.5f).coerceIn(120f, (viewHeightPx - 120f).coerceAtLeast(120f))
        val endY = (startY + deltaY).coerceIn(60f, (viewHeightPx - 60f).coerceAtLeast(60f))
        val steps = 3

        isDispatchingSyntheticTouch = true
        try {
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, startX, startY, 0)
            decorView.dispatchTouchEvent(down)
            down.recycle()
            for (i in 1..steps) {
                val frac = i.toFloat() / steps
                val curY = startY + (endY - startY) * frac
                val move = MotionEvent.obtain(now, now + i * 12L, MotionEvent.ACTION_MOVE, startX, curY, 0)
                decorView.dispatchTouchEvent(move)
                move.recycle()
            }
            val up = MotionEvent.obtain(now, now + (steps + 1) * 12L, MotionEvent.ACTION_UP, startX, endY, 0)
            decorView.dispatchTouchEvent(up)
            up.recycle()
        } catch (_: Exception) {
            // Ignore transient window state issues
        } finally {
            isDispatchingSyntheticTouch = false
        }
    }
}

@Composable
fun TvPointerOverlay(
    controller: TvPointerController,
    isHiddenTemporarily: Boolean,
    modifier: Modifier = Modifier
) {
    if (!controller.isTvDevice) return

    Box(modifier = modifier.fillMaxSize()) {
        // High-contrast selection dot positioned purely via graphicsLayer (zero recompositions)
        if (controller.isEnabled && controller.isVisible && !isHiddenTemporarily) {
            Canvas(
                modifier = Modifier
                    .size(26.dp)
                    .graphicsLayer {
                        val half = size.width / 2f
                        translationX = controller.xPx.roundToInt() - half
                        translationY = controller.yPx.roundToInt() - half
                        scaleX = controller.clickScale
                        scaleY = controller.clickScale
                    }
                    .testTag("tv_pointer_dot")
            ) {
                val r = size.minDimension / 2f
                // Soft dark halo for contrast over white hero buttons / bright posters
                drawCircle(
                    color = ObsidianBlack.copy(alpha = 0.72f),
                    radius = r
                )
                // Crisp PrimeCyan selection ring
                drawCircle(
                    color = PrimeCyan,
                    radius = r - 2.dp.toPx(),
                    style = Stroke(width = 2.5.dp.toPx())
                )
                // Bright white center pointer dot
                drawCircle(
                    color = Color.White,
                    radius = 4.6.dp.toPx()
                )
            }
        }

        AnimatedVisibility(
            visible = controller.modeToastText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp)
        ) {
            Surface(
                color = ObsidianBlack.copy(alpha = 0.90f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, PrimeCyan.copy(alpha = 0.75f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.TouchApp,
                        contentDescription = null,
                        tint = PrimeCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = controller.modeToastText.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
