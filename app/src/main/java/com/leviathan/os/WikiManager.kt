package com.leviathan.os

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class WikiManager(context: Context) {

    private val db = JSONObject(
        context.assets.open("fisch_database.json").bufferedReader().use { it.readText() }
    )

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

    private val rods = db.getJSONArray("varas").objects()
    private val enchants = db.getJSONArray("encantamentos").objects()
    private val fish = db.getJSONArray("bestiario").objects()

    val rodCount get() = rods.size
    val enchantCount get() = enchants.size
    fun rodName(i: Int): String = rods[i].getString("nome")
    fun enchantName(i: Int): String = enchants[i].getString("nome")

    private fun value(o: JSONObject, key: String, suffix: String = "") =
        if (o.isNull(key)) "?" else "${o.get(key)}$suffix"

    fun listRods(filter: String): String = rods
        .filter { rod ->
            val tags = rod.getJSONArray("filtros")
            (0 until tags.length()).any { tags.getString(it) == filter }
        }
        .joinToString("\n\n") { r ->
            "${r.getString("nome")}\n" +
                "Lure ${value(r, "lure", "%")} · Sorte ${value(r, "sorte", "%")} · " +
                "Ctrl ${value(r, "controle")} · Res ${value(r, "resiliencia", "%")}\n" +
                r.getString("obter") +
                r.getString("nota").let { if (it.isEmpty()) "" else "\n$it" }
        }

    /** Estimativa: soma os bônus do encantamento aos status base da vara. */
    fun simulate(rodIndex: Int, enchantIndex: Int): String {
        val r = rods[rodIndex]
        val e = enchants[enchantIndex]
        fun total(key: String, suffix: String): String {
            if (r.isNull(key)) return "? (+${e.getDouble(key)})"
            return "%.2f%s".format(r.getDouble(key) + e.getDouble(key), suffix)
        }
        return "Lure: ${total("lure", "%")}\n" +
            "Sorte: ${total("sorte", "%")}\n" +
            "Controle: ${total("controle", "")}\n" +
            "Resiliência: ${total("resiliencia", "%")}\n" +
            "Bônus de progresso: +${e.getInt("progresso")}%\n" +
            "XP do encantamento: x${e.getDouble("xp")}\n" +
            "Peso extra: +${e.getInt("peso")}%\n" +
            e.getString("nota")
    }

    fun options(key: String): List<String> =
        listOf(ALL) + fish.map { it.getString(key) }.filter { it != "Qualquer" }
            .flatMap { if (key == "local") listOf(it) else it.split("/") }.distinct().sorted()

    /** Um peixe marcado como "Qualquer" aparece em todos os filtros daquele campo. */
    fun bestiary(filters: Map<String, String>): String = fish
        .filter { f ->
            filters.all { (key, wanted) ->
                val has = f.getString(key)
                wanted == ALL || has == "Qualquer" || wanted in has.split("/")
            }
        }
        .joinToString("\n\n") { f ->
            "${f.getString("nome")} — ${f.getString("local")}\n" +
                "Hora: ${f.getString("hora")} · Clima: ${f.getString("clima")}\n" +
                "Isca: ${f.getString("isca")} · Estação: ${f.getString("estacao")}"
        }
        .ifEmpty { "Nenhum peixe com esses filtros." }

    companion object {
        const val ALL = "Todos"
    }
}
