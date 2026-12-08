package com.nobreeng.painelhilux

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Player de rádio único: continua tocando mesmo com a tela do rádio fechada. */
object RadioPlayer {
    private var mp: MediaPlayer? = null
    var current: String = ""
        private set
    var playing = false
        private set
    var onChange: (() -> Unit)? = null
    private val ui = Handler(Looper.getMainLooper())

    fun play(name: String, url: String) {
        stop()
        current = name
        try {
            val p = MediaPlayer()
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            p.setDataSource(url)
            p.setOnPreparedListener { it.start(); playing = true; onChange?.invoke() }
            p.setOnErrorListener { _, _, _ -> playing = false; current = "Sem sinal: $name"; onChange?.invoke(); true }
            mp = p
            p.prepareAsync()
        } catch (e: Exception) {
            playing = false
            current = "Sem sinal: $name"
        }
        onChange?.invoke()
    }

    fun stop() {
        try { mp?.stop() } catch (e: Exception) { }
        try { mp?.release() } catch (e: Exception) { }
        mp = null
        playing = false
        onChange?.invoke()
    }
}

class Station(val name: String, val url: String)

/** Tela do rádio: busca emissoras brasileiras (Radio Browser, gratuito), favoritos e tocar/parar. */
class RadioScreen(ctx: Context, private val d: (Int) -> Int, private val onBack: () -> Unit) : FrameLayout(ctx) {
    private val prefs = ctx.getSharedPreferences("painel", Context.MODE_PRIVATE)
    private val ui = Handler(Looper.getMainLooper())
    private val list = LinearLayout(ctx)
    private val status = TextView(ctx)
    private val search = EditText(ctx)
    private var showFav = true

    private fun bg(c: Int, r: Int): GradientDrawable {
        val g = GradientDrawable(); g.setColor(c); g.cornerRadius = d(r).toFloat(); return g
    }

    private fun tv(t: String, sz: Int, col: Int, bold: Boolean = false): TextView {
        val v = TextView(context)
        v.text = t
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, d(sz).toFloat())
        v.setTextColor(col)
        if (bold) v.setTypeface(null, android.graphics.Typeface.BOLD)
        return v
    }

    init {
        setBackgroundColor(Color.parseColor("#F4F7FC"))
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(d(24), d(70), d(24), d(20))

        val top = LinearLayout(ctx)
        top.gravity = Gravity.CENTER_VERTICAL
        val back = tv("‹  Voltar", 26, Color.parseColor("#2F6FC0"))
        back.setOnClickListener { onBack() }
        top.addView(back)
        val title = tv("Rádio", 30, Color.parseColor("#1D2733"), true)
        title.setPadding(d(30), 0, 0, 0)
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val stop = tv("■  Parar", 22, Color.WHITE)
        stop.background = bg(Color.parseColor("#C0392B"), 18)
        stop.setPadding(d(20), d(8), d(20), d(8))
        stop.setOnClickListener { RadioPlayer.stop() }
        top.addView(stop)
        col.addView(top)

        status.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, d(20).toFloat())
        status.setTextColor(Color.parseColor("#5C6B80"))
        status.setPadding(0, d(10), 0, d(10))
        col.addView(status)

        val row = LinearLayout(ctx)
        row.gravity = Gravity.CENTER_VERTICAL
        search.hint = "Buscar emissora (ex.: Jovem Pan, Mix, Antena 1)"
        search.setSingleLine(true)
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, d(22).toFloat())
        search.setPadding(d(18), d(10), d(18), d(10))
        search.background = bg(Color.WHITE, 16)
        search.setOnEditorActionListener { _, _, _ -> doSearch(search.text.toString().trim()); true }
        row.addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val go = tv("Buscar", 22, Color.WHITE)
        go.background = bg(Color.parseColor("#2F6FC0"), 16)
        go.setPadding(d(22), d(11), d(22), d(11))
        go.setOnClickListener { doSearch(search.text.toString().trim()) }
        val gp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        gp.leftMargin = d(10)
        row.addView(go, gp)
        val fav = tv("★ Favoritas", 22, Color.parseColor("#1D2733"))
        fav.background = bg(Color.parseColor("#E3E9F3"), 16)
        fav.setPadding(d(18), d(11), d(18), d(11))
        fav.setOnClickListener { showFavs() }
        row.addView(fav, gp)
        col.addView(row)

        list.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(ctx)
        sv.addView(list)
        val sp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        sp.topMargin = d(12)
        col.addView(sv, sp)
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        RadioPlayer.onChange = { ui.post { refreshStatus() } }
        refreshStatus()
    }

    fun open() { showFavs() }

    private fun refreshStatus() {
        status.text = if (RadioPlayer.current.isEmpty()) "Nada tocando" else (if (RadioPlayer.playing) "▶  Tocando: " else "") + RadioPlayer.current
    }

    private fun favs(): MutableList<Station> {
        val out = ArrayList<Station>()
        for (l in (prefs.getString("radiofav", "") ?: "").lines()) {
            val p = l.split("\t")
            if (p.size == 2) out.add(Station(p[0], p[1]))
        }
        return out
    }

    private fun saveFavs(f: List<Station>) {
        prefs.edit().putString("radiofav", f.joinToString("\n") { it.name + "\t" + it.url }).apply()
    }

    private fun cached(): List<Station> {
        val out = ArrayList<Station>()
        for (l in (prefs.getString("radiolast", "") ?: "").lines()) {
            val p = l.split("\t")
            if (p.size == 2) out.add(Station(p[0], p[1]))
        }
        return out
    }

    private fun saveLast(l: List<Station>) {
        prefs.edit().putString("radiolast", l.joinToString("\n") { it.name + "\t" + it.url }).apply()
    }

    private fun showFavs() {
        showFav = true
        val f = favs()
        if (f.isEmpty()) {
            val c = cached()
            if (c.isNotEmpty()) {
                render(c, "Últimas emissoras buscadas, já salvas. Toque na ☆ para favoritar ou em Buscar para atualizar.")
            } else {
                render(f, "Nenhuma favorita ainda. Busque uma emissora e toque na ☆.")
                doSearch("")
            }
        } else render(f, "")
    }

    private fun render(items: List<Station>, msg: String) {
        list.removeAllViews()
        if (msg.isNotEmpty()) {
            val m = tv(msg, 20, Color.parseColor("#5C6B80"))
            m.setPadding(d(6), d(10), d(6), d(10))
            list.addView(m)
        }
        val fv = favs()
        for (s in items) {
            val r = LinearLayout(context)
            r.gravity = Gravity.CENTER_VERTICAL
            r.background = bg(Color.WHITE, 16)
            r.setPadding(d(20), d(14), d(12), d(14))
            val n = tv(s.name, 24, Color.parseColor("#1D2733"))
            n.maxLines = 1
            n.ellipsize = android.text.TextUtils.TruncateAt.END
            r.addView(n, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val isFav = fv.any { it.url == s.url }
            val star = tv(if (isFav) "★" else "☆", 34, Color.parseColor("#E0A21E"))
            star.setPadding(d(20), 0, d(20), 0)
            star.setOnClickListener {
                val f = favs()
                val ex = f.firstOrNull { it.url == s.url }
                if (ex != null) f.remove(ex) else f.add(s)
                saveFavs(f)
                (star as TextView).text = if (ex != null) "☆" else "★"
            }
            r.addView(star)
            r.setOnClickListener { RadioPlayer.play(s.name, s.url) }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = d(8)
            list.addView(r, lp)
        }
    }

    private fun doSearch(q: String) {
        showFav = false
        status.text = "Buscando…"
        Thread {
            var res: List<Station>? = null
            for (host in arrayOf("de1", "nl1", "at1")) {
                try {
                    val u = "https://$host.api.radio-browser.info/json/stations/search?countrycode=BR&hidebroken=true&order=clickcount&reverse=true&limit=40" +
                        (if (q.isNotEmpty()) "&name=" + URLEncoder.encode(q, "UTF-8") else "")
                    val c = URL(u).openConnection() as HttpURLConnection
                    c.connectTimeout = 6000
                    c.readTimeout = 8000
                    c.setRequestProperty("User-Agent", "PainelHilux/1.0")
                    if (c.responseCode != 200) continue
                    val a = JSONArray(c.inputStream.bufferedReader().readText())
                    val out = ArrayList<Station>()
                    for (i in 0 until a.length()) {
                        val o = a.getJSONObject(i)
                        val url = o.optString("url_resolved", "")
                        val nm = o.optString("name", "").trim()
                        if (url.isNotEmpty() && nm.isNotEmpty()) out.add(Station(nm, url))
                    }
                    res = out
                    break
                } catch (e: Exception) { }
            }
            ui.post {
                refreshStatus()
                val r = res
                if (r == null) render(if (favs().isEmpty()) cached() else favs(), "Sem internet para buscar. Mostrando as emissoras salvas.")
                else if (r.isEmpty()) render(r, "Nenhuma emissora encontrada.")
                else {
                    if (q.isEmpty()) saveLast(r)
                    render(r, "")
                }
            }
        }.start()
    }
}
