package com.leviathan.os

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class ScreenVisionEngine(
    private val context: Context,
    private val projection: MediaProjection,
    private val onStopped: () -> Unit
) {
    private class Frame(image: Image) {
        val width = image.width
        val height = image.height
        private val buffer = image.planes[0].buffer
        private val row = image.planes[0].rowStride
        private val pixel = image.planes[0].pixelStride
        fun r(x: Int, y: Int) = buffer.get(y * row + x * pixel).toInt() and 255
        fun g(x: Int, y: Int) = buffer.get(y * row + x * pixel + 1).toInt() and 255
        fun b(x: Int, y: Int) = buffer.get(y * row + x * pixel + 2).toInt() and 255
        fun near(x: Int, y: Int, color: Int, tolerance: Int) =
            abs(r(x, y) - Color.red(color)) <= tolerance &&
                abs(g(x, y) - Color.green(color)) <= tolerance &&
                abs(b(x, y) - Color.blue(color)) <= tolerance
        fun white(x: Int, y: Int) = r(x, y) > 222 && g(x, y) > 222 && b(x, y) > 222
    }

    private class Bar(val center: Float, val width: Float, val y: Int)

    private val thread = HandlerThread("fisch-vision").apply { start() }
    private val handler = Handler(thread.looper)
    private lateinit var display: VirtualDisplay
    private lateinit var reader: ImageReader
    private var screenW = 0
    private var screenH = 0
    private var running = false
    private var stopped = false

    private var hudStep = 0
    private var hudTries = 0
    private var hudAt = 0L
    private var castAt = 0L
    private var wasReeling = false
    private var holdChangedAt = 0L
    private var lastShake: Pair<Int, Int>? = null
    private var shakeAt = 0L
    private var reelSeenAt = 0L
    private var previousBar = 0f
    private var previousFish = 0f
    private var previousAt = 0L
    private var holding = false
    private var previousSaturated = BooleanArray(0)

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stop()
            onStopped()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            resizeIfRotated()
            reader.acquireLatestImage()?.use { image ->
                BotConfig.snapshot?.let { deliver ->
                    BotConfig.snapshot = null
                    val bitmap = copy(image)
                    Handler(Looper.getMainLooper()).post { deliver(bitmap) }
                }
                process(Frame(image))
            }
            val reeling = SystemClock.uptimeMillis() - reelSeenAt < 500
            val delay = if (reeling) (if (BotConfig.perfectCatch) 30L else 60L) else 120L
            handler.postDelayed(this, delay)
        }
    }

    private fun copy(image: Image): Bitmap {
        val plane = image.planes[0]
        val padded = Bitmap.createBitmap(
            plane.rowStride / plane.pixelStride, image.height, Bitmap.Config.ARGB_8888
        )
        plane.buffer.rewind()
        padded.copyPixelsFromBuffer(plane.buffer)
        plane.buffer.rewind()
        return Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
    }

    private fun metrics() = DisplayMetrics().also {
        @Suppress("DEPRECATION")
        context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
    }

    private fun newReader(): ImageReader {
        val scale = 640f / max(screenW, screenH)
        return ImageReader.newInstance(
            (screenW * scale).toInt(), (screenH * scale).toInt(), PixelFormat.RGBA_8888, 2
        )
    }

    fun start() {
        val m = metrics()
        screenW = m.widthPixels
        screenH = m.heightPixels
        reader = newReader()
        // O Android 14 exige o callback antes de criar o VirtualDisplay
        projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
        display = checkNotNull(
            projection.createVirtualDisplay(
                "leviathan", reader.width, reader.height, m.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, null
            )
        )
        running = true
        castAt = SystemClock.uptimeMillis() + 2500
        handler.post(tick)
    }

    fun stop() {
        if (stopped) return
        stopped = true
        running = false
        handler.removeCallbacksAndMessages(null)
        FischAccessibilityService.instance?.hold(false, 0f, 0f)
        // Libera os recursos na própria thread, depois do quadro em andamento
        handler.post {
            projection.unregisterCallback(projectionCallback)
            if (::display.isInitialized) display.release()
            if (::reader.isInitialized) reader.close()
            projection.stop()
            thread.quitSafely()
        }
        BotConfig.status = "Parado"
    }

    private fun resizeIfRotated() {
        val m = metrics()
        if (m.widthPixels == screenW && m.heightPixels == screenH) return
        screenW = m.widthPixels
        screenH = m.heightPixels
        val next = newReader()
        display.surface = null
        display.resize(next.width, next.height, m.densityDpi)
        display.surface = next.surface
        reader.close()
        reader = next
    }

    private fun release() {
        if (holding) FischAccessibilityService.instance?.hold(false, 0f, 0f)
        holding = false
    }

    private fun process(frame: Frame) {
        val touch = FischAccessibilityService.instance
        if (touch == null || !touch.isRobloxInFront || BotConfig.paused || screenW < screenH) {
            release()
            BotConfig.status = when {
                touch == null -> "Ative a acessibilidade"
                BotConfig.paused -> "Pausado: minimize o painel"
                else -> "Aguardando o Roblox em paisagem"
            }
            return
        }
        val now = SystemClock.uptimeMillis()
        val bar = findBar(frame)
        val fish = bar?.let { findFish(frame, it.y) }
        if (bar != null && fish != null && Prefs.flag("reel")) {
            reel(frame, touch, bar, fish, now)
            return
        }
        if (now - reelSeenAt < 700) return
        release()
        if (wasReeling) {
            wasReeling = false
            hudTries = 0
            castAt = now + 3000
        }
        if (now - reelSeenAt < 1500) return
        if (handleHud(frame, touch, now)) return
        if (Prefs.flag("cast") && now >= castAt) {
            // Botão da vara: segurar e soltar lança a linha
            touch.press(screenW * Prefs.cast.x, screenH * Prefs.cast.y, 700L)
            castAt = now + 35_000
            shakeAt = now + 1500
            return
        }
        BotConfig.status = "Procurando Agitar"
        if (!Prefs.flag("shake") || now < shakeAt + 350) return
        val found = findShake(frame)
        val last = lastShake
        lastShake = found
        // Só toca se o alvo aparecer em dois quadros no mesmo lugar
        if (found != null && last != null &&
            abs(found.first - last.first) < 7 && abs(found.second - last.second) < 7
        ) {
            touch.tap(
                found.first * screenW / frame.width.toFloat(),
                found.second * screenH / frame.height.toFloat()
            )
            shakeAt = now
            castAt = now + 35_000
            lastShake = null
        }
    }

    /** Procura um anel/texto branco, quase quadrado. Retângulos cheios são descartados. */
    private fun findShake(frame: Frame): Pair<Int, Int>? {
        val area = BotConfig.SHAKE_AREA
        val x0 = (frame.width * area[0]).toInt()
        val y0 = (frame.height * area[1]).toInt()
        val w = (frame.width * area[2]).toInt() - x0
        val h = (frame.height * area[3]).toInt() - y0
        val mask = BooleanArray(w * h) { frame.white(x0 + it % w, y0 + it / w) }
        val stack = IntArray(w * h)
        val minSide = frame.height * 0.08f
        val maxSide = frame.height * 0.35f

        for (start in mask.indices) {
            if (!mask[start]) continue
            var size = 0
            var count = 0
            var left = w
            var right = 0
            var top = h
            var bottom = 0
            mask[start] = false
            stack[size++] = start
            while (size > 0) {
                val index = stack[--size]
                val x = index % w
                val y = index / w
                count++
                left = min(left, x)
                right = max(right, x)
                top = min(top, y)
                bottom = max(bottom, y)
                for (ny in max(0, y - 1)..min(h - 1, y + 1)) {
                    for (nx in max(0, x - 1)..min(w - 1, x + 1)) {
                        val n = ny * w + nx
                        if (mask[n]) {
                            mask[n] = false
                            stack[size++] = n
                        }
                    }
                }
            }
            val bw = right - left + 1
            val bh = bottom - top + 1
            val square = bw.toFloat() / bh in 0.75f..1.33f
            if (square && bw >= minSide && bw <= maxSide && count < bw * bh * 0.6f &&
                darkShare(frame, x0 + left, y0 + top, bw, bh) > 0.45f
            ) {
                return Pair(x0 + (left + right) / 2, y0 + (top + bottom) / 2)
            }
        }
        return null
    }

    /** O botão Agitar é escuro por dentro; brilhos da vara sobre o cenário não são. */
    private fun darkShare(frame: Frame, left: Int, top: Int, width: Int, height: Int): Float {
        var dark = 0
        for (y in top until top + height) {
            for (x in left until left + width) {
                if (frame.r(x, y) < 75 && frame.g(x, y) < 75 && frame.b(x, y) < 75) dark++
            }
        }
        return dark.toFloat() / (width * height)
    }

    /** O dinheiro em amarelo no canto inferior direito indica que o HUD está visível. */
    private fun hudVisible(frame: Frame): Boolean {
        val point = Prefs.hud
        val color = Prefs.hudColor
        val cx = (frame.width * point.x).toInt()
        val cy = (frame.height * point.y).toInt()
        var hits = 0
        for (y in max(0, cy - 6)..min(frame.height - 1, cy + 6)) {
            for (x in max(0, cx - 30)..min(frame.width - 1, cx + 30)) {
                val match = if (color != 0) frame.near(x, y, color, 40)
                else frame.r(x, y) > 200 && frame.g(x, y) > 165 && frame.b(x, y) < 140
                if (match) hits++
            }
        }
        return hits > 8
    }

    /** Abre o menu recolhido, toca na câmera e fecha o menu. */
    private fun handleHud(frame: Frame, touch: FischAccessibilityService, now: Long): Boolean {
        if (now < hudAt) return true
        when (hudStep) {
            0 -> {
                if (!Prefs.flag("hud") || hudTries >= 2 || !hudVisible(frame)) return false
                touch.tap(screenW * Prefs.menu.x, screenH * Prefs.menu.y)
                hudTries++
                hudStep = 1
            }
            1 -> {
                touch.tap(screenW * Prefs.camera.x, screenH * Prefs.camera.y)
                hudStep = 2
            }
            else -> {
                touch.tap(screenW * Prefs.menu.x, screenH * Prefs.menu.y)
                hudStep = 0
            }
        }
        hudAt = now + 900
        return true
    }

    /** Linhas e colunas onde a barra é procurada; a calibração estreita a faixa. */
    private fun reelRows(frame: Frame): IntRange {
        val y = Prefs.barY
        val area = BotConfig.REEL_AREA
        val top = if (y < 0f) area[1] else y - 0.03f
        val bottom = if (y < 0f) area[3] else y + 0.03f
        return (frame.height * top).toInt().coerceAtLeast(0) until
            (frame.height * bottom).toInt().coerceAtMost(frame.height)
    }

    private fun findBar(frame: Frame): Bar? {
        val x0 = (frame.width * 0.2f).toInt()
        val x1 = (frame.width * 0.8f).toInt()
        val color = Prefs.barColor
        var best: Bar? = null
        for (y in reelRows(frame)) {
            var start = -1
            var end = -1
            for (x in x0..x1) {
                if (x < x1 && frame.near(x, y, color, 34)) {
                    if (start < 0) start = x
                    end = x
                }
                // Lacunas pequenas são o marcador do peixe sobre a barra
                if (start >= 0 && (x == x1 || x - end > 8)) {
                    val width = (end - start + 1).toFloat()
                    if (width > frame.width * 0.04f && width < frame.width * 0.45f &&
                        width > (best?.width ?: 0f)
                    ) best = Bar((start + end) / 2f, width, y)
                    start = -1
                }
            }
        }
        return best
    }

    private fun findFish(frame: Frame, barY: Int): Float? {
        val color = Prefs.fishColor
        var sum = 0L
        var count = 0
        val rows = max(0, barY - 4)..min(frame.height - 1, barY + 4)
        for (x in (frame.width * 0.2f).toInt() until (frame.width * 0.8f).toInt()) {
            var hits = 0
            for (y in rows) if (frame.near(x, y, color, BotConfig.FISH_TOLERANCE)) hits++
            if (hits >= 5) {
                sum += x
                count++
            }
        }
        // Muitas colunas indicam cenário, não o marcador
        return if (count in 1..(frame.width / 30)) sum.toFloat() / count else null
    }

    private fun reel(frame: Frame, touch: FischAccessibilityService, bar: Bar, fish: Float, now: Long) {
        val fresh = now - reelSeenAt > 500
        reelSeenAt = now
        wasReeling = true
        val dt = if (fresh) 0f else (now - previousAt) / 1000f
        val barSpeed = if (dt > 0f) (bar.center - previousBar) / dt else 0f
        val fishSpeed = if (dt > 0f) (fish - previousFish) / dt else 0f
        previousBar = bar.center
        previousFish = fish
        previousAt = now

        val lead = if (BotConfig.perfectCatch) 0.12f else 0.07f
        var target = fish + fishSpeed * lead * 0.5f
        if (BotConfig.dodgeBoss) target = avoid(frame, target, bar.width / 2f)
        val error = target - (bar.center + barSpeed * lead)

        // Zona morta e tempo mínimo evitam que o toque fique piscando
        val dead = max(2f, bar.width * 0.08f)
        val wanted = if (error > dead) true else if (error < -dead) false else holding
        if (wanted != holding && now - holdChangedAt >= 80) {
            holding = wanted
            holdChangedAt = now
        }
        touch.hold(holding, screenW * Prefs.cast.x, screenH * Prefs.cast.y)
        BotConfig.status = "Pescando"
    }

    /** Ataques: pixels muito coloridos que acabaram de mudar perto da barra. */
    private fun avoid(frame: Frame, target: Float, half: Float): Float {
        val area = BotConfig.REEL_AREA
        val x0 = (frame.width * area[0]).toInt()
        val x1 = (frame.width * area[2]).toInt()
        val y0 = (frame.height * BotConfig.HAZARD_TOP).toInt()
        val y1 = (frame.height * area[3]).toInt()
        val w = x1 - x0
        val current = BooleanArray(w * (y1 - y0))
        val comparable = previousSaturated.size == current.size
        val columns = IntArray(w)
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val r = frame.r(x, y)
                val g = frame.g(x, y)
                val b = frame.b(x, y)
                val high = max(r, max(g, b))
                if (high > 170 && high - min(r, min(g, b)) > 110) {
                    val i = (y - y0) * w + (x - x0)
                    current[i] = true
                    if (comparable && !previousSaturated[i]) columns[x - x0]++
                }
            }
        }
        previousSaturated = current
        val danger = columns.indices.filter { columns[it] > 3 }.map { it + x0 }
        if (danger.none { abs(it - target) <= half + 4 }) return target
        // Candidatos: logo à esquerda ou à direita de um perigo, onde a barra caiba livre
        return danger.flatMap { listOf(it - half - 5, it + half + 5) }
            .filter { c -> c - half >= x0 && c + half <= x1 && danger.none { abs(it - c) <= half + 4 } }
            .minByOrNull { abs(it - target) } ?: target
    }
}
