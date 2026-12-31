package com.leviathan.os

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityWindowInfo
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

class FischAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: FischAccessibilityService? = null
            private set
    }

    private var checkedAt = 0L
    private var visible = false
    private val main = Handler(Looper.getMainLooper())
    private var stroke: GestureDescription.StrokeDescription? = null
    private var wantHold = false
    private var holdX = 0f
    private var holdY = 0f
    private var endX = 0f

    /** Roblox visível, mesmo com outra janela flutuando por cima (cache de 500 ms). */
    val isRobloxInFront: Boolean
        @Synchronized get() {
            val now = SystemClock.uptimeMillis()
            if (now - checkedAt > 500) {
                checkedAt = now
                visible = windows.any {
                    it.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                        it.root?.packageName == BotConfig.ROBLOX
                }
            }
            return visible
        }

    /** Impede que um toque caia no YouTube ou em outro app flutuante. */
    private fun isRobloxAt(x: Float, y: Float): Boolean {
        val bounds = Rect()
        val top = windows.firstOrNull {
            it.getBoundsInScreen(bounds)
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && bounds.contains(x.toInt(), y.toInt())
        }
        return top?.root?.packageName == BotConfig.ROBLOX
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        checkedAt = 0L
        if (!isRobloxInFront) hold(false, 0f, 0f)
    }

    fun tap(x: Float, y: Float) = press(x, y, 40L)

    fun press(x: Float, y: Float, millis: Long) {
        main.post {
            if (stroke != null || !isRobloxAt(x, y)) return@post
            val path = Path().apply { moveTo(x, y) }
            send(GestureDescription.StrokeDescription(path, 0L, millis), null)
        }
    }

    /** Mantém ou solta um toque contínuo (usado na barra de pesca). */
    fun hold(active: Boolean, x: Float, y: Float) {
        main.post {
            wantHold = active && isRobloxAt(x, y)
            if (wantHold && stroke == null) {
                holdX = x
                holdY = y
                endX = x + 1f
                val path = Path().apply { moveTo(holdX, holdY); lineTo(endX, holdY) }
                val first = GestureDescription.StrokeDescription(path, 0L, 50L, true)
                stroke = first
                send(first, callback)
            }
        }
    }

    private val callback = object : GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription?) {
            val previous = stroke ?: return
            if (!previous.willContinue()) {
                stroke = null
                if (wantHold) hold(true, holdX, holdY)
                return
            }
            val from = endX
            endX = if (from > holdX) holdX else holdX + 1f
            val path = Path().apply { moveTo(from, holdY); lineTo(endX, holdY) }
            val next = previous.continueStroke(path, 0L, if (wantHold) 50L else 1L, wantHold)
            stroke = next
            send(next, this)
        }

        override fun onCancelled(gestureDescription: GestureDescription?) {
            stroke = null
        }
    }

    private fun send(value: GestureDescription.StrokeDescription, result: GestureResultCallback?) {
        val gesture = GestureDescription.Builder().addStroke(value).build()
        if (!dispatchGesture(gesture, result, main)) stroke = null
    }

    override fun onInterrupt() {
        hold(false, 0f, 0f)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }
}
