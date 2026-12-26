package com.libremobileos.freeform.server.ui

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import com.libremobileos.freeform.server.ui.FreeformWindow.WindowAction
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

class MoveTouchListener(
    private val window: FreeformWindow
) : View.OnTouchListener {
    private val touchSlop = ViewConfiguration.get(window.context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    private var windowStartX = 0
    private var windowStartY = 0
    private var dragging = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                window.bringToFront()
                startX = event.rawX
                startY = event.rawY
                windowStartX = window.windowParams.x
                windowStartY = window.windowParams.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val deltaX = event.rawX - startX
                val deltaY = event.rawY - startY
                if (!dragging && hypot(deltaX, deltaY) <= touchSlop) return true
                dragging = true
                window.windowParams.apply {
                    x = windowStartX + deltaX.roundToInt()
                    y = windowStartY + deltaY.roundToInt()
                }
                window.updateWindowLayout()
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    window.makeSureFreeformInScreen()
                } else if (hypot(event.rawX - startX, event.rawY - startY) <= touchSlop) {
                    v.performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) window.makeSureFreeformInScreen()
            }
        }
        return true
    }
}

class PillGestureController(
    private val window: FreeformWindow,
    private val pillView: View
) : View.OnTouchListener {
    companion object {
        private const val MIN_SWIPE_DP = 40
    }

    private val touchSlop = ViewConfiguration.get(pillView.context).scaledTouchSlop
    private val swipeThreshold = max(dp(MIN_SWIPE_DP), touchSlop)
    private var startX = 0f
    private var startY = 0f
    private var activeAction: WindowAction? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                window.bringToFront()
                startX = event.rawX
                startY = event.rawY
                window.freeformLayout.animate().cancel()
                updateAction(null)
                animatePressed(true)
            }
            MotionEvent.ACTION_MOVE -> {
                updateInteractiveScale(event.rawY - startY)
                updateAction(swipeAction(event.rawX - startX, event.rawY - startY))
            }
            MotionEvent.ACTION_UP -> {
                val deltaX = event.rawX - startX
                val deltaY = event.rawY - startY
                animatePressed(false)
                when (swipeAction(deltaX, deltaY)) {
                    WindowAction.Close -> animateClose()
                    WindowAction.Fullscreen -> animateFullscreen()
                    else -> {
                        animateBackToIdle()
                        if (abs(deltaX) < touchSlop && abs(deltaY) < touchSlop) v.performClick()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                animatePressed(false)
                animateBackToIdle()
            }
        }
        return true
    }

    private fun swipeAction(deltaX: Float, deltaY: Float): WindowAction? = when {
        abs(deltaY) <= abs(deltaX) -> null
        deltaY < -swipeThreshold -> WindowAction.Close
        deltaY > swipeThreshold && !window.isSidebarAllApps() -> WindowAction.Fullscreen
        else -> null
    }

    private fun updateAction(action: WindowAction?) {
        if (action == activeAction) return
        activeAction = action
        if (action != null) pillView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        window.showActionIcon(action)
    }

    private fun updateInteractiveScale(deltaY: Float) {
        val layout = window.freeformLayout
        val scaleDistance = max(layout.height, dp(180)).toFloat()
        val scale = max(0.01f, 1f + deltaY / scaleDistance)
        updateWindowHostBounds(scale)

        layout.pivotX = layout.width / 2f
        layout.pivotY = layout.height.toFloat()
        layout.scaleX = scale
        layout.scaleY = scale
        layout.translationY = if (scale < 1f) deltaY * 0.12f else 0f
        layout.alpha = scale.coerceAtMost(1f)
    }

    private fun updateWindowHostBounds(scale: Float) {
        val layout = window.freeformLayout
        val expandedScale = max(scale, 1f)
        val width = ceil(layout.width * expandedScale).roundToInt()
        val height = ceil(layout.height * expandedScale).roundToInt()
        if (window.windowParams.width == width && window.windowParams.height == height) return
        window.windowParams.width = width
        window.windowParams.height = height
        window.updateWindowLayout()
    }

    private fun resetWindowHostBounds() {
        window.windowParams.width = ViewGroup.LayoutParams.WRAP_CONTENT
        window.windowParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        window.updateWindowLayout()
    }

    private fun animateClose() {
        val layout = window.freeformLayout
        updateAction(WindowAction.Close)
        layout.animate()
            .translationYBy(-dp(24).toFloat())
            .alpha(0f)
            .scaleX(0.01f)
            .scaleY(0.01f)
            .setDuration(120L)
            .withEndAction {
                resetWindowHostBounds()
                window.close()
            }
            .start()
    }

    private fun animateFullscreen() {
        val layout = window.freeformLayout
        updateAction(WindowAction.Fullscreen)
        val targetScale = max(layout.scaleX, 1.12f)
        updateWindowHostBounds(targetScale)
        layout.animate()
            .alpha(1f)
            .scaleX(targetScale)
            .scaleY(targetScale)
            .setDuration(90L)
            .withEndAction {
                window.enterFullscreen()
                animateBackToIdle()
            }
            .start()
    }

    private fun animateBackToIdle() {
        val layout = window.freeformLayout
        updateAction(null)
        layout.animate()
            .translationY(0f)
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .withEndAction { resetWindowHostBounds() }
            .start()
    }

    private fun animatePressed(pressed: Boolean) {
        pillView.animate()
            .alpha(if (pressed) 1f else 0.8f)
            .scaleX(if (pressed) 1.15f else 1f)
            .setDuration(120L)
            .start()
    }

    private fun dp(value: Int): Int =
        (value * pillView.resources.displayMetrics.density).roundToInt()
}

class ScaleTouchListener(
    private val window: FreeformWindow,
    private val isRight: Boolean = true
) : View.OnTouchListener {
    private var startX = 0.0f
    private var startY = 0.0f
    private var resizePointerId = MotionEvent.INVALID_POINTER_ID
    private var startWidth = 0
    private var startHeight = 0
    private var startLayoutWidth = 0
    private var startLayoutHeight = 0
    private var startWindowX = 0
    private var startWindowY = 0
    private var isPinTriggered = false

    companion object {
        private const val PIN_THRESHOLD_DP = 160
        private const val MIN_WINDOW_SIZE_DP = 110
    }

    private fun dp(value: Int): Int =
        (value * window.context.resources.displayMetrics.density).roundToInt()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                window.bringToFront()
                startX = event.rawX
                startY = event.rawY
                resizePointerId = event.getPointerId(0)
                startWidth = window.freeformLayout.layoutParams.width
                startHeight = window.freeformLayout.layoutParams.height
                startLayoutWidth = window.freeformLayout.width.takeIf { it > 0 } ?: startWidth
                startLayoutHeight = window.freeformLayout.height.takeIf { it > 0 } ?: startHeight
                startWindowX = window.windowParams.x
                startWindowY = window.windowParams.y
                isPinTriggered = false
                window.beginResize()
            }
            MotionEvent.ACTION_MOVE -> {
                val pointerIndex = event.findPointerIndex(resizePointerId)
                if (pointerIndex == -1) return true
                val rawX = event.getRawX(pointerIndex)
                val xDelta = if (isRight) rawX - startX else startX - rawX
                val yDelta = event.getRawY(pointerIndex) - startY
                val allowPin = !window.isSidebarAllApps()
                val pinThresholdWidth = max(dp(PIN_THRESHOLD_DP), window.freeformConfig.hangUpWidth)
                val pinThresholdHeight = max(dp(PIN_THRESHOLD_DP), window.freeformConfig.hangUpHeight)
                val rawWidth = startWidth + xDelta
                val rawHeight = startHeight + yDelta
                val requestedWidth = if (allowPin && rawWidth < pinThresholdWidth) {
                    pinThresholdWidth - (pinThresholdWidth - rawWidth) * 0.3f
                } else {
                    rawWidth
                }
                val requestedHeight = if (allowPin && rawHeight < pinThresholdHeight) {
                    pinThresholdHeight - (pinThresholdHeight - rawHeight) * 0.3f
                } else {
                    rawHeight
                }
                val minWidthOverride =
                    if (allowPin) dp(MIN_WINDOW_SIZE_DP).coerceAtMost(pinThresholdWidth) else null
                val minHeightOverride =
                    if (allowPin) dp(MIN_WINDOW_SIZE_DP).coerceAtMost(pinThresholdHeight) else null
                val (appliedWidth, appliedHeight) = window.resizeFreeformTo(
                    requestedWidth,
                    requestedHeight,
                    isRight,
                    startWidth,
                    startHeight,
                    startLayoutWidth,
                    startLayoutHeight,
                    startWindowX,
                    startWindowY,
                    minWidthOverride,
                    minHeightOverride,
                )
                val shouldTriggerPin = allowPin &&
                    (appliedWidth <= pinThresholdWidth || appliedHeight <= pinThresholdHeight)
                if (shouldTriggerPin != isPinTriggered) {
                    isPinTriggered = shouldTriggerPin
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    window.showActionIcon(if (isPinTriggered) WindowAction.Pin else null)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == resizePointerId) {
                    resizePointerId = MotionEvent.INVALID_POINTER_ID
                    if (isPinTriggered) {
                        isPinTriggered = false
                        window.showActionIcon(null)
                        window.cancelResize(startWidth, startHeight, startWindowX, startWindowY)
                        window.postOnHandler { handleHangUp() }
                    } else {
                        window.finishResize()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (resizePointerId != MotionEvent.INVALID_POINTER_ID) {
                    resizePointerId = MotionEvent.INVALID_POINTER_ID
                    isPinTriggered = false
                    window.showActionIcon(null)
                    window.cancelResize(startWidth, startHeight, startWindowX, startWindowY)
                }
            }
        }
        return true
    }
}

class MinimizedIconTouchListener(private val window: FreeformWindow) : View.OnTouchListener {
    private var startRawY = 0f
    private var startWindowY = 0
    private var hasMoved = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                window.bringToFront()
                startRawY = event.rawY
                startWindowY = window.windowParams.y
                hasMoved = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = event.rawY - startRawY
                if (abs(dy) > ViewConfiguration.get(v.context).scaledTouchSlop) {
                    hasMoved = true
                }
                val iconSizePx = window.windowParams.height
                val displayHeight = window.getFreeformDisplayHeight()
                val maxY = displayHeight / 2 - iconSizePx / 2
                val minY = -(displayHeight / 2 - iconSizePx / 2)
                window.windowParams.apply {
                    y = (startWindowY + dy).roundToInt().coerceIn(minY, maxY)
                }
                window.updateWindowLayout()
            }
            MotionEvent.ACTION_UP -> {
                if (!hasMoved) {
                    window.postOnHandler { handleHangUp() }
                }
            }
        }
        return true
    }
}
