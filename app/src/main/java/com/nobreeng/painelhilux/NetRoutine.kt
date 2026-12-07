package com.nobreeng.painelhilux

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper

/**
 * Rotina "Conectar internet do celular":
 * desliga o hotspot do CarPlay, reinicia Wi-Fi e Bluetooth e espera a rede salvá-la do iPhone.
 * Antes: no iPhone, deixe "Maximizar compatibilidade" ligado e a rede do iPhone salva no Wi-Fi da multimídia.
 */
object NetRoutine {
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var busy = false

    fun run(ctx: Context, step: (String) -> Unit, done: (Boolean) -> Unit) {
        if (busy) return
        busy = true
        Thread {
            fun say(t: String) = ui.post { step(t) }
            fun sleep(ms: Long) = try { Thread.sleep(ms) } catch (e: InterruptedException) { }

            say("Desligando hotspot do CarPlay…")
            ShellAccess.run("cmd wifi stop-softap")
            sleep(1200)
            say("Reiniciando Wi-Fi e Bluetooth…")
            ShellAccess.run("svc wifi disable")
            ShellAccess.run("svc bluetooth disable")
            sleep(2000)
            ShellAccess.run("svc wifi enable")
            ShellAccess.run("svc bluetooth enable")
            say("Procurando o iPhone…")

            var ok = false
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            for (i in 0 until 25) {
                sleep(1000)
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) { ok = true; break }
                if (i == 12) {
                    say("Tentando de novo…")
                    ShellAccess.run("svc wifi disable"); sleep(1500); ShellAccess.run("svc wifi enable")
                }
            }
            busy = false
            ui.post { done(ok) }
        }.start()
    }
}
