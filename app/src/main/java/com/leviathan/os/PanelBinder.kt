package com.leviathan.os

import android.view.View
import android.widget.Button
import android.widget.TextView

/** Liga as abas Wiki e Lullaby. Usa botões cíclicos: a janela não recebe teclado. */
object PanelBinder {
    private var rod = 0
    private var enchant = 0

    private fun View.button(id: Int) = findViewById<Button>(id)
    private fun View.text(id: Int) = findViewById<TextView>(id)

    fun bindWiki(view: View) {
        val wiki = WikiManager(view.context)
        val list = view.text(R.id.txtRods)
        mapOf(R.id.fMoney to "Money", R.id.fXp to "XP", R.id.fBoss to "Boss", R.id.fAfk to "AFK")
            .forEach { (id, filter) ->
                view.button(id).setOnClickListener { list.text = wiki.listRods(filter) }
            }
        list.text = wiki.listRods("Money")

        fun simulate() {
            view.button(R.id.btnRod).text = "Vara: ${wiki.rodName(rod)}"
            view.button(R.id.btnEnchant).text = "Encanto: ${wiki.enchantName(enchant)}"
            view.text(R.id.txtSim).text = wiki.simulate(rod, enchant)
        }
        view.button(R.id.btnRod).setOnClickListener { rod = (rod + 1) % wiki.rodCount; simulate() }
        view.button(R.id.btnEnchant).setOnClickListener {
            enchant = (enchant + 1) % wiki.enchantCount
            simulate()
        }
        simulate()

        val filters = mutableMapOf<String, String>()
        listOf(
            Triple(R.id.bLocal, "local", "Local"), Triple(R.id.bHora, "hora", "Hora"),
            Triple(R.id.bClima, "clima", "Clima"), Triple(R.id.bIsca, "isca", "Isca")
        ).forEach { (id, key, label) ->
            val options = wiki.options(key)
            var index = 0
            fun apply() {
                filters[key] = options[index]
                view.button(id).text = "$label: ${options[index]}"
                view.text(R.id.txtFish).text = wiki.bestiary(filters)
            }
            view.button(id).setOnClickListener { index = (index + 1) % options.size; apply() }
            apply()
        }
    }
}
