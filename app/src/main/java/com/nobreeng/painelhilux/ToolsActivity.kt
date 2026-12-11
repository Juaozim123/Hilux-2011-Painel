package com.nobreeng.painelhilux

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Ferramentas do Painel: uma tela só com os dois utilitários (Diagnóstico e Otimizar). */
class ToolsActivity : Activity() {
    private val TEXT = Color.parseColor("#1D2733")
    private val SUB = Color.parseColor("#5C6B80")
    private val ACCENT = Color.parseColor("#2F6FC0")

    private fun d(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun hideBars() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    /** Ícone em linhas dentro de um quadrado com degradê. */
    private class GlyphTile(ctx: Context, private val kind: Int, private val c1: Int, private val c2: Int) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 0f, w, h, c1, c2, Shader.TileMode.CLAMP)
            c.drawRoundRect(RectF(0f, 0f, w, h), w * 0.28f, w * 0.28f, p)
            p.color = Color.argb(34, 255, 255, 255); c.drawCircle(w * 0.88f, h * 0.08f, w * 0.5f, p)
            p.shader = null
            p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 1.9f
            p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            val g = w * 0.54f
            c.save(); c.translate((w - g) / 2f, (h - g) / 2f); c.scale(g / 24f, g / 24f)
            if (kind == 0) drawDiag(c, p) else drawOtim(c, p)
            c.restore()
        }
    }

    private var ramChip: TextView? = null

    private fun chip(txt: String, col: Int): TextView {
        val c = TextView(this); c.text = txt; c.textSize = 15f; c.setTextColor(col); c.typeface = Typeface.DEFAULT_BOLD
        val b = GradientDrawable(); b.setColor(Color.argb(28, Color.red(col), Color.green(col), Color.blue(col))); b.cornerRadius = d(14).toFloat(); c.background = b
        c.setPadding(d(12), d(5), d(12), d(5)); return c
    }

    private fun card(kind: Int, title: String, desc: String, items: List<String>, c1: Int, c2: Int, go: Class<*>): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(d(30), d(30), d(30), d(28))
        val bg = GradientDrawable(); bg.setColor(Color.WHITE); bg.cornerRadius = d(28).toFloat(); bg.setStroke(d(1), Color.parseColor("#D3DEEE"))
        card.background = bg
        val tile = GlyphTile(this, kind, c1, c2)
        card.addView(tile, LinearLayout.LayoutParams(d(96), d(96)))
        val t = TextView(this); t.text = title; t.setTextColor(TEXT); t.textSize = 32f; t.typeface = Typeface.DEFAULT_BOLD
        card.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = d(20) })
        val s = TextView(this); s.text = desc; s.setTextColor(SUB); s.textSize = 18f; s.setLineSpacing(0f, 1.15f)
        card.addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = d(8) })
        val lst = LinearLayout(this); lst.orientation = LinearLayout.VERTICAL
        for (item in items) {
            val r = LinearLayout(this); r.gravity = Gravity.CENTER_VERTICAL
            val dot = View(this); val dg = GradientDrawable(); dg.shape = GradientDrawable.OVAL; dg.setColor(c2); dot.background = dg
            r.addView(dot, LinearLayout.LayoutParams(d(7), d(7)))
            val tx = TextView(this); tx.text = item; tx.textSize = 16f; tx.setTextColor(Color.parseColor("#3C4B60"))
            r.addView(tx, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { l -> l.leftMargin = d(10) })
            lst.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { l -> l.topMargin = d(5) })
        }
        card.addView(lst, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).also { it.topMargin = d(8) })
        val ch = if (kind == 0) chip("Somente leitura", Color.parseColor("#1F8FB0")) else chip("Memória livre …", Color.parseColor("#1F9D6A")).also { ramChip = it }
        card.addView(ch, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.bottomMargin = d(12) })
        val pill = TextView(this); pill.text = "Abrir  →"; pill.setTextColor(Color.WHITE); pill.textSize = 20f; pill.typeface = Typeface.DEFAULT_BOLD
        pill.gravity = Gravity.CENTER
        val pb = GradientDrawable(); pb.setColor(ACCENT); pb.cornerRadius = d(26).toFloat(); pill.background = pb
        pill.setPadding(d(32), d(13), d(32), d(13))
        card.addView(pill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }
            false
        }
        card.setOnClickListener { startActivity(Intent(this, go)) }
        return card
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideBars()
        val root = FrameLayout(this)
        val grad = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#DCE7F6"), Color.parseColor("#EEF3FB")))
        root.background = grad
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        col.setPadding(d(54), d(34), d(54), d(40))
        val head = LinearLayout(this); head.gravity = Gravity.CENTER_VERTICAL
        val back = TextView(this); back.text = "‹"; back.textSize = 30f; back.setTextColor(ACCENT); back.gravity = Gravity.CENTER
        val bb = GradientDrawable(); bb.shape = GradientDrawable.OVAL; bb.setColor(Color.WHITE); bb.setStroke(d(1), Color.parseColor("#D3DEEE")); back.background = bb
        back.setOnClickListener { finish() }
        head.addView(back, LinearLayout.LayoutParams(d(48), d(48)))
        val hv = LinearLayout(this); hv.orientation = LinearLayout.VERTICAL
        val h1 = TextView(this); h1.text = "Ferramentas do Painel"; h1.textSize = 30f; h1.setTextColor(TEXT); h1.typeface = Typeface.DEFAULT_BOLD
        val h2 = TextView(this); h2.text = "Escolha o que você quer fazer"; h2.textSize = 17f; h2.setTextColor(SUB)
        hv.addView(h1); hv.addView(h2)
        head.addView(hv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.leftMargin = d(10) })
        col.addView(head)
        val row = LinearLayout(this); row.orientation = LinearLayout.HORIZONTAL; row.gravity = Gravity.CENTER
        val lp = { l: Int, r: Int -> LinearLayout.LayoutParams(d(430), d(420)).also { it.leftMargin = d(l); it.rightMargin = d(r) } }
        row.addView(card(0, "Diagnóstico", "Lê em tempo real os sinais da multimídia e do carro.", listOf("Farol, ré, freio e volante", "Bluetooth e sensores", "Relatório para exportar"), Color.parseColor("#1FA3C4"), Color.parseColor("#2F6FC0"), DiagActivity::class.java), lp(0, 22))
        row.addView(card(1, "Otimizar", "Deixa a multimídia mais leve e fluida.", listOf("Libera memória", "Fecha o que pesa ao fundo", "Desfaz tudo com um toque"), Color.parseColor("#2BAF7B"), Color.parseColor("#1D8E8C"), OtimizarActivity::class.java), lp(22, 0))
        col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).also { it.topMargin = d(10) })
        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        // entrada suave: cabeçalho e cards aparecem em sequência
        head.alpha = 0f; head.translationY = -d(10).toFloat()
        head.animate().alpha(1f).translationY(0f).setDuration(380).start()
        for (i in 0 until row.childCount) {
            val v = row.getChildAt(i)
            v.alpha = 0f; v.translationY = d(26).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(120L + i * 110L).setDuration(460)
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()
        }
    }

    override fun onResume() {
        super.onResume()
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
            ramChip?.text = "Memória livre " + (mi.availMem * 100 / mi.totalMem) + "%"
        } catch (e: Exception) { }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }
}


/** Barra de abas das Ferramentas: voltar às Ferramentas e alternar entre Diagnóstico e Otimizar. */
object ToolsBar {
    fun make(a: Activity, current: Int): View {
        val dn = a.resources.displayMetrics.density
        fun d(v: Int) = (v * dn + 0.5f).toInt()
        val bar = LinearLayout(a); bar.gravity = Gravity.CENTER_VERTICAL
        val back = TextView(a); back.text = "‹"; back.textSize = 26f; back.gravity = Gravity.CENTER
        back.setTextColor(Color.parseColor("#2F6FC0"))
        val bb = GradientDrawable(); bb.shape = GradientDrawable.OVAL; bb.setColor(Color.WHITE); bb.setStroke(d(1), Color.parseColor("#D3DEEE")); back.background = bb
        back.setOnClickListener { a.finish() }
        bar.addView(back, LinearLayout.LayoutParams(d(40), d(40)))
        val seg = LinearLayout(a)
        val sb = GradientDrawable(); sb.setColor(Color.WHITE); sb.cornerRadius = d(22).toFloat(); sb.setStroke(d(1), Color.parseColor("#D3DEEE")); seg.background = sb
        seg.setPadding(d(4), d(4), d(4), d(4))
        fun tab(label: String, idx: Int, go: Class<*>) {
            val t = TextView(a); t.text = label; t.textSize = 16f; t.gravity = Gravity.CENTER; t.typeface = Typeface.DEFAULT_BOLD
            val on = idx == current
            t.setTextColor(if (on) Color.WHITE else Color.parseColor("#4A5A70"))
            val g = GradientDrawable(); g.setColor(if (on) Color.parseColor("#2F6FC0") else Color.TRANSPARENT); g.cornerRadius = d(18).toFloat(); t.background = g
            t.setPadding(d(22), d(8), d(22), d(8))
            if (!on) t.setOnClickListener {
                val i = Intent(a, go); i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                a.startActivity(i); a.overridePendingTransition(0, 0); a.finish(); a.overridePendingTransition(0, 0)
            }
            seg.addView(t)
        }
        tab("Diagnóstico", 0, DiagActivity::class.java)
        tab("Otimizar", 1, OtimizarActivity::class.java)
        bar.addView(seg, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.leftMargin = d(12) })
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = d(8)
        bar.layoutParams = lp
        return bar
    }
}
