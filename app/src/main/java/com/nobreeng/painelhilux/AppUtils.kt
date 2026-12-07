package com.nobreeng.painelhilux

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.widget.Toast

data class AppEntry(
    val label: String,
    val pkg: String,
    val cls: String,
    val icon: Drawable
)

object AppUtils {

    /** Lista todos os apps instalados que aparecem no menu (menos este painel). */
    fun listApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN)
        intent.addCategory(Intent.CATEGORY_LAUNCHER)
        val result = ArrayList<AppEntry>()
        for (ri in pm.queryIntentActivities(intent, 0)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == ctx.packageName && ri.activityInfo.name.endsWith("MainActivity")) continue
            result.add(
                AppEntry(
                    ri.loadLabel(pm).toString(),
                    pkg,
                    ri.activityInfo.name,
                    ri.loadIcon(pm)
                )
            )
        }
        result.sortBy { it.label.lowercase() }
        return result
    }

    /** Procura um app pelo nome que aparece na tela (ex.: "ZLINK", "Radio"). */
    fun find(apps: List<AppEntry>, vararg words: String): AppEntry? {
        for (w in words) {
            val a = apps.firstOrNull { it.label.contains(w, ignoreCase = true) }
            if (a != null) return a
        }
        return null
    }

    fun launch(ctx: Context, app: AppEntry?) {
        if (app == null) {
            Toast.makeText(ctx, "App não encontrado", Toast.LENGTH_SHORT).show()
            return
        }
        val i = Intent(Intent.ACTION_MAIN)
        i.addCategory(Intent.CATEGORY_LAUNCHER)
        i.setClassName(app.pkg, app.cls)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            ctx.startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(ctx, "Não consegui abrir " + app.label, Toast.LENGTH_SHORT).show()
        }
    }
}
