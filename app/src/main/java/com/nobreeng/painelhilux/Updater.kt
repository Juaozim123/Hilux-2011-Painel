package com.nobreeng.painelhilux

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Atualização pelo GitHub: consulta a última Release do repositório, baixa o APK e instala por cima. */
object Updater {
    const val REPO = "Juaozim123/Hilux-2011-Painel"
    private const val PREFIX = "https://github.com/Juaozim123/Hilux-2011-Painel/releases/download/"

    data class Info(val tag: Int, val name: String, val url: String)

    @Suppress("DEPRECATION")
    fun current(ctx: Context): Int {
        return try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
        } catch (e: Exception) {
            0
        }
    }

    /** Bloqueante: chamar fora da tela principal. Devolve null se não conseguir consultar. */
    fun latest(): Info? {
        return try {
            val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "PainelHilux")
            c.connectTimeout = 10000
            c.readTimeout = 15000
            if (c.responseCode != 200) return null
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val tag = j.getString("tag_name").removePrefix("v").toIntOrNull() ?: return null
            val assets = j.getJSONArray("assets")
            var url = ""
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
            }
            if (!url.startsWith(PREFIX)) return null
            Info(tag, j.optString("name"), url)
        } catch (e: Exception) { null }
    }

    /** Bloqueante. Só baixa de dentro do repositório do painel. */
    fun download(ctx: Context, url: String): File? {
        if (!url.startsWith(PREFIX)) return null
        return try {
            val dir = ctx.getExternalFilesDir(null) ?: ctx.cacheDir
            val f = File(dir, "update.apk")
            if (f.exists()) f.delete()
            val c = URL(url).openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", "PainelHilux")
            c.connectTimeout = 15000
            c.readTimeout = 30000
            if (c.responseCode != 200) return null
            c.inputStream.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            if (f.length() < 100_000) null else f
        } catch (e: Exception) { null }
    }

    /** Bloqueante. Baixa o Shizuku (RikkaApps) da última Release oficial e devolve o arquivo. */
    fun shizukuApk(ctx: Context): File? {
        return try {
            val c = URL("https://api.github.com/repos/RikkaApps/Shizuku/releases/latest").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "PainelHilux")
            c.connectTimeout = 10000; c.readTimeout = 15000
            if (c.responseCode != 200) return null
            val assets = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("assets")
            var url = ""
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
            }
            if (!url.startsWith("https://github.com/RikkaApps/Shizuku/releases/download/")) return null
            val f = File(ctx.getExternalFilesDir(null) ?: ctx.cacheDir, "shizuku.apk")
            if (f.exists()) f.delete()
            val d = URL(url).openConnection() as HttpURLConnection
            d.setRequestProperty("User-Agent", "PainelHilux")
            d.connectTimeout = 15000; d.readTimeout = 30000
            if (d.responseCode != 200) return null
            d.inputStream.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            if (f.length() < 100_000) null else f
        } catch (e: Exception) { null }
    }

    /** Bloqueante. Com o Shizuku instala direto; sem ele, usa o instalador do Android (pede confirmação). */
    fun install(ctx: Context, f: File): String {
        if (ShellAccess.granted()) {
            val out = ShellAccess.run("pm install -r -d '" + f.path + "' 2>&1 && am start -n " + ctx.packageName + "/.MainActivity 2>&1")
            return if (out.contains("Success")) "Instalado. O painel reinicia" else "Não instalou: " + out.take(80)
        }
        return try {
            val pi = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            // Android 12+: quando o próprio painel já instalou a versão anterior, a atualização entra sem pedir confirmação
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            val id = pi.createSession(params)
            val s = pi.openSession(id)
            f.inputStream().use { i ->
                s.openWrite("painel", 0, f.length()).use { o -> i.copyTo(o); s.fsync(o) }
            }
            val intent = Intent(ctx, InstallResultReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pend = PendingIntent.getBroadcast(ctx, id, intent, flags)
            s.commit(pend.intentSender)
            "Confirme a instalação na tela do Android"
        } catch (e: Exception) { "Não consegui instalar: " + (e.message ?: "erro") }
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try { ctx.startActivity(confirm) } catch (e: Exception) { }
            }
        }
    }
}
