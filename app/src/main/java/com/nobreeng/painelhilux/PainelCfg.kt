package com.nobreeng.painelhilux

import android.content.Context
import android.provider.Settings
import org.json.JSONObject

/** Sinais que o Diagnóstico aprendeu e que o dono marcou "Usar no painel". */
object PainelCfg {
    private fun p(c: Context) = c.getSharedPreferences("diag", Context.MODE_PRIVATE)

    fun enabled(c: Context, fn: String) = p(c).getBoolean("use_" + fn, false)

    fun has(c: Context, fn: String): Boolean = try {
        JSONObject(p(c).getString("painelcfg", "{}") ?: "{}").has(fn)
    } catch (e: Exception) { false }

    /** true = ligado/aberto/engatado, false = desligado, null = função sem sinal usável ou não ativada */
    fun state(c: Context, fn: String): Boolean? {
        if (!enabled(c, fn)) return null
        val j = try { JSONObject(p(c).getString("painelcfg", "{}") ?: "{}").optJSONObject(fn) } catch (e: Exception) { null } ?: return null
        val key = j.optString("key"); val on = j.optString("on"); val off = j.optString("off")
        val t = key.substringBefore("/"); val n = key.substringAfter("/")
        val v = try {
            when (t) {
                "system" -> Settings.System.getString(c.contentResolver, n)
                "secure" -> Settings.Secure.getString(c.contentResolver, n)
                "global" -> Settings.Global.getString(c.contentResolver, n)
                else -> null
            }
        } catch (e: Exception) { null } ?: return null
        return if (v == on) true else if (v == off) false else null
    }
}
