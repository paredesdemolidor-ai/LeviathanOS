package com.leviathan.os

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PointF

/** Ajustes e calibrações salvos no aparelho. Cada vara (ou skin) tem o seu perfil. */
object Prefs {
    private lateinit var store: SharedPreferences

    private val knownRods = listOf(
        "Arctic Rod", "Black Fairy", "Carbon Rod", "Celestial Rod", "Chasm-Stalker", "Chrysalis Rod",
        "Cusk Purger", "Dead Man's Rod", "Dreambreaker", "Ethereal Prism Rod", "Fabulous Rod",
        "Great Dreamer Rod", "Great Rod of Oscar", "Halibut Harpoon", "Heaven's Rod", "Kings Rod",
        "Kraken Rod", "Lemonade Serenade", "Lucky Rod", "Lullaby", "Masterline Rod", "Midas Rod",
        "MiguRod", "Nevermoor", "No-Life Rod", "Noiseform", "Olympian Godbreaker", "Oppressor",
        "Pinion's Aria", "Remembrance", "Requiem", "Rod of the Depths", "Rod of the Singularity",
        "Ruinous Oath", "Seraphic Rod", "SOULREAPER", "Steady Rod", "Stellarwave Melody",
        "Sunken Rod", "Terrotrapper", "Titanium Rod", "Toxic Spire Rod", "Trident Rod",
        "Tryhard Rod", "Verdant Oath", "Wingripper", "Wisdom Rod"
    )

    fun init(context: Context) {
        store = context.getSharedPreferences("leviathan", Context.MODE_PRIVATE)
        BotConfig.perfectCatch = flag("perfect", true)
        BotConfig.dodgeBoss = flag("dodge", false)
    }

    fun flag(key: String, default: Boolean = true) = store.getBoolean(key, default)
    fun setFlag(key: String, value: Boolean) = store.edit().putBoolean(key, value).apply()

    val rods: List<String>
        get() = (knownRods + store.getStringSet("custom", emptySet()).orEmpty()).distinct()
            .sortedBy { it.lowercase() }

    fun addRod(name: String) {
        val custom = store.getStringSet("custom", emptySet()).orEmpty() + name
        store.edit().putStringSet("custom", custom).apply()
        rod = name
    }

    var rod: String
        get() = store.getString("rod", "Lullaby") ?: "Lullaby"
        set(value) = store.edit().putString("rod", value).apply()

    val barColor get() = store.getInt("bar:$rod", Color.WHITE)
    val fishColor
        get() = store.getInt(
            "fish:$rod", Color.rgb(BotConfig.FISH_R, BotConfig.FISH_G, BotConfig.FISH_B)
        )
    val barY get() = store.getFloat("barY:$rod", -1f)
    fun isCalibrated(name: String) = store.contains("bar:$name")

    fun saveBar(bar: Int, fish: Int, y: Float) {
        store.edit().putInt("bar:$rod", bar).putInt("fish:$rod", fish).putFloat("barY:$rod", y).apply()
    }

    fun point(key: String, x: Float, y: Float) =
        PointF(store.getFloat("$key.x", x), store.getFloat("$key.y", y))

    val camera get() = point("camera", BotConfig.CAMERA_X, BotConfig.CAMERA_Y)
    val menu get() = point("menu", 0.919f, 0.0875f)
    val cast get() = point("cast", 0.822f, 0.703f)
    val hudColor get() = store.getInt("hudColor", 0)
    val hud get() = point("hud", 0.94f, 0.917f)

    fun resetButtons() {
        val edit = store.edit().remove("hudColor")
        listOf("camera", "menu", "cast", "hud").forEach { edit.remove("$it.x").remove("$it.y") }
        edit.apply()
    }

    fun saveButtons(camera: PointF, menu: PointF, cast: PointF, hud: PointF, color: Int) {
        val edit = store.edit().putInt("hudColor", color)
        listOf("camera" to camera, "menu" to menu, "cast" to cast, "hud" to hud).forEach { (k, p) ->
            edit.putFloat("$k.x", p.x).putFloat("$k.y", p.y)
        }
        edit.apply()
    }
}
