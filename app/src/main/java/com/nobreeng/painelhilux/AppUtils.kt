package com.nobreeng.painelhilux

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.widget.Toast

data class AppEntry(
    val label: String,
    val pkg: String,
    val cls: String,
    val icon: Drawable
)

object AppUtils {

    /** Classe fictícia que identifica o Rádio do próprio Painel nos atalhos. */
    const val RADIO_CLS = "painel.radio"

    /** Lista todos os apps do menu. Painel Hilux e Diagnóstico ficam sempre em primeiro e segundo. */
    fun listApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN)
        intent.addCategory(Intent.CATEGORY_LAUNCHER)
        val result = ArrayList<AppEntry>()
        for (ri in pm.queryIntentActivities(intent, 0)) {
            val pkg = ri.activityInfo.packageName
            result.add(
                AppEntry(
                    ri.loadLabel(pm).toString(),
                    pkg,
                    ri.activityInfo.name,
                    ri.loadIcon(pm)
                )
            )
        }
        fun rank(a: AppEntry) = when {
            a.pkg == ctx.packageName && a.cls.endsWith("MainActivity") -> 0
            a.pkg == ctx.packageName && a.cls.endsWith("ToolsActivity") -> 1
            else -> 2
        }
        result.sortWith(compareBy({ rank(it) }, { it.label.lowercase() }))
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
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(ctx, "Não consegui abrir " + app.label, Toast.LENGTH_SHORT).show()
        }
    }
}

/** Ícone do Rádio do Painel (laranja, com o desenho de um rádio em linhas). */
class RadioGlyph : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(c: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val l = b.left.toFloat()
        val t = b.top.toFloat()
        p.style = Paint.Style.FILL
        p.color = 0xFFE08A1E.toInt()
        c.drawRoundRect(RectF(b), w * 0.26f, w * 0.26f, p)
        p.style = Paint.Style.STROKE
        p.color = 0xFFFFFFFF.toInt()
        p.strokeWidth = w * 0.065f
        p.strokeCap = Paint.Cap.ROUND
        c.drawRoundRect(RectF(l + w * 0.17f, t + h * 0.36f, l + w * 0.83f, t + h * 0.78f), w * 0.1f, w * 0.1f, p)
        c.drawLine(l + w * 0.27f, t + h * 0.36f, l + w * 0.70f, t + h * 0.20f, p)
        c.drawCircle(l + w * 0.70f, t + h * 0.57f, w * 0.07f, p)
        c.drawLine(l + w * 0.27f, t + h * 0.57f, l + w * 0.46f, t + h * 0.57f, p)
    }

    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


/** Marcador do ícone do Diagnóstico (a barra desenha a lupa por conta própria). */
open class DiagGlyph : Drawable() {
    override fun draw(c: Canvas) {}
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Marcador do ícone do Otimizar (três controles deslizantes, desenhados pela barra). */
class OtimGlyph : DiagGlyph()

/** Marcador do ícone das Ferramentas (a barra desenha o símbolo por conta própria). */
class HubGlyph : DiagGlyph()

/** Marcador do ícone do Z-Link (a barra desenha o carro por conta própria). */
class ZlinkGlyph : DiagGlyph()
