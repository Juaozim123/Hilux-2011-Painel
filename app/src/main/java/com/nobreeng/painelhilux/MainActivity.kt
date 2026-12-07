package com.nobreeng.painelhilux

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

/**
 * Painel Hilux - launcher leve para multimídia Android.
 * Toda a tela é montada em código, com medidas de um desenho de 1280x720 que se ajusta ao tamanho real.
 */
class MainActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val TEXT = Color.parseColor("#1D2733")
    private val SUB = Color.parseColor("#5C6B80")
    private val ACCENT = Color.parseColor("#2F6FC0")
    private val CARD = Color.parseColor("#CCFFFFFF")

    private var s = 1f
    private lateinit var root: FrameLayout
    private lateinit var truck: TruckView
    private var mapCar: MapCardView? = null
    private lateinit var drawer: FrameLayout
    private lateinit var cpPanel: LinearLayout
    private lateinit var segM: TextView
    private lateinit var segC: TextView
    private lateinit var adapter: AppsAdapter
    private var apps: List<AppEntry> = emptyList()
    private var drawerOpen = false
    private var downX = 0f
    private var downY = 0f
    private var skipSwipe = false

    // ---------- ciclo de vida ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        window.statusBarColor = Color.TRANSPARENT

        val dm = resources.displayMetrics
        s = minOf(dm.widthPixels / 1280f, dm.heightPixels / 720f)
        apps = AppUtils.listApps(this)

        root = FrameLayout(this)
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#C3CEE8"), Color.parseColor("#EEF1F7"))
        )
        root.addView(BackdropView(this), FrameLayout.LayoutParams(MATCH, MATCH))
        buildHome()
        buildDrawer()
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        apps = AppUtils.listApps(this)
        adapter.update(apps)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Botão Home: volta para a tela inicial
        if (drawerOpen) closeDrawer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerOpen) closeDrawer()
        // launcher: não fecha
    }

    // ---------- gestos: deslizar para a esquerda abre a tela de apps ----------

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                skipSwipe = !drawerOpen && truck.hasFrames() &&
                    truck.visibility == View.VISIBLE && inView(truck, ev.rawX, ev.rawY)
            }
            MotionEvent.ACTION_UP -> {
                if (!skipSwipe) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > abs(dy) * 1.5f && abs(dx) > root.width * 0.1f) {
                        if (dx < 0 && !drawerOpen) openDrawer()
                        else if (dx > 0 && drawerOpen) closeDrawer()
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun inView(v: View, x: Float, y: Float): Boolean {
        val r = Rect()
        v.getGlobalVisibleRect(r)
        return r.contains(x.toInt(), y.toInt())
    }

    // ---------- ajudantes de desenho ----------

    private fun d(v: Number): Int = (v.toFloat() * s).toInt()

    private fun lp(w: Int, h: Int, l: Int, t: Int): FrameLayout.LayoutParams {
        val p = FrameLayout.LayoutParams(w, h)
        p.leftMargin = l
        p.topMargin = t
        return p
    }

    private fun bg(color: Int, radius: Number): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = d(radius).toFloat()
        return g
    }

    private fun oval(color: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        return g
    }

    private fun clipRound(v: View, radius: Number) {
        val r = d(radius).toFloat()
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
        v.clipToOutline = true
    }

    private fun text(t: String, size: Number, color: Int, bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = t
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, d(size).toFloat())
        v.setTextColor(color)
        if (bold) v.setTypeface(v.typeface, Typeface.BOLD)
        return v
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    // ---------- ações ----------

    private fun openZlink() {
        AppUtils.launch(this, AppUtils.find(apps, "ZLINK"))
    }

    private fun openSettings(action: String) {
        try {
            val i = Intent(action)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) {
            toast("Não consegui abrir os ajustes")
        }
    }

    private fun connectInternet() {
        if (!ShellAccess.running()) {
            toast("Abra o app Shizuku e inicie-o (veja o LEIA-ME). Abrindo o Wi-Fi…")
            openSettings(Settings.ACTION_WIFI_SETTINGS); return
        }
        if (!ShellAccess.granted()) { ShellAccess.ask(); toast("Autorize o Painel no Shizuku e toque de novo"); return }
        NetRoutine.run(this, { toast(it) }, { ok ->
            toast(if (ok) "Internet conectada ✔" else "Não conectou. Veja se o ponto de acesso do iPhone está ligado")
        })
    }

    private fun openTether() {
        try {
            val i = Intent()
            i.setClassName("com.android.settings", "com.android.settings.TetherSettings")
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) {
            openSettings(Settings.ACTION_WIRELESS_SETTINGS)
        }
    }

    private fun sendMediaKey(code: Int) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun setMode(carplay: Boolean) {
        segM.background = if (carplay) null else bg(ACCENT, 22)
        segM.setTextColor(if (carplay) Color.parseColor("#445266") else Color.WHITE)
        segC.background = if (carplay) bg(ACCENT, 22) else null
        segC.setTextColor(if (carplay) Color.WHITE else Color.parseColor("#445266"))
        cpPanel.visibility = if (carplay) View.VISIBLE else View.GONE
        truck.visibility = if (carplay) View.INVISIBLE else View.VISIBLE
    }

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true
        apps = AppUtils.listApps(this)
        adapter.update(apps)
        drawer.translationX = root.width.toFloat()
        drawer.visibility = View.VISIBLE
        drawer.animate().translationX(0f).setDuration(220).start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        drawer.animate().translationX(root.width.toFloat()).setDuration(220)
            .withEndAction { drawer.visibility = View.GONE }.start()
    }

    // ---------- tela inicial ----------

    private fun buildHome() {
        // Hilux
        truck = TruckView(this)
        root.addView(truck, lp(d(900), d(400), d(190), d(70)))
        truck.onLightsChanged = { on -> mapCar?.lightsOn = on }

        // Painel do CarPlay (aparece no modo CarPlay)
        cpPanel = LinearLayout(this)
        cpPanel.orientation = LinearLayout.VERTICAL
        cpPanel.gravity = Gravity.CENTER
        cpPanel.background = bg(Color.parseColor("#1C2433"), 30)
        cpPanel.visibility = View.GONE
        cpPanel.addView(text("Apple CarPlay", 38, Color.WHITE, true))
        cpPanel.addView(text("Conexão pelo ZLink", 22, Color.parseColor("#9FB0C8")))
        val cpBtn = text("Abrir CarPlay", 28, Color.WHITE)
        cpBtn.background = bg(ACCENT, 30)
        cpBtn.setPadding(d(44), d(14), d(44), d(14))
        cpBtn.setOnClickListener { openZlink() }
        val bp = LinearLayout.LayoutParams(WRAP, WRAP)
        bp.topMargin = d(24)
        cpPanel.addView(cpBtn, bp)
        root.addView(cpPanel, lp(d(900), d(370), d(190), d(84)))

        // Chave Multimídia | CarPlay
        val seg = LinearLayout(this)
        seg.background = bg(Color.parseColor("#C7FFFFFF"), 26)
        seg.setPadding(d(4), d(4), d(4), d(4))
        segM = text("Multimídia", 21, Color.WHITE)
        segC = text("CarPlay", 21, Color.WHITE)
        segM.setPadding(d(28), d(8), d(28), d(8))
        segC.setPadding(d(28), d(8), d(28), d(8))
        segM.setOnClickListener { setMode(false) }
        segC.setOnClickListener {
            setMode(true)
            openZlink()
        }
        seg.addView(segM)
        seg.addView(segC)
        val sp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        sp.topMargin = d(58)
        root.addView(seg, sp)
        setMode(false)

        // Botões laterais
        sideButton("📶", "Internet", 70) { connectInternet() }
        sideButton("🔊", "Som", 176) { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        sideButton("🎤", "Microfone", 282) { AppUtils.launch(this, AppUtils.find(apps, "Car Settings")) }

        // Cartões
        buildMapCard()
        buildMusicCard()
        buildAppsCard()
    }

    private fun sideButton(emoji: String, label: String, top: Int, action: () -> Unit) {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.VERTICAL
        b.gravity = Gravity.CENTER
        b.background = bg(Color.parseColor("#BFFFFFFF"), 26)
        b.addView(text(emoji, 34, Color.BLACK))
        b.addView(text(label, 14, SUB))
        b.setOnClickListener { action() }
        root.addView(b, lp(d(92), d(92), d(1158), d(top)))
    }

    private fun buildMapCard() {
        val card = FrameLayout(this)
        mapCar = MapCardView(this)
        card.addView(mapCar, FrameLayout.LayoutParams(MATCH, MATCH))
        val lbl = text("●  Google Maps", 17, SUB)
        lbl.background = bg(Color.parseColor("#E6FFFFFF"), 14)
        lbl.setPadding(d(12), d(4), d(12), d(4))
        card.addView(lbl, lp(WRAP, WRAP, d(14), d(12)))
        val hint = text("Toque para abrir o mapa", 18, TEXT)
        hint.background = bg(Color.parseColor("#E6FFFFFF"), 18)
        hint.setPadding(d(14), d(8), d(14), d(8))
        card.addView(hint, lp(WRAP, WRAP, d(14), d(160)))
        card.setOnClickListener { AppUtils.launch(this, AppUtils.find(apps, "Maps", "Mapas")) }
        clipRound(card, 26)
        root.addView(card, lp(d(470), d(216), d(40), d(480)))
    }

    private fun roundBtn(label: String, size: Int, primary: Boolean, action: () -> Unit): TextView {
        val b = text(label, if (primary) 24 else 20, if (primary) Color.WHITE else TEXT)
        b.gravity = Gravity.CENTER
        b.background = oval(Color.parseColor(if (primary) "#2F6FC0" else "#E6EBF5"))
        val p = LinearLayout.LayoutParams(d(size), d(size))
        p.setMargins(d(11), 0, d(11), 0)
        b.layoutParams = p
        b.setOnClickListener { action() }
        return b
    }

    private fun buildMusicCard() {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(d(20), d(18), d(20), d(18))
        card.background = bg(CARD, 26)
        card.addView(text("Música", 28, TEXT, true))
        card.addView(text("Controla o player do iPhone", 17, SUB))
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER
        row.addView(roundBtn("◀◀", 58, false) { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) })
        row.addView(roundBtn("▶ ❚❚", 74, true) { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) })
        row.addView(roundBtn("▶▶", 58, false) { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) })
        card.addView(row, LinearLayout.LayoutParams(MATCH, 0, 1f))
        clipRound(card, 26)
        root.addView(card, lp(d(380), d(216), d(528), d(480)))
    }

    private fun appTile(label: String, entry: AppEntry?, action: () -> Unit): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
        val size = d(56)
        if (entry != null) {
            val img = ImageView(this)
            img.setImageDrawable(entry.icon)
            box.addView(img, LinearLayout.LayoutParams(size, size))
        } else {
            val ph = text(label.take(1).uppercase(), 28, Color.WHITE, true)
            ph.gravity = Gravity.CENTER
            ph.background = bg(ACCENT, 16)
            box.addView(ph, LinearLayout.LayoutParams(size, size))
        }
        val t = text(label, 15, SUB)
        t.gravity = Gravity.CENTER
        t.maxLines = 1
        box.addView(t, LinearLayout.LayoutParams(WRAP, WRAP))
        box.setOnClickListener { action() }
        return box
    }

    private fun buildAppsCard() {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(d(14), d(14), d(14), d(14))
        card.background = bg(CARD, 26)

        val r1 = LinearLayout(this)
        r1.orientation = LinearLayout.HORIZONTAL
        val r2 = LinearLayout(this)
        r2.orientation = LinearLayout.HORIZONTAL

        val zlink = AppUtils.find(apps, "ZLINK")
        val chrome = AppUtils.find(apps, "Chrome")
        val maps = AppUtils.find(apps, "Maps", "Mapas")
        val yt = AppUtils.find(apps, "YouTube")
        val radio = AppUtils.find(apps, "Radio", "Rádio")

        r1.addView(appTile("ZLink", zlink) { AppUtils.launch(this, zlink) })
        r1.addView(appTile("Chrome", chrome) { AppUtils.launch(this, chrome) })
        r1.addView(appTile("Mapas", maps) { AppUtils.launch(this, maps) })
        r2.addView(appTile("YouTube", yt) { AppUtils.launch(this, yt) })
        r2.addView(appTile("Rádio", radio) { AppUtils.launch(this, radio) })

        val more = LinearLayout(this)
        more.orientation = LinearLayout.VERTICAL
        more.gravity = Gravity.CENTER
        more.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
        val dots = text("•••", 26, TEXT, true)
        dots.gravity = Gravity.CENTER
        dots.background = bg(Color.parseColor("#E6EBF5"), 16)
        more.addView(dots, LinearLayout.LayoutParams(d(56), d(56)))
        more.addView(text("Mais", 15, SUB))
        more.setOnClickListener { openDrawer() }
        r2.addView(more)

        card.addView(r1, LinearLayout.LayoutParams(MATCH, 0, 1f))
        card.addView(r2, LinearLayout.LayoutParams(MATCH, 0, 1f))
        clipRound(card, 26)
        root.addView(card, lp(d(314), d(216), d(926), d(480)))
    }

    // ---------- tela de apps e configurações ----------

    private fun buildDrawer() {
        drawer = FrameLayout(this)
        drawer.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#D3DBEE"), Color.parseColor("#EEF1F7"))
        )
        drawer.visibility = View.GONE

        val back = text("‹ Início", 22, TEXT)
        back.background = bg(Color.parseColor("#D9FFFFFF"), 22)
        back.setPadding(d(22), d(8), d(22), d(8))
        back.setOnClickListener { closeDrawer() }
        drawer.addView(back, lp(WRAP, WRAP, d(40), d(62)))
        drawer.addView(text("Todos os apps", 28, TEXT, true), lp(WRAP, WRAP, d(190), d(64)))

        val rv = RecyclerView(this)
        rv.layoutManager = GridLayoutManager(this, 5)
        adapter = AppsAdapter(apps, s) { AppUtils.launch(this, it) }
        rv.adapter = adapter
        drawer.addView(rv, lp(d(840), d(540), d(30), d(130)))

        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.background = bg(CARD, 26)
        panel.setPadding(d(18), d(18), d(18), d(18))
        panel.addView(text("Configurações", 22, SUB, true))

        fun addRow(label: String, action: () -> Unit) {
            val r = text(label, 22, TEXT)
            r.background = bg(Color.parseColor("#EEF2F9"), 16)
            r.setPadding(d(16), d(14), d(16), d(14))
            r.setOnClickListener { action() }
            val p = LinearLayout.LayoutParams(MATCH, WRAP)
            p.topMargin = d(10)
            panel.addView(r, p)
        }
        addRow("Wi-Fi") { openSettings(Settings.ACTION_WIFI_SETTINGS) }
        addRow("Bluetooth") { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        addRow("Hotspot") { openTether() }
        addRow("Equalizador") { AppUtils.launch(this, AppUtils.find(apps, "Dsp")) }
        addRow("Ajustes do carro") { AppUtils.launch(this, AppUtils.find(apps, "Car Settings")) }
        addRow("Carro original") { AppUtils.launch(this, AppUtils.find(apps, "Original Car")) }
        addRow("Sistema Android") { openSettings(Settings.ACTION_SETTINGS) }
        drawer.addView(panel, lp(d(340), d(540), d(900), d(130)))

        root.addView(drawer, FrameLayout.LayoutParams(MATCH, MATCH))
    }
}
