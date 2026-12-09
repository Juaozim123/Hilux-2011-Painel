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
    var url: String = ""
        private set
    var playing = false
        private set
    /** o rádio é quem está dono do áudio (tocando ou em pausa): o cartão de música mostra o rádio */
    var active = false
        private set
    var onChange: (() -> Unit)? = null
    var onChange2: (() -> Unit)? = null
    /** chamado quando o rádio começa: o Painel pausa o Deezer e outros players */
    var onStart: (() -> Unit)? = null
    @Volatile var startedAt = 0L
    private var am: android.media.AudioManager? = null
    private val ui = Handler(Looper.getMainLooper())
    private val focus = android.media.AudioManager.OnAudioFocusChangeListener { f ->
        when (f) {
            android.media.AudioManager.AUDIOFOCUS_LOSS -> ui.post { stop() }
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> ui.post { pause() }
        }
    }

    fun init(ctx: Context) { if (am == null) am = ctx.applicationContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }

    private fun fire() { onChange?.invoke(); onChange2?.invoke() }

    private fun release() {
        try { mp?.stop() } catch (e: Exception) { }
        try { mp?.release() } catch (e: Exception) { }
        mp = null
        playing = false
    }

    @Suppress("DEPRECATION")
    fun play(name: String, u: String) {
        release()
        current = name; url = u; active = true
        startedAt = android.os.SystemClock.elapsedRealtime()
        try { onStart?.invoke() } catch (e: Exception) { }
        // pede o som para o rádio: o Deezer e outros pausam sozinhos
        try { am?.requestAudioFocus(focus, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN) } catch (e: Exception) { }
        try {
            val p = MediaPlayer()
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            p.setDataSource(u)
            p.setOnPreparedListener { it.start(); playing = true; fire() }
            p.setOnErrorListener { _, _, _ -> playing = false; current = "Sem sinal: $name"; fire(); true }
            mp = p
            p.prepareAsync()
        } catch (e: Exception) {
            playing = false
            current = "Sem sinal: $name"
        }
        fire()
    }

    /** pausa: corta o fluxo (rádio é ao vivo) mas guarda a estação para voltar de onde parou */
    fun pause() { release(); fire() }

    fun resume() {
        val n = current.removePrefix("Sem sinal: ")
        if (url.isNotEmpty()) play(n, url)
    }

    @Suppress("DEPRECATION")
    fun stop() {
        release()
        active = false
        try { am?.abandonAudioFocus(focus) } catch (e: Exception) { }
        fire()
    }
}

class Station(val name: String, val url: String)

/** Tela do rádio: busca emissoras brasileiras (Radio Browser, gratuito), favoritos e tocar/parar. */
class RadioScreen(ctx: Context, private val d: (Int) -> Int, private val onBack: () -> Unit) : FrameLayout(ctx) {
    private val prefs = ctx.getSharedPreferences("painel", Context.MODE_PRIVATE)
    private val ui = Handler(Looper.getMainLooper())
    private val list = LinearLayout(ctx)
    private val favBox = LinearLayout(ctx)
    private val status = TextView(ctx)
    private val search = EditText(ctx)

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

    private fun card(): LinearLayout {
        val c = LinearLayout(context)
        c.orientation = LinearLayout.VERTICAL
        c.background = bg(Color.WHITE, 30)
        c.elevation = d(6).toFloat()
        c.setPadding(d(26), d(22), d(26), d(20))
        return c
    }

    init {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#E6ECF8"), Color.parseColor("#EAF2EE")))
        val ink = Color.parseColor("#1D2733")
        val sub = Color.parseColor("#5C6B80")
        val blue = Color.parseColor("#2F6FC0")

        // cartão da esquerda: busca e resultados
        val left = card()
        val top = LinearLayout(context)
        top.gravity = Gravity.CENTER_VERTICAL
        val back = tv("‹ Início", 21, ink)
        back.background = bg(Color.parseColor("#F3F6FB"), 22)
        back.setPadding(d(20), d(9), d(20), d(9))
        back.setOnClickListener { onBack() }
        top.addView(back)
        val title = tv("Rádio", 32, ink, true)
        title.setPadding(d(20), 0, 0, 0)
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val stop = tv("■  Parar", 20, Color.WHITE)
        stop.background = bg(Color.parseColor("#C0392B"), 22)
        stop.setPadding(d(20), d(9), d(20), d(9))
        stop.setOnClickListener { RadioPlayer.stop() }
        top.addView(stop)
        left.addView(top)

        status.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, d(28).toFloat())
        status.setTextColor(ink)
        status.setTypeface(null, android.graphics.Typeface.BOLD)
        status.maxLines = 1
        status.ellipsize = android.text.TextUtils.TruncateAt.END
        status.setPadding(0, d(16), 0, d(12))
        left.addView(status)

        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        search.hint = "Buscar emissora (ex.: Jovem Pan, Mix, Antena 1)"
        search.setSingleLine(true)
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, d(21).toFloat())
        search.setPadding(d(22), d(10), d(22), d(10))
        search.background = bg(Color.parseColor("#F3F6FB"), 26)
        search.setOnEditorActionListener { _, _, _ -> doSearch(search.text.toString().trim()); true }
        row.addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val go = tv("Buscar", 21, Color.WHITE, true)
        go.background = bg(blue, 26)
        go.setPadding(d(26), d(11), d(26), d(11))
        go.setOnClickListener { doSearch(search.text.toString().trim()) }
        val gp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        gp.leftMargin = d(10)
        row.addView(go, gp)
        left.addView(row)

        list.orientation = LinearLayout.VERTICAL
        val sv = ScrollView(context)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(list)
        left.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).also { it.topMargin = d(12) })
        val lp1 = LayoutParams(d(738), d(598))
        lp1.leftMargin = d(25); lp1.topMargin = d(57)
        addView(left, lp1)

        // cartão da direita: emissoras salvas
        val right = card()
        right.addView(tv("Emissoras salvas", 26, ink, true))
        favBox.orientation = LinearLayout.VERTICAL
        val fv = ScrollView(context)
        fv.isVerticalScrollBarEnabled = false
        fv.addView(favBox)
        right.addView(fv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).also { it.topMargin = d(14) })
        val hint = tv("Toque para ouvir · toque na ☆ para salvar", 16, sub)
        hint.gravity = Gravity.CENTER
        hint.setPadding(0, d(10), 0, 0)
        right.addView(hint)
        val lp2 = LayoutParams(d(475), d(598))
        lp2.leftMargin = d(781); lp2.topMargin = d(57)
        addView(right, lp2)

        RadioPlayer.onChange = { ui.post { refreshStatus() } }
        refreshStatus()
    }

    fun open() { renderFavs(); showStart() }

    fun favorites(): List<Station> = favs()

    private fun refreshStatus() {
        status.text = if (RadioPlayer.current.isEmpty()) "Nada tocando" else (if (RadioPlayer.playing) "▶  " else "") + RadioPlayer.current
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

    private fun showStart() {
        val c = cached()
        if (c.isNotEmpty()) render(c, "Últimas emissoras buscadas, já salvas. Toque em Buscar para atualizar.")
        else doSearch("")
    }

    private fun stationRow(s: Station, star: Boolean, onStar: (TextView) -> Unit): View {
        val r = LinearLayout(context)
        r.gravity = Gravity.CENTER_VERTICAL
        r.background = bg(Color.parseColor("#F3F6FB"), 18)
        r.setPadding(d(20), d(12), d(10), d(12))
        val n = tv(s.name, 22, Color.parseColor("#1D2733"))
        n.maxLines = 1
        n.ellipsize = android.text.TextUtils.TruncateAt.END
        r.addView(n, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val st = tv(if (star) "★" else "☆", 32, Color.parseColor("#E0A21E"))
        st.setPadding(d(16), 0, d(16), 0)
        st.setOnClickListener { onStar(st) }
        r.addView(st)
        r.setOnClickListener { RadioPlayer.play(s.name, s.url) }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = d(8)
        r.layoutParams = lp
        return r
    }

    private fun renderFavs() {
        favBox.removeAllViews()
        val f = favs()
        if (f.isEmpty()) {
            val m = tv("Nenhuma emissora ainda. Busque e toque na ☆.", 19, Color.parseColor("#5C6B80"))
            m.setPadding(d(4), d(6), d(4), d(6))
            favBox.addView(m)
        }
        for (s in f) favBox.addView(stationRow(s, true) { _ ->
            val x = favs(); x.removeAll { it.url == s.url }; saveFavs(x); renderFavs(); refreshList()
        })
    }

    private var shown: List<Station> = emptyList()
    private var shownMsg = ""

    private fun refreshList() { render(shown, shownMsg) }

    private fun render(items: List<Station>, msg: String) {
        shown = items; shownMsg = msg
        list.removeAllViews()
        if (msg.isNotEmpty()) {
            val m = tv(msg, 19, Color.parseColor("#5C6B80"))
            m.setPadding(d(6), d(10), d(6), d(10))
            list.addView(m)
        }
        val fv = favs()
        for (s in items) {
            val isFav = fv.any { it.url == s.url }
            list.addView(stationRow(s, isFav) { star ->
                val f = favs()
                val ex = f.firstOrNull { it.url == s.url }
                if (ex != null) f.remove(ex) else f.add(s)
                saveFavs(f)
                star.text = if (ex != null) "☆" else "★"
                renderFavs()
            })
        }
    }

    private fun doSearch(q: String) {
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
