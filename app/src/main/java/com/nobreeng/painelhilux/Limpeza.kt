package com.nobreeng.painelhilux

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** Limpeza que funciona sem Shizuku: fecha o que roda escondido (não mexe em música, GPS, rádio nem no sistema). */
object Limpeza {
    private val keepWords = listOf("maps", "waze", "deezer", "spotify", "radio", "fm", "bluetooth", "canbus", "mcu", "vehicle", "carro", "camera", "avm", "dsp", "equal",
        "inputmethod", "keyboard", "dialer", "phone", "settings", "launcher", "shizuku", "painel", "hilux", "systemui", "carplay", "carlink", "auto")
    private val sysPfx = listOf("android", "com.android.systemui", "com.android.phone", "com.android.settings", "com.android.bluetooth", "com.android.inputmethod",
        "com.android.providers", "com.android.server", "com.android.nfc", "com.android.location", "com.google.android.gms", "com.google.android.gsf", "com.android.vending",
        "com.mediatek", "com.qualcomm", "com.unisoc", "com.sprd", "com.android.webview", "com.google.android.webview")

    fun memInfo(): Pair<Long, Long> = try {
        val m = java.io.File("/proc/meminfo").readLines().associate { it.substringBefore(":") to (it.substringAfter(":").trim().split(" ")[0].toLongOrNull() ?: 0L) }
        Pair((m["MemAvailable"] ?: 0L) / 1024, (m["MemTotal"] ?: 0L) / 1024)
    } catch (e: Exception) { Pair(0L, 0L) }

    fun ramText(): String { val (a, t) = memInfo(); return "Memória livre: $a de $t MB (" + (if (t > 0) a * 100 / t else 0) + "%)" }

    fun isKeep(pkg: String, label: String = ""): Boolean {
        if (sysPfx.any { pkg == it || pkg.startsWith("$it.") }) return true
        val s = (pkg + " " + label).lowercase()
        return keepWords.any { s.contains(it) }
    }

    /** Fecha os processos em segundo plano de todos os apps que não são essenciais. Devolve quantos apps foram tocados. */
    fun killBackground(ctx: Context): Int {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pm = ctx.packageManager
        val home = try { pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName } catch (e: Exception) { null }
        var n = 0
        for (ai in try { pm.getInstalledApplications(0) } catch (e: Exception) { emptyList() }) {
            val p = ai.packageName
            if (p == ctx.packageName || p == home) continue
            val label = try { pm.getApplicationLabel(ai).toString() } catch (e: Exception) { "" }
            if (isKeep(p, label)) continue
            try { am.killBackgroundProcesses(p); n++ } catch (e: Exception) { }
        }
        return n
    }
}
