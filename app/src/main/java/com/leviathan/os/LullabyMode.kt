package com.leviathan.os

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Alterna o modo da Lullaby e conta 3 minutos. Não lê os buffs na tela. */
object LullabyMode {
    private const val DURATION = 180_000L
    private const val INTERVAL = 8_000L

    private val handler = Handler(Looper.getMainLooper())
    private var endAt = 0L
    private var nextSwitch = 0L
    var running = false
        private set

    // Posição do botão de modo, em frações da tela; -1 = ainda não marcada
    var buttonX = -1f
    var buttonY = -1f
    var screenWidth = 0
    var screenHeight = 0
    var onFinished: (() -> Unit)? = null

    val remaining: String
        get() {
            val s = if (running) maxOf(0L, endAt - SystemClock.uptimeMillis()) / 1000 else DURATION / 1000
            return "%d:%02d".format(s / 60, s % 60)
        }

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            if (now >= endAt) {
                stop()
                onFinished?.invoke()
                return
            }
            // Só troca fora da pescaria, para não interromper o toque contínuo
            if (now >= nextSwitch && !BotConfig.paused && BotConfig.status != "Pescando") {
                FischAccessibilityService.instance?.tap(buttonX * screenWidth, buttonY * screenHeight)
                nextSwitch = now + INTERVAL
            }
            handler.postDelayed(this, 1000L)
        }
    }

    fun start() {
        stop()
        running = true
        endAt = SystemClock.uptimeMillis() + DURATION
        nextSwitch = SystemClock.uptimeMillis() + 2000
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
    }
}
