package com.nobreeng.painelhilux

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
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
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.TimeZone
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
    private lateinit var sideNet: SideIcon
    private lateinit var sideAud: SideIcon
    private lateinit var sideMic: SideIcon
    private lateinit var mapCard: FrameLayout
    private lateinit var musicCard: LinearLayout
    private lateinit var appsCard: LinearLayout
    private lateinit var expBtn: TextView
    private lateinit var playBtn: TextView
    private lateinit var volPanel: LinearLayout
    private lateinit var volText: TextView
    private var mapExpanded = false
    private var alertStep = 0
    private val ui = Handler(Looper.getMainLooper())
    private var netBusy = false
    private val locListener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            mapCar?.update(true, l.speed * 3.6f, if (l.hasBearing()) l.bearing else (mapCar?.bearing ?: 0f))
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) { mapCar?.update(false, 0f, 0f) }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }
    private val poll = object : Runnable {
        override fun run() {
            refreshStates()
            ui.postDelayed(this, 1500)
        }
    }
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
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION), 11)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        startGps()
    }

    private fun startGps() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.removeUpdates(locListener)
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locListener, Looper.getMainLooper())
        } catch (e: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        apps = AppUtils.listApps(this)
        adapter.update(apps)
        startGps()
        ui.post(poll)
        fixTimeZone(false)
    }

    override fun onPause() {
        try { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(locListener) } catch (e: Exception) { }
        ui.removeCallbacks(poll)
        super.onPause()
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
        if (netBusy) return
        netBusy = true
        sideNet.state = 2
        NetRoutine.run(this, { toast(it) }, { ok ->
            netBusy = false
            sideNet.state = if (ok) 1 else 0
            toast(if (ok) "Internet conectada ✔" else "Não conectou. Veja se o ponto de acesso do iPhone está ligado")
            ui.postDelayed({ if (!netBusy) sideNet.state = 0 }, 5000)
        })
    }

    // ---------- som, microfone, horário, alertas, atualização ----------

    private fun audio() = getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun refreshStates() {
        val am = audio()
        playBtn.text = if (am.isMusicActive) "❚❚" else "▶"
        volText.text = "Volume " + am.getStreamVolume(AudioManager.STREAM_MUSIC) + "/" + am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        sideMic.state = if (am.isMicrophoneMute) 3 else 0
    }

    private fun toggleVolPanel() {
        val show = volPanel.visibility != View.VISIBLE
        volPanel.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            refreshStates()
            ui.postDelayed({ volPanel.visibility = View.GONE }, 7000)
        }
    }

    private fun changeVol(up: Boolean) {
        audio().adjustStreamVolume(AudioManager.STREAM_MUSIC,
            if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        refreshStates()
    }

    private fun toggleMic() {
        val am = audio()
        try { am.isMicrophoneMute = !am.isMicrophoneMute } catch (e: Exception) { toast("Não consegui mudar o microfone") }
        refreshStates()
        toast(if (am.isMicrophoneMute) "Microfone desligado" else "Microfone ligado")
    }

    /** Com o Shizuku liberado, acerta o fuso para Fortaleza (a multimídia vem no horário da China). */
    private fun fixTimeZone(force: Boolean) {
        if (!ShellAccess.granted()) {
            if (force) toast("Ligue o Shizuku e autorize o Painel para corrigir o horário")
            return
        }
        if (!force && TimeZone.getDefault().id == "America/Fortaleza") return
        Thread {
            ShellAccess.run("settings put global auto_time_zone 0; service call alarm 3 s16 America/Fortaleza; settings put global auto_time 1")
            ui.post { if (force) toast("Horário ajustado para Fortaleza (UTC-3)") }
        }.start()
    }

    private fun testAlerts() {
        alertStep = (alertStep + 1) % 6
        for (i in 0..3) truck.setAlert(i, alertStep == 5 || alertStep == i + 1)
        toast(when (alertStep) {
            1 -> "Alerta: farol apagado"
            2 -> "Alerta: motor quente"
            3 -> "Alerta: pneu baixo"
            4 -> "Alerta: porta aberta"
            5 -> "Todos os alertas"
            else -> "Alertas desligados"
        })
    }

    private fun checkUpdate() {
        toast("Procurando versão nova…")
        Thread {
            val info = Updater.latest()
            val cur = Updater.current(this)
            ui.post {
                if (info == null) { toast("Não consegui consultar o GitHub. Veja a internet"); return@post }
                if (info.tag <= cur) { toast("Você já está na última versão (1.$cur)"); return@post }
                AlertDialog.Builder(this)
                    .setTitle("Nova versão disponível")
                    .setMessage("Versão 1." + info.tag + " (instalada: 1." + cur + "). Baixar e instalar agora?")
                    .setPositiveButton("Baixar e instalar") { _, _ -> doUpdate(info) }
                    .setNegativeButton("Agora não", null)
                    .show()
            }
        }.start()
    }

    private fun doUpdate(info: Updater.Info) {
        if (!ShellAccess.granted() && !packageManager.canRequestPackageInstalls()) {
            toast("Permita instalar apps do Painel e toque em Atualizar de novo")
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } catch (e: Exception) { }
            return
        }
        toast("Baixando a versão 1." + info.tag + "…")
        Thread {
            val f = Updater.download(this, info.url)
            if (f == null) { ui.post { toast("Falhou o download") }; return@Thread }
            val msg = Updater.install(this, f)
            ui.post { toast(msg) }
        }.start()
    }

    private fun setExpanded(v: Boolean) {
        mapExpanded = v
        fun place(view: View, l: Int, t: Int, w: Int, h: Int) {
            val p = view.layoutParams as FrameLayout.LayoutParams
            p.leftMargin = d(l); p.topMargin = d(t); p.width = d(w); p.height = d(h)
            view.layoutParams = p
        }
        if (v) {
            place(mapCard, 40, 356, 644, 340)
            place(musicCard, 702, 356, 270, 340)
            place(appsCard, 990, 356, 250, 340)
            truck.pivotX = truck.width / 2f
            truck.pivotY = 0f
            truck.animate().scaleX(0.62f).scaleY(0.62f).setDuration(220).start()
            sideNet.visibility = View.INVISIBLE; sideAud.visibility = View.INVISIBLE; sideMic.visibility = View.INVISIBLE
            volPanel.visibility = View.GONE
        } else {
            place(mapCard, 40, 480, 470, 216)
            place(musicCard, 528, 480, 380, 216)
            place(appsCard, 926, 480, 314, 216)
            truck.animate().scaleX(1f).scaleY(1f).setDuration(220).start()
            sideNet.visibility = View.VISIBLE; sideAud.visibility = View.VISIBLE; sideMic.visibility = View.VISIBLE
        }
        expBtn.text = if (v) "⤡ Recolher" else "⤢ Expandir"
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
        seg.orientation = LinearLayout.VERTICAL
        seg.background = bg(Color.parseColor("#C7FFFFFF"), 26)
        seg.setPadding(d(4), d(4), d(4), d(4))
        segM = text("Multimídia", 21, Color.WHITE)
        segC = text("CarPlay", 21, Color.WHITE)
        segM.setPadding(d(18), d(10), d(18), d(10))
        segC.setPadding(d(18), d(10), d(18), d(10))
        segM.gravity = Gravity.CENTER
        segC.gravity = Gravity.CENTER
        segM.setOnClickListener { setMode(false) }
        segC.setOnClickListener {
            setMode(true)
            openZlink()
        }
        seg.addView(segM)
        seg.addView(segC)
        root.addView(seg, lp(WRAP, WRAP, d(28), d(112)))
        setMode(false)

        // Botões laterais (só ícone)
        sideNet = sideButton(0, 76) { connectInternet() }
        sideAud = sideButton(1, 184) { toggleVolPanel() }
        sideMic = sideButton(2, 292) { toggleMic() }
        buildVolPanel()

        // Cartões
        buildMapCard()
        buildMusicCard()
        buildAppsCard()
    }

    private fun sideButton(kind: Int, top: Int, action: () -> Unit): SideIcon {
        val b = FrameLayout(this)
        b.background = bg(Color.parseColor("#BFFFFFFF"), 26)
        val ic = SideIcon(this, kind)
        b.addView(ic, FrameLayout.LayoutParams(d(64), d(64), Gravity.CENTER))
        b.setOnClickListener { action() }
        root.addView(b, lp(d(92), d(92), d(1160), d(top)))
        return ic
    }

    private fun buildVolPanel() {
        volPanel = LinearLayout(this)
        volPanel.orientation = LinearLayout.VERTICAL
        volPanel.background = bg(Color.parseColor("#F2FFFFFF"), 24)
        volPanel.setPadding(d(18), d(14), d(18), d(14))
        volPanel.visibility = View.GONE
        volText = text("Volume", 22, TEXT, true)
        volText.gravity = Gravity.CENTER
        volPanel.addView(volText, LinearLayout.LayoutParams(MATCH, WRAP))
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER
        row.addView(roundBtn("−", 56, false) { changeVol(false) })
        row.addView(roundBtn("+", 56, true) { changeVol(true) })
        volPanel.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        val eq = text("Equalizador", 20, TEXT)
        eq.gravity = Gravity.CENTER
        eq.background = bg(Color.parseColor("#EEF2F9"), 16)
        eq.setPadding(d(12), d(10), d(12), d(10))
        eq.setOnClickListener { AppUtils.launch(this, AppUtils.find(apps, "Dsp")) }
        val ep = LinearLayout.LayoutParams(MATCH, WRAP)
        ep.topMargin = d(8)
        volPanel.addView(eq, ep)
        root.addView(volPanel, lp(d(240), d(190), d(906), d(176)))
    }

    private fun buildMapCard() {
        val card = FrameLayout(this)
        mapCar = MapCardView(this)
        card.addView(mapCar, FrameLayout.LayoutParams(MATCH, MATCH))
        val lbl = text("●  GPS", 17, SUB)
        lbl.background = bg(Color.parseColor("#E6FFFFFF"), 14)
        lbl.setPadding(d(12), d(4), d(12), d(4))
        card.addView(lbl, lp(WRAP, WRAP, d(14), d(12)))

        val bar = LinearLayout(this)
        bar.gravity = Gravity.END
        expBtn = text("⤢ Expandir", 16, TEXT)
        expBtn.background = bg(Color.parseColor("#F2FFFFFF"), 16)
        expBtn.setPadding(d(14), d(7), d(14), d(7))
        expBtn.setOnClickListener { setExpanded(!mapExpanded) }
        val g = text("Abrir no Google", 16, Color.WHITE)
        g.background = bg(ACCENT, 16)
        g.setPadding(d(14), d(7), d(14), d(7))
        g.setOnClickListener { AppUtils.launch(this, AppUtils.find(apps, "Maps", "Mapas")) }
        val gp = LinearLayout.LayoutParams(WRAP, WRAP)
        gp.leftMargin = d(8)
        bar.addView(expBtn)
        bar.addView(g, gp)
        val bp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END)
        bp.topMargin = d(10)
        bp.rightMargin = d(12)
        card.addView(bar, bp)

        card.setOnClickListener { setExpanded(!mapExpanded) }
        clipRound(card, 26)
        mapCard = card
        root.addView(card, lp(d(470), d(216), d(40), d(480)))
    }

    private fun roundBtn(label: String, size: Int, primary: Boolean, action: () -> Unit): TextView {
        val b = text(label, if (primary) 24 else 20, if (primary) Color.WHITE else TEXT)
        b.gravity = Gravity.CENTER
        b.background = oval(Color.parseColor(if (primary) "#2F6FC0" else "#E6EBF5"))
        val p = LinearLayout.LayoutParams(d(size), d(size))
        p.setMargins(d(6), 0, d(6), 0)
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
        row.addView(roundBtn("◀◀", 52, false) { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) })
        playBtn = roundBtn("▶", 68, true) {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ui.postDelayed({ refreshStates() }, 700)
        }
        row.addView(playBtn)
        row.addView(roundBtn("▶▶", 52, false) { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) })
        card.addView(row, LinearLayout.LayoutParams(MATCH, 0, 1f))
        clipRound(card, 26)
        musicCard = card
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
        appsCard = card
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
        drawer.addView(back, lp(WRAP, WRAP, d(40), d(40)))

        searchBox = EditText(this)
        searchBox.hint = "Buscar app"
        searchBox.setSingleLine(true)
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_PX, d(22).toFloat())
        searchBox.setTextColor(TEXT)
        searchBox.setHintTextColor(SUB)
        searchBox.background = bg(CARD, 22)
        searchBox.setPadding(d(22), d(8), d(22), d(8))
        searchBox.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        searchBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { refreshApps() }
            override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        drawer.addView(searchBox, lp(d(520), d(52), d(190), d(38)))

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        val names = arrayOf("Todos", "★ Favoritos", "Carro", "Ocultos")
        for (i in names.indices) {
            val t = text(names[i], 20, TEXT, true)
            t.gravity = Gravity.CENTER
            t.setOnClickListener { tab = i; refreshApps() }
            val p = LinearLayout.LayoutParams(d(150), MATCH)
            p.rightMargin = d(10)
            tabs.addView(t, p)
            tabViews.add(t)
        }
        drawer.addView(tabs, lp(d(640), d(46), d(40), d(112)))

        val rv = RecyclerView(this)
        rv.layoutManager = GridLayoutManager(this, 5)
        adapter = AppsAdapter(
            apps, s,
            onClick = { AppUtils.launch(this, it) },
            onLong = { appMenu(it) },
            isFav = { favSet().contains(appKey(it)) }
        )
        rv.adapter = adapter
        drawer.addView(rv, lp(d(840), d(490), d(30), d(176)))

        val scroll = ScrollView(this)
        scroll.background = bg(CARD, 26)
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(d(18), d(16), d(18), d(16))
        scroll.addView(panel, ViewGroup.LayoutParams(MATCH, WRAP))

        fun quick(label: String, minus: () -> Unit, plus: () -> Unit) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val l = text(label, 22, TEXT, true)
            row.addView(l, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(roundBtn("−", 52, false) { minus() })
            row.addView(roundBtn("+", 52, true) { plus() })
            panel.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        panel.addView(text("Painel rápido", 22, SUB, true))
        quick("Volume", { changeVol(false) }, { changeVol(true) })
        quick("Brilho", { changeBright(-30) }, { changeBright(30) })

        panel.addView(text("Configurações", 22, SUB, true), LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = d(12) })

        fun addRow(label: String, action: () -> Unit) {
            val r = text(label, 21, TEXT)
            r.background = bg(Color.parseColor("#EEF2F9"), 16)
            r.setPadding(d(16), d(11), d(16), d(11))
            r.setOnClickListener { action() }
            val p = LinearLayout.LayoutParams(MATCH, WRAP)
            p.topMargin = d(8)
            panel.addView(r, p)
        }
        addRow("Wi-Fi") { openSettings(Settings.ACTION_WIFI_SETTINGS) }
        addRow("Bluetooth") { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        addRow("Hotspot") { openTether() }
        addRow("Equalizador") { AppUtils.launch(this, AppUtils.find(apps, "Dsp")) }
        addRow("Ajustes do carro") { AppUtils.launch(this, AppUtils.find(apps, "Car Settings")) }
        addRow("Carro original") { AppUtils.launch(this, AppUtils.find(apps, "Original Car")) }
        addRow("Sistema Android") { openSettings(Settings.ACTION_SETTINGS) }
        addRow("Atualizar versão") { checkUpdate() }
        addRow("Corrigir horário") { fixTimeZone(true) }
        addRow("Testar alertas") { closeDrawer(); testAlerts() }
        clipRound(scroll, 26)
        drawer.addView(scroll, lp(d(340), d(540), d(900), d(130)))

        root.addView(drawer, FrameLayout.LayoutParams(MATCH, MATCH))
        refreshApps()
    }

    // ---------- lista de apps: favoritos, ocultos, carro ----------

    private val prefs by lazy { getSharedPreferences("painel", MODE_PRIVATE) }
    private var tab = 0
    private val tabViews = ArrayList<TextView>()
    private lateinit var searchBox: EditText

    private fun appKey(a: AppEntry) = a.pkg + "/" + a.cls
    private fun favSet(): MutableSet<String> = HashSet(prefs.getStringSet("fav", emptySet()) ?: emptySet())
    private fun hidSet(): MutableSet<String> = HashSet(prefs.getStringSet("hid", emptySet()) ?: emptySet())

    private fun carApp(a: AppEntry): Boolean {
        val l = a.label.lowercase()
        return listOf("diagn", "360", "original car", "dsp", "car settings", "avin", "carset", "factory", "rádio", "radio")
            .any { l.contains(it) }
    }

    private fun refreshApps() {
        val q = searchBox.text.toString().trim().lowercase()
        val fav = favSet()
        val hid = hidSet()
        val base = apps.filter { q.isEmpty() || it.label.lowercase().contains(q) }
        val list = when (tab) {
            1 -> base.filter { fav.contains(appKey(it)) && !hid.contains(appKey(it)) }
            2 -> base.filter { carApp(it) && !hid.contains(appKey(it)) }
            3 -> base.filter { hid.contains(appKey(it)) }
            else -> base.filter { !hid.contains(appKey(it)) }
        }
        adapter.update(list)
        for (i in tabViews.indices) {
            val on = i == tab
            tabViews[i].background = bg(if (on) ACCENT else CARD, 20)
            tabViews[i].setTextColor(if (on) Color.WHITE else TEXT)
        }
    }

    private fun appMenu(a: AppEntry) {
        val fav = favSet()
        val hid = hidSet()
        val k = appKey(a)
        val opts = arrayOf(
            if (fav.contains(k)) "Remover dos favoritos" else "Favoritar",
            if (hid.contains(k)) "Mostrar de novo" else "Ocultar do menu"
        )
        AlertDialog.Builder(this).setTitle(a.label).setItems(opts) { _, w ->
            if (w == 0) {
                if (!fav.remove(k)) fav.add(k)
                prefs.edit().putStringSet("fav", fav).apply()
            } else {
                if (!hid.remove(k)) hid.add(k)
                prefs.edit().putStringSet("hid", hid).apply()
            }
            refreshApps()
        }.show()
    }

    private fun changeBright(delta: Int) {
        val cur = try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) } catch (e: Exception) { 128 }
        val n = (cur + delta).coerceIn(10, 255)
        Thread {
            ShellAccess.run("settings put system screen_brightness_mode 0; settings put system screen_brightness $n")
        }.start()
        toast("Brilho " + (n * 100 / 255) + "%")
    }
}
