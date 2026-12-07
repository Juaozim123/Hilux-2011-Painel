package com.nobreeng.painelhilux

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** Executa comandos de sistema (svc, cmd) com a permissão que o app Shizuku dá ao Painel. */
object ShellAccess {
    const val REQ = 4711

    fun running(): Boolean = try { Shizuku.pingBinder() } catch (e: Throwable) { false }

    fun granted(): Boolean = try {
        running() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) { false }

    fun ask() { try { Shizuku.requestPermission(REQ) } catch (e: Throwable) { } }

    /** Roda um comando e devolve a saída (ou vazio em caso de falha). */
    fun run(cmd: String): String {
        return try {
            val m = Shizuku::class.java.getDeclaredMethod(
                "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
            )
            m.isAccessible = true
            val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out.trim()
        } catch (e: Throwable) { "" }
    }
}
