package com.leviathan.os

import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Bundle
import android.widget.Toast

class AppPickerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(query, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .filter { it.second != packageName && it.second != BotConfig.ROBLOX }
            .distinctBy { it.second }
            .sortedWith(compareBy({ it.second != "com.google.android.youtube" }, { it.first.lowercase() }))

        AlertDialog.Builder(this)
            .setTitle("Abrir em janela flutuante")
            .setItems(apps.map { it.first }.toTypedArray()) { _, index -> open(apps[index].second) }
            .setOnDismissListener { finish() }
            .show()
    }

    private fun open(target: String) {
        val intent = packageManager.getLaunchIntentForPackage(target) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        val metrics = resources.displayMetrics
        val bounds = Rect(
            metrics.widthPixels / 2, metrics.heightPixels / 8,
            metrics.widthPixels - 16, metrics.heightPixels * 5 / 8
        )
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)) {
            Toast.makeText(this, "Sem janela livre ativa: o app pode abrir em tela cheia", Toast.LENGTH_LONG).show()
        }
        startActivity(intent, ActivityOptions.makeBasic().setLaunchBounds(bounds).toBundle())
    }
}
