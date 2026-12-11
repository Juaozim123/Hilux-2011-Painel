package com.nobreeng.painelhilux

import android.content.SharedPreferences

/** Chave inicial (só nesta versão): é gravada uma única vez nas preferências do aparelho. */
object Seed {
    private const val TOMTOM = "15KmurDxLWyBz6W0uc5gK2BrZozEV772"
    fun apply(p: SharedPreferences) {
        if ((p.getString("tomtom_key", "") ?: "").isEmpty() && !p.getBoolean("tomtom_seeded", false)) {
            p.edit().putString("tomtom_key", TOMTOM).putBoolean("tomtom_seeded", true).apply()
        }
    }
}
