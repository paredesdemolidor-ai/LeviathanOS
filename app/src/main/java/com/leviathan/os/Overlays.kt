package com.leviathan.os

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*

/** Telas do painel flutuante, montadas com Views simples. */
object Overlays {
    private const val TEXT = "#F2EBD3"
    private const val ACCENT = "#5FD4C4"

    private fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun Context.box(color: String, radius: Int = 16) = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), Color.parseColor("#665FD4C4"))
    }

    private fun Context.label(value: String, size: Float = 14f) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.parseColor(TEXT))
        setPadding(dp(10), dp(8), dp(10), dp(8))
    }

    private fun Context.button(value: String, click: () -> Unit) = label(value, 13f).apply {
        gravity = Gravity.CENTER
        background = box("#33FFFFFF", 14)
        minHeight = dp(44)
        setOnClickListener { click() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
    }

    private fun Context.column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = box("#F20A1A2B", 20)
        setPadding(dp(10), dp(8), dp(10), dp(10))
    }

    fun menu(
        context: Context, running: Boolean, onFarm: () -> Unit, onRod: () -> Unit,
        onSettings: () -> Unit, onMore: () -> Unit, onClose: () -> Unit
    ): View = context.column().apply {
        addView(context.button(if (running) "■ Parar" else "▶ Iniciar", onFarm))
        addView(context.button("Vara", onRod))
        addView(context.button("Ajustes", onSettings))
        addView(context.button("Mais", onMore))
        addView(context.button("✕", onClose))
    }

    private fun Context.screen(title: String, onClose: () -> Unit, content: LinearLayout.() -> Unit) =
        column().apply {
            addView(label(title, 18f))
            addView(button("Voltar", onClose))
            content()
        }

    fun rods(context: Context, onCalibrate: () -> Unit, onClose: () -> Unit): View =
        context.screen("Varas", onClose) {
            val search = EditText(context).apply {
                hint = "Buscar ou digitar vara/skin"
                setSingleLine()
                setTextColor(Color.parseColor(TEXT))
                setHintTextColor(Color.GRAY)
            }
            val info = context.label("", 12f)
            val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

            fun refresh() {
                val query = search.text.toString().trim()
                info.text = "Em uso: ${Prefs.rod}" +
                    if (Prefs.isCalibrated(Prefs.rod)) " (barra calibrada)" else " (barra branca padrão)"
                list.removeAllViews()
                Prefs.rods.filter { it.contains(query, ignoreCase = true) }.forEach { name ->
                    val mark = (if (name == Prefs.rod) "✓ " else "") + name +
                        (if (Prefs.isCalibrated(name)) "  •" else "")
                    list.addView(context.button(mark) { Prefs.rod = name; refresh() })
                }
                if (query.isNotEmpty() && Prefs.rods.none { it.equals(query, true) }) {
                    list.addView(context.button("Adicionar \"$query\"") { Prefs.addRod(query); refresh() })
                }
            }
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) = refresh()
            })
            addView(info)
            addView(context.button("Calibrar a barra desta vara", onCalibrate))
            addView(search)
            addView(
                ScrollView(context).apply { addView(list) },
                LinearLayout.LayoutParams(-1, context.dp(150))
            )
            refresh()
        }

    fun settings(context: Context, onButtons: () -> Unit, onClose: () -> Unit): View =
        context.screen("Ajustes", onClose) {
            val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            fun toggle(key: String, name: String, default: Boolean = true, apply: (Boolean) -> Unit = {}) {
                list.addView(Switch(context).apply {
                    text = name
                    setTextColor(Color.parseColor(ACCENT))
                    minHeight = context.dp(44)
                    isChecked = Prefs.flag(key, default)
                    setOnCheckedChangeListener { _, on -> Prefs.setFlag(key, on); apply(on) }
                })
            }
            toggle("cast", "Lançar sozinho")
            toggle("shake", "Clicar no Agitar")
            toggle("reel", "Controlar a barra")
            toggle("hud", "Ocultar o HUD")
            toggle("perfect", "Perfect Catch") { BotConfig.perfectCatch = it }
            toggle("dodge", "Desviar de ataques (teste)", false) { BotConfig.dodgeBoss = it }
            list.addView(context.button("Marcar botões do jogo", onButtons))
            addView(
                ScrollView(context).apply { addView(list) },
                LinearLayout.LayoutParams(-1, context.dp(210))
            )
        }

    /** Mostra a tela congelada e recolhe um toque para cada pergunta. */
    @SuppressLint("ClickableViewAccessibility")
    fun calibration(
        context: Context, frame: Bitmap, prompts: List<String>,
        onDone: (List<PointF>) -> Unit, onCancel: () -> Unit
    ): View = FrameLayout(context).apply {
        val points = mutableListOf<PointF>()
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(frame)
        }
        val prompt = context.label(prompts[0], 16f).apply { background = context.box("#EE0A1A2B") }
        image.setOnTouchListener { view, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP && points.size < prompts.size) {
                points.add(PointF(event.x / view.width, event.y / view.height))
                if (points.size == prompts.size) onDone(points) else prompt.text = prompts[points.size]
            }
            true
        }
        addView(image, FrameLayout.LayoutParams(-1, -1))
        addView(prompt, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        addView(
            context.button("Cancelar", onCancel),
            FrameLayout.LayoutParams(context.dp(120), -2, Gravity.CENTER_VERTICAL or Gravity.START)
        )
    }
}
