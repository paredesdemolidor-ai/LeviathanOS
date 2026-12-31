package com.leviathan.os

/** Ajustes de calibração. Posições são frações da tela em modo paisagem. */
object BotConfig {
    const val ROBLOX = "com.roblox.client"

    const val CAMERA_X = 0.955f
    const val CAMERA_Y = 0.07f

    // Área onde o botão Agitar é procurado; as bordas com menus ficam de fora
    val SHAKE_AREA = floatArrayOf(0.15f, 0.12f, 0.85f, 0.76f) // esquerda, topo, direita, base
    val REEL_AREA = floatArrayOf(0.25f, 0.76f, 0.75f, 0.93f)
    const val HAZARD_TOP = 0.62f

    // Cor do marcador do peixe (RGB) e tolerância por canal
    const val FISH_R = 67
    const val FISH_G = 75
    const val FISH_B = 91
    const val FISH_TOLERANCE = 28

    @Volatile var perfectCatch = true
    @Volatile var dodgeBoss = false
    @Volatile var paused = false
    @Volatile var status = "Parado"
    @Volatile var snapshot: ((android.graphics.Bitmap) -> Unit)? = null
}
