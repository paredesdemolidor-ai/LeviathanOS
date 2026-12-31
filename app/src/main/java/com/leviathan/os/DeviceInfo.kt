package com.leviathan.os

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs

object DeviceInfo {
    private const val GB = 1024.0 * 1024.0 * 1024.0

    fun report(context: Context): String {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val disk = StatFs(Environment.getDataDirectory().path)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val temperature = if (tenths >= 0) "%.1f °C".format(tenths / 10.0) else "indisponível"

        return "Modelo: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Android: ${Build.VERSION.RELEASE}\n" +
            "RAM livre: %.1f de %.1f GB\n".format(memory.availMem / GB, memory.totalMem / GB) +
            "Armazenamento livre: %.1f de %.1f GB\n".format(disk.availableBytes / GB, disk.totalBytes / GB) +
            "Bateria: $temperature"
    }
}
