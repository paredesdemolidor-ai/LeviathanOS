package com.leviathan.os

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.view.View
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Prefs.init(this)

        findViewById<Button>(R.id.btnRods).setOnClickListener {
            showScreen { context, close -> Overlays.rods(context, onCalibrate = ::calibrateHint, onClose = close) }
        }
        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            showScreen { context, close -> Overlays.settings(context, onButtons = ::calibrateHint, onClose = close) }
        }
        findViewById<Button>(R.id.btnGuides).setOnClickListener { showGuides() }

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        findViewById<Button>(R.id.btnA11y).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnDiag).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Diagnóstico do celular")
                .setMessage(DeviceInfo.report(this))
                .setPositiveButton("Fechar", null)
                .show()
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (Settings.canDrawOverlays(this)) {
                startForegroundService(Intent(this, FloatingControlService::class.java))
            } else {
                Toast.makeText(this, "Permita a sobreposição primeiro", Toast.LENGTH_SHORT).show()
            }
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun calibrateHint() {
        Toast.makeText(this, "Calibre pela bolinha, com o Fisch aberto", Toast.LENGTH_LONG).show()
    }

    private fun showScreen(build: (Context, () -> Unit) -> View) {
        val dialog = AlertDialog.Builder(this).create()
        dialog.setView(build(dialog.context) { dialog.dismiss() })
        dialog.show()
    }

    private fun showGuides() {
        val yt = "https://www.youtube.com/playlist?list="
        val links = listOf(
            "Varas e minigames 1" to "${yt}PLdWjOUB2Uf_skQ4WRc7UJJIFg3dOE7PTk",
            "Varas e minigames 2" to "${yt}PLBOEsC-w3Px0",
            "Varas e minigames 3" to "${yt}PLBp3NkD5XGgA",
            "Vídeo de varas" to "https://www.youtube.com/watch?v=SjUrJyE7RQE",
            "Skins 1" to "${yt}PLQY5p6LrDHu8",
            "Skins 2" to "${yt}PLfmrCuFhLxLw",
            "Skins 3" to "${yt}PLBpuqUA2uaSc",
            "Skins 4" to "${yt}PLN30TqJLgTFU",
            "Canal HexZMR" to "https://m.youtube.com/@HexZMR/videos",
            "Wiki: varas" to "https://fischipedia.org/wiki/Fishing_Rods",
            "Wiki: skins" to "https://fischipedia.org/wiki/Skins",
            "Fandom: skins de varas" to "https://fisch.fandom.com/wiki/Rod_Skins"
        )
        AlertDialog.Builder(this)
            .setTitle("Vídeos e wiki")
            .setItems(links.map { it.first }.toTypedArray()) { _, i ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(links[i].second)))
                } catch (error: ActivityNotFoundException) {
                    Toast.makeText(this, "Nenhum navegador encontrado", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        val overlay = if (Settings.canDrawOverlays(this)) "permitida" else "pendente"
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val a11y = if (enabled.contains("$packageName/")) "ativa" else "pendente"
        findViewById<TextView>(R.id.txtStatus).text =
            "Sobreposição: $overlay\nAcessibilidade: $a11y"
    }
}
