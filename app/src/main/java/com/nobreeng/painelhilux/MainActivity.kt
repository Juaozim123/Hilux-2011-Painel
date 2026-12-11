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
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.content.ComponentName
import android.os.SystemClock
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.HapticFeedbackConstants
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
import android.speech.tts.TextToSpeech
import java.util.Locale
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
    private var osm: org.osmdroid.views.MapView? = null
    private var osmFixed = false
    private var mapZoom = 17.0
    private var mapHeading = 0f
    private var zoomKmh = 0f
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
    private lateinit var expBtn: FrameLayout
    private lateinit var expIc: MapIcon
    private lateinit var playBtn: TextView
    private lateinit var musicTitle: TextView
    private lateinit var musicArtist: TextView
    private lateinit var musicLyric: TextView
    private lateinit var musicText: LinearLayout
    private lateinit var chipLight: TextView
    private lateinit var chipRev: TextView
    private lateinit var musicFill: View
    private lateinit var limitTv: TextView
    private var speedLimit = 0
    private var limitAt = 0L
    private var limitBusy = false
    private var driveSince = 0L
    private var stopSince = 0L
    private var autoBig = false
    private var userOverride = false
    private lateinit var musicArt: ImageView
    private var artKey = ""
    private lateinit var musicRow: LinearLayout
    private lateinit var radioTag: TextView
    private lateinit var modeBtn: FrameLayout
    private lateinit var modeIc: MapIcon
    private var lyricLines: List<Lyrics.Line> = emptyList()
    private var lastTrack = ""
    private var ctrl: MediaController? = null
    private lateinit var volPanel: LinearLayout
    private lateinit var volText: TextView
    private var mapExpanded = false
    @Volatile private var freeUntil = 0L
    private var recenterBtn: TextView? = null
    private fun recenter() {
        freeUntil = 0L
        recenterBtn?.visibility = View.GONE
        val l = lastLoc ?: return
        centerCar(l)
    }

    // centro do mapa um pouco à frente do carro: o carro aparece mais embaixo e se vê mais do caminho
    private fun centerCar(l: Location) {
        val mv = osm ?: return
        val mpp = 156543.03392 * Math.cos(Math.toRadians(l.latitude)) / Math.pow(2.0, mv.zoomLevelDouble)
        val dist = (CAR_Y - 0.5) * mv.height * mpp
        val h = Math.toRadians(mapHeading.toDouble())
        val lat = l.latitude + dist * Math.cos(h) / 110540.0
        val lon = l.longitude + dist * Math.sin(h) / (111320.0 * Math.cos(Math.toRadians(l.latitude)))
        mv.controller.setCenter(org.osmdroid.util.GeoPoint(lat, lon))
    }
    private var lastLoc: Location? = null

    // movimento suave: entre um GPS e outro (1x por segundo) o mapa avança sozinho pela velocidade e rumo
    private var dispHeading = 0f
    private var fixAt = 0L
    private val frame = object : Runnable {
        override fun run() {
            val l = lastLoc
            val mv = osm
            if (l != null && mv != null && !RouteOverlay.paused && mv.visibility == View.VISIBLE) {
                val now = SystemClock.elapsedRealtime()
                var df = mapHeading - dispHeading
                while (df > 180) df -= 360
                while (df < -180) df += 360
                dispHeading = if (Math.abs(df) < 0.4f) mapHeading else (dispHeading + df * 0.18f + 360f) % 360f
                val moving = l.speed * 3.6f >= 3f
                if (moving || Math.abs(df) >= 0.4f) {
                    var dt = (now - fixAt) / 1000.0
                    if (dt > 2.5) dt = 2.5
                    val v = if (moving) l.speed.toDouble() else 0.0
                    val b = Math.toRadians((if (l.hasBearing()) l.bearing else dispHeading).toDouble())
                    val kx = 111320.0 * Math.cos(Math.toRadians(l.latitude))
                    val lat = l.latitude + v * dt * Math.cos(b) / 110540.0
                    val lon = l.longitude + v * dt * Math.sin(b) / kx
                    mv.mapOrientation = -dispHeading
                    if (now >= freeUntil) centerAt(lat, lon, mv)
                }
            }
            ui.postDelayed(this, 40)
        }
    }
    private fun centerAt(lat: Double, lon: Double, mv: org.osmdroid.views.MapView) {
        val mpp = 156543.03392 * Math.cos(Math.toRadians(lat)) / Math.pow(2.0, mv.zoomLevelDouble)
        val dist = (CAR_Y - 0.5) * mv.height * mpp
        val h = Math.toRadians(dispHeading.toDouble())
        mv.controller.setCenter(org.osmdroid.util.GeoPoint(lat + dist * Math.cos(h) / 110540.0, lon + dist * Math.sin(h) / (111320.0 * Math.cos(Math.toRadians(lat)))))
    }
    private var alertStep = 0
    private val ui = Handler(Looper.getMainLooper())
    private var netBusy = false
    private val locListener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            lastLoc = l
            fixAt = SystemClock.elapsedRealtime()
            speedTv.text = (l.speed * 3.6f).toInt().toString()
            val kmhNow = l.speed * 3.6f
            // limite de velocidade da via (OpenStreetMap)
            if (prefs.getBoolean("speedlim", true)) {
                val nowT = SystemClock.elapsedRealtime()
                if (kmhNow > 5 && !limitBusy && nowT - limitAt > 15000) {
                    limitBusy = true; limitAt = nowT
                    val la = l.latitude; val lo = l.longitude
                    Thread {
                        val v = Route.speedLimit(la, lo)
                        ui.post { limitBusy = false; speedLimit = v ?: 0; updateLimit() }
                    }.start()
                }
                speedTv.setTextColor(if (speedLimit > 0 && kmhNow > speedLimit + 3) Color.parseColor("#D93A3A") else TEXT)
            }
            // modo dirigindo: mapa grande em movimento, volta ao parar
            if (prefs.getBoolean("drive", true)) {
                val nowT = SystemClock.elapsedRealtime()
                if (kmhNow > 25) {
                    stopSince = 0L
                    if (driveSince == 0L) driveSince = nowT
                    if (!mapExpanded && !userOverride && nowT - driveSince > 4000) { autoBig = true; setExpanded(true) }
                } else if (kmhNow < 5) {
                    driveSince = 0L
                    if (stopSince == 0L) stopSince = nowT
                    if (nowT - stopSince > 10000) { userOverride = false; if (autoBig && mapExpanded) { autoBig = false; setExpanded(false) } }
                }
            }
            // mapa gira conforme o rumo e o carro fica sempre apontando para cima
            if (l.hasBearing() && l.speed * 3.6f > 4f) {
                var diff = l.bearing - mapHeading
                while (diff > 180) diff -= 360
                while (diff < -180) diff += 360
                if (Math.abs(diff) > 4f) mapHeading = (mapHeading + diff * 0.5f + 360f) % 360f
            }
            mapCar?.update(true, l.speed * 3.6f, 0f)
            osm?.let {
                // zoom dinâmico: parado/devagar bem perto (vê as entradas de pista), rápido mais aberto
                val kmh = l.speed * 3.6f
                val z = if (kmh < 25) 18.0 else if (kmh < 55) 17.0 else if (kmh < 90) 16.0 else 15.0
                if (!osmFixed || (z != mapZoom && Math.abs(kmh - zoomKmh) > 6)) { it.controller.setZoom(z); mapZoom = z; zoomKmh = kmh; osmFixed = true }
                if (SystemClock.elapsedRealtime() >= freeUntil && l.speed * 3.6f < 3f) centerCar(l)
            }
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) { mapCar?.update(false, 0f, 0f); speedTv.text = "0" }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }
    private val poll = object : Runnable {
        override fun run() {
            refreshStates()
            applyDayNight()
            syncHeadlamp()
            syncReverse()
            updateDate()
            checkReroute()
            syncDoor()
            if ((++phoneTick) % 20 == 0) pollPhone()
            if (freeUntil != 0L && SystemClock.elapsedRealtime() >= freeUntil) recenter()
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

    private var winTryAt = 0L
    private var lastAutoWin = 0L

    override fun onStop() {
        super.onStop()
        // o app do mapa abriu e o Painel saiu de cena em menos de 2,5 s: o Android o abriu em tela cheia
        if (winTryAt > 0 && SystemClock.elapsedRealtime() - winTryAt < 2500) {
            winTryAt = 0
            prefs.edit().putInt("mapwinFails", prefs.getInt("mapwinFails", 0) + 1).apply()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        HiddenApi.unseal()
        super.onCreate(savedInstanceState)
        hideBars()
        window.statusBarColor = Color.TRANSPARENT
        window.decorView.setOnSystemUiVisibilityChangeListener { v -> if (v and View.SYSTEM_UI_FLAG_FULLSCREEN == 0) ui.postDelayed({ hideBars() }, 1500) }

        Tls.install(applicationContext)
        val dm = resources.displayMetrics
        s = minOf(dm.widthPixels / 1280f, dm.heightPixels / 720f)
        apps = AppUtils.listApps(this)

        root = FrameLayout(this)
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#E6ECF8"), Color.parseColor("#EAF2EE"))
        )
        buildHome()
        buildDrawer()
        buildSettingsScreen()
        buildRadioScreen()
        val shell = FrameLayout(this)
        shellView = shell
        shell.setBackgroundColor(Color.parseColor("#E4EAF3"))
        shell.addView(root, FrameLayout.LayoutParams(MATCH, MATCH))
        val navH = d(NAV)
        root.pivotX = dm.widthPixels / 2f
        root.pivotY = 0f
        val k = (dm.heightPixels - navH) / dm.heightPixels.toFloat()
        root.scaleX = k
        root.scaleY = k
        shell.addView(buildNav(), FrameLayout.LayoutParams(MATCH, navH, Gravity.BOTTOM))
        shell.addView(buildNavHandle(), FrameLayout.LayoutParams(d(90), d(34), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        nightOverlay = View(this)
        nightOverlay.setBackgroundColor(Color.BLACK)
        nightOverlay.alpha = 0f
        nightOverlay.isClickable = false
        nightOverlay.elevation = d(40).toFloat()
        shell.addView(nightOverlay, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(shell)
        ui.postDelayed({ showWelcomeIfNeeded() }, 1800)
        applyDayNight()
        applyBackground()
        applyCards()
        ui.postDelayed(updRun, 30000)
        startPush()
        ui.post(frame)
        // lembra o último lugar: o mapa já abre onde o carro estava
        ui.postDelayed(object : Runnable { override fun run() { lastLoc?.let { prefs.edit().putFloat("lastlat", it.latitude.toFloat()).putFloat("lastlon", it.longitude.toFloat()).apply() }; ui.postDelayed(this, 30000) } }, 30000)
        startPhoneWatch()
        ui.postDelayed(memRun, 60000)
        // rota ativa continua salva: ao ligar o carro ela volta sozinha assim que o GPS pegar
        val sd = prefs.getString("route_dest", "") ?: ""
        if (sd.isNotEmpty()) {
            val sn = prefs.getString("route_name", "Destino") ?: "Destino"
            var tries = 0
            val back = object : Runnable {
                override fun run() {
                    if (routeDest.isNotEmpty()) return
                    if (lastLoc != null) showRoute(sn, sd)
                    else if (++tries < 80) ui.postDelayed(this, 3000)
                }
            }
            ui.postDelayed(back, 3000)
        }
        if (prefs.getString("bigstart", "Mapa + Hilux") == "Mapa grande") setExpanded(true)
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

    // esconde a barra e o painel de notificações do Android: só aparece a barra do painel
    private fun hideBars() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun onResume() {
        super.onResume()
        hideBars()
        // com a opção ligada, o mapa do Painel some e o Google Maps abre sozinho na posição dele
        applyMapGoogle(false)
        if (prefs.getBoolean("mapgoogle", false) && SystemClock.elapsedRealtime() - lastAutoWin > 20000) {
            lastAutoWin = SystemClock.elapsedRealtime()
            ui.postDelayed({
                try { launchPkg(navEntry()?.pkg ?: "com.google.android.apps.maps") } catch (e: Exception) { }
            }, 900)
        }
        if (listenerOk()) try { NotificationListenerService.requestRebind(ComponentName(this, MusicListener::class.java)) } catch (e: Exception) { }
        apps = AppUtils.listApps(this)
        adapter.update(apps)
        startGps()
        ui.post(poll)
        ui.post(lyricTick)
        osm?.onResume()
        fixTimeZone(false)
    }

    override fun onPause() {
        osm?.onPause()
        try { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(locListener) } catch (e: Exception) { }
        ui.removeCallbacks(poll)
        ui.removeCallbacks(lyricTick)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Botão Home: volta para a tela inicial
        closeSettingsScreen()
        if (drawerOpen) closeDrawer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (qsOv != null) { closeQs(); return }
        if (setOpen) closeSettingsScreen() else if (drawerOpen) closeDrawer()
        // launcher: não fecha
    }

    // ---------- puxar de cima: central rápida do Painel (no lugar da cortina preta do Android) ----------
    private var topDrag = false
    private var qsOv: FrameLayout? = null

    private fun collapseSystem() {
        try {
            val sb = getSystemService("statusbar")
            val c = Class.forName("android.app.StatusBarManager")
            try { c.getMethod("collapsePanels").invoke(sb) } catch (e: Exception) { c.getMethod("collapse").invoke(sb) }
        } catch (e: Throwable) { }
        try { sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)) } catch (e: Exception) { }
    }

    private fun closeQs() {
        val ov = qsOv ?: return
        qsOv = null
        val panel = ov.getChildAt(0)
        panel.animate().translationY(-panel.height.toFloat() - d(20)).setDuration(180).withEndAction { (ov.parent as? ViewGroup)?.removeView(ov) }.start()
        ov.animate().alpha(0f).setDuration(180).start()
    }

    private fun openQs() {
        if (qsOv != null) return
        val host = findViewById<ViewGroup>(android.R.id.content)
        val ov = FrameLayout(this)
        ov.setBackgroundColor(Color.parseColor("#80101826"))
        ov.isClickable = true
        ov.setOnClickListener { closeQs() }
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        val gd = GradientDrawable(); gd.setColor(Color.WHITE)
        val r = d(30).toFloat(); gd.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        panel.background = gd
        panel.elevation = d(12).toFloat()
        panel.setPadding(d(30), d(24), d(30), d(18))
        panel.isClickable = true

        // cabeçalho: hora, data e fechar
        val head = LinearLayout(this); head.gravity = Gravity.CENTER_VERTICAL
        val clk = android.widget.TextClock(this)
        clk.format24Hour = "HH:mm"; clk.format12Hour = "HH:mm"; clk.textSize = 34f; clk.setTypeface(null, Typeface.BOLD); clk.setTextColor(TEXT)
        head.addView(clk)
        val dt = text("", 20, SUB)
        dt.text = java.text.SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR")).format(java.util.Date()).replaceFirstChar { it.uppercase() }
        head.addView(dt, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = d(18) })
        val cl = text("Fechar ︿", 20, SUB, true)
        cl.setPadding(d(16), d(10), d(16), d(10))
        cl.setOnClickListener { closeQs() }
        head.addView(cl)
        panel.addView(head)

        // atalhos grandes (alvos fáceis de tocar com o carro andando)
        val tiles = LinearLayout(this); tiles.gravity = Gravity.CENTER
        fun tile(kind: Int, label: String, act: () -> Unit) {
            val t = LinearLayout(this); t.orientation = LinearLayout.VERTICAL; t.gravity = Gravity.CENTER
            t.background = bg(Color.parseColor("#EEF2F9"), 24)
            val ic = RailIcon(this, kind); ic.tint = ACCENT
            t.addView(ic, LinearLayout.LayoutParams(d(36), d(36)))
            val tx = text(label, 18, TEXT, true); tx.gravity = Gravity.CENTER
            t.addView(tx, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = d(6) })
            t.setOnClickListener { act() }
            tiles.addView(t, LinearLayout.LayoutParams(0, d(104), 1f).also { it.leftMargin = d(6); it.rightMargin = d(6) })
        }
        tile(5, "Wi-Fi") { closeQs(); openSettings(Settings.ACTION_WIFI_SETTINGS) }
        tile(9, "Bluetooth") { closeQs(); openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        tile(19, if (isNight) "Dia" else "Noite") {
            val nx = if (isNight) "Dia" else "Noite"
            prefs.edit().putString("daynight", nx).apply(); applyDayNight(); toast("Modo " + nx.lowercase()); closeQs()
        }
        tile(12, "Apps") { closeQs(); openDrawer() }
        tile(1, "Ajustes") { closeQs(); openSettingsScreen() }
        panel.addView(tiles, LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = d(16) })

        fun slider(label: String, minus: () -> Unit, plus: () -> Unit) {
            val row = LinearLayout(this); row.gravity = Gravity.CENTER_VERTICAL
            row.addView(text(label, 22, TEXT, true), LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(roundBtn("−", 56, false) { minus() })
            row.addView(roundBtn("+", 56, true) { plus() })
            panel.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = d(12) })
        }
        slider("Volume", { changeVol(false) }, { changeVol(true) })
        slider("Brilho", { changeBright(-30) }, { changeBright(30) })

        // atalhos em texto
        val row2 = LinearLayout(this); row2.gravity = Gravity.CENTER
        fun pill(label: String, act: () -> Unit) {
            val p = text(label, 19, TEXT, true); p.gravity = Gravity.CENTER
            p.background = bg(Color.parseColor("#EEF2F9"), 22)
            p.setPadding(d(20), d(14), d(20), d(14))
            p.setOnClickListener { act() }
            row2.addView(p, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = d(5); it.rightMargin = d(5) })
        }
        pill("Hotspot") { closeQs(); openTether() }
        pill("Equalizador") { closeQs(); AppUtils.launch(this, AppUtils.find(apps, "Dsp")) }
        pill("Carro") { closeQs(); AppUtils.launch(this, AppUtils.find(apps, "Car Settings")) }
        pill("Ferramentas") { closeQs(); startActivity(Intent(this, ToolsActivity::class.java)) }
        panel.addView(row2, LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = d(14) })

        // arrastar para cima fecha
        var y0 = 0f
        panel.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y0 = e.rawY; false }
                MotionEvent.ACTION_UP -> { if (e.rawY - y0 < -d(50)) closeQs(); false }
                else -> false
            }
        }
        ov.addView(panel, FrameLayout.LayoutParams(d(1000), WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        host.addView(ov, ViewGroup.LayoutParams(MATCH, MATCH))
        qsOv = ov
        panel.translationY = -d(520).toFloat()
        ov.alpha = 0f
        panel.animate().translationY(0f).setDuration(200).start()
        ov.animate().alpha(1f).setDuration(200).start()
        collapseSystem()
    }

    // ---------- gestos: deslizar para a esquerda abre a tela de apps ----------

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                topDrag = ev.rawY < d(46) && qsOv == null
                skipSwipe = !drawerOpen && truck.hasFrames() &&
                    truck.visibility == View.VISIBLE && inView(truck, ev.rawX, ev.rawY)
            }
            MotionEvent.ACTION_MOVE -> {
                if (topDrag && ev.rawY - downY > d(40)) {
                    topDrag = false
                    openQs()
                    for (t in longArrayOf(60, 200, 450, 900)) ui.postDelayed({ collapseSystem() }, t)
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                val ddy = ev.rawY - downY
                val hh = resources.displayMetrics.heightPixels
                if (abs(ev.rawX - downX) < abs(ddy) && !setOpen) {
                    // arrastar para cima a partir da borda de baixo mostra a barra; para baixo na barra esconde
                    if (navHidden && downY > hh - d(70) && ddy < -d(50)) setNavHidden(false)
                    else if (!navHidden && downY > hh - d(NAV) && ddy > d(50)) setNavHidden(true)
                }
                if (!skipSwipe) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > abs(dy) * 1.5f && abs(dx) > root.width * 0.1f) {
                        if (setOpen) { if (dx > 0) closeSettingsScreen() } else if (dx < 0 && !drawerOpen) { if (prefs.getBoolean("swipe", true)) openDrawer() }
                        else if (dx > 0 && drawerOpen) closeDrawer()
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    // ---------- dia e noite: Automático (por horário), Dia ou Noite ----------
    private lateinit var nightOverlay: View
    private var shellView: FrameLayout? = null
    private var isNight = false

    // O aparelho (XY) grava o estado do farol em Settings.System "Headlamp" (visto no diagnóstico)
    private var lastHead: Boolean? = null
    private lateinit var reverseTag: TextView

    // Marcha à ré: o aparelho (XY) liga sys.xy.backcar.status = 1 quando a ré é engatada
    private fun sysProp(k: String): String? {
        try {
            val c = Class.forName("android.os.SystemProperties")
            return c.getMethod("get", String::class.java, String::class.java).invoke(null, k, "") as String
        } catch (e: Throwable) { }
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("getprop", k))
            p.inputStream.bufferedReader().readText().trim()
        } catch (e: Throwable) { null }
    }

    private fun syncReverse() {
        val on = PainelCfg.state(this, "Marcha ré") ?: (sysProp("sys.xy.backcar.status") == "1")
        reverseTag.visibility = if (on) View.VISIBLE else View.GONE
        chipRev.setTextColor(if (on) Color.WHITE else SUB)
        chipRev.background = bg(if (on) Color.parseColor("#D93A3A") else Color.parseColor("#EEF2F8"), 14)
    }

    private fun headlamp(): Boolean? {
        PainelCfg.state(this, "Farol baixo")?.let { return it }
        val v = try { Settings.System.getString(contentResolver, "Headlamp") } catch (e: Exception) { null } ?: return null
        return v == "1" || v.equals("true", true)
    }

    private var lastDoor: Boolean? = null
    private fun syncDoor() {
        val d = PainelCfg.state(this, "Porta do motorista") ?: return
        if (d != lastDoor) {
            lastDoor = d
            truck.setAlert(3, d)
            if (d) speak("Atenção. Porta aberta.")
        }
    }

    private fun syncHeadlamp() {
        val h = headlamp() ?: return
        if (h != lastHead) {
            lastHead = h
            truck.lightsOn = h
            chipLight.setTextColor(if (h) Color.WHITE else SUB)
            chipLight.background = bg(if (h) Color.parseColor("#E0A526") else Color.parseColor("#EEF2F8"), 14)
        }
    }

    private fun applyDayNight() {
        val mode = prefs.getString("daynight", "Farol") ?: "Farol"
        val night = when (mode) {
            "Dia" -> false
            "Noite" -> true
            "Farol" -> {
                // só escurece com o farol aceso E depois das 18h (de dia a tela fica clara)
                val h = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("America/Fortaleza"))
                    .get(java.util.Calendar.HOUR_OF_DAY)
                (h < 5 || h >= 18) && (headlamp() ?: true)
            }
            else -> {
                val h = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("America/Fortaleza"))
                    .get(java.util.Calendar.HOUR_OF_DAY)
                h < 5 || h >= 18
            }
        }
        val dim = when (prefs.getString("nightdim", "Leve")) { "Nenhum" -> 0f; "Leve" -> 0.10f; "Médio" -> 0.22f; else -> 0.38f }
        val target = if (night) dim else 0f
        if (night == isNight && nightOverlay.alpha == target) return
        isNight = night
        nightOverlay.animate().alpha(target).setDuration(600).start()
    }

    private fun inView(v: View, x: Float, y: Float): Boolean {
        val r = Rect()
        v.getGlobalVisibleRect(r)
        return r.contains(x.toInt(), y.toInt())
    }

    // ---------- ajudantes de desenho ----------

    private fun d(v: Number): Int = (v.toFloat() * s).toInt()

    // coordenadas da prévia (barra de baixo de 60 px) convertidas para o palco do app
    private fun fx(x: Number) = 640f + (x.toFloat() - 640f) * 1.0909f
    private fun fy(y: Number) = y.toFloat() * 1.0909f
    private fun fl(l: Number) = l.toFloat() * 1.0909f
    private fun pv(x: Number, y: Number, w: Number, h: Number): FrameLayout.LayoutParams = lp(d(fl(w)), d(fl(h)), d(fx(x)), d(fy(y)))

    private lateinit var dateTv: TextView
    private lateinit var chipPhone: TextView

    // bateria do celular, enviada pelo Bluetooth (o mesmo dado que o CarPlay mostra)
    private val phoneHist = ArrayList<Pair<Long, Int>>()
    private var btProxies = ArrayList<android.bluetooth.BluetoothProfile>()
    private var phoneLast = 0L
    private fun showPhone(pct: Int, name: String?) {
        val now = SystemClock.elapsedRealtime()
        phoneLast = now
        phoneHist.add(now to pct)
        phoneHist.removeAll { now - it.first > 20 * 60000 }
        val low = phoneHist.minOf { it.second }
        val charging = pct > low || (pct >= 100 && phoneHist.size > 1)
        chipPhone.text = (if (charging) "⚡ " else "📱 ") + pct + "%"
        chipPhone.setTextColor(if (charging) Color.parseColor("#1F9D55") else if (pct <= 15) Color.parseColor("#D93A3A") else SUB)
        chipPhone.visibility = View.VISIBLE
    }
    private fun levelOf(dv: android.bluetooth.BluetoothDevice): Int {
        return try { dv.javaClass.getMethod("getBatteryLevel").invoke(dv) as Int } catch (e: Throwable) { -1 }
    }
    private fun pollPhone() {
        try {
            val ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter() ?: return
            if (!ad.isEnabled) { chipPhone.visibility = View.GONE; return }
            var any = false
            for (p in btProxies) for (dv in p.connectedDevices) {
                any = true
                val l = levelOf(dv)
                if (l in 0..100) showPhone(l, dv.name)
            }
            if (!any && SystemClock.elapsedRealtime() - phoneLast > 5 * 60000) chipPhone.visibility = View.GONE
        } catch (e: Throwable) { }
    }
    private fun startPhoneWatch() {
        try {
            val ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter() ?: return
            for (id in intArrayOf(11, 16, 1, 2)) {
                try {
                    ad.getProfileProxy(this, object : android.bluetooth.BluetoothProfile.ServiceListener {
                        override fun onServiceConnected(profile: Int, proxy: android.bluetooth.BluetoothProfile) { btProxies.add(proxy); ui.post { pollPhone() } }
                        override fun onServiceDisconnected(profile: Int) { }
                    }, id)
                } catch (e: Throwable) { }
            }
            val f = android.content.IntentFilter()
            f.addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
            f.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            f.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED)
            registerReceiver(object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: Intent) {
                    if (i.action == "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED") {
                        val l = i.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
                        if (l in 0..100) showPhone(l, null)
                    } else ui.postDelayed({ pollPhone() }, 2500)
                }
            }, f)
        } catch (e: Throwable) { }
    }
    private lateinit var navVolTv: TextView

    private fun updateDate() {
        try {
            val f = java.text.SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR"))
            f.timeZone = java.util.TimeZone.getTimeZone("America/Fortaleza")
            val t = f.format(java.util.Date()).replace("-feira", "")
            dateTv.text = t.replaceFirstChar { it.uppercase() }
        } catch (e: Exception) { }
    }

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
        val act = if (RadioPlayer.active) RadioPlayer.playing else am.isMusicActive
        playBtn.text = if (act) "❚❚" else "▶"
        if (::modeIc.isInitialized) {
            val rd = RadioPlayer.active
            modeIc.kind = if (rd) 5 else 6
            modeIc.tint = if (rd) Color.parseColor("#2F6FC0") else Color.parseColor("#D98314")
            modeBtn.background = oval(Color.parseColor(if (rd) "#E6EEFA" else "#FFF1DC"))
            modeBtn.contentDescription = if (rd) "Voltar para a música" else "Ouvir rádio"
            modeIc.invalidate()
        }
        navPlay.kind = if (act) 14 else 11
        navPlay.invalidate()
        navSub.text = if (am.isMusicActive) "Tocando" else "Parado"
        refreshMusic()
        volText.text = "Volume " + am.getStreamVolume(AudioManager.STREAM_MUSIC) + "/" + am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        sideMic.state = if (am.isMicrophoneMute) 3 else 0
        if (::navVolTv.isInitialized) navVolTv.text = am.getStreamVolume(AudioManager.STREAM_MUSIC).toString()
    }

    // ---------- música de verdade (título, artista e letra) ----------
    private fun listenerOk(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(packageName)
    }

    private fun activeController(): MediaController? {
        if (!listenerOk()) return null
        return try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val l = msm.getActiveSessions(ComponentName(this, MusicListener::class.java))
            l.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: l.firstOrNull()
        } catch (e: Exception) { null }
    }

    /** Estação vizinha nos favoritos (dir = 1 próxima, -1 anterior). */
    private fun radioStep(dir: Int) {
        val f = radioScreen.favorites()
        if (f.isEmpty()) { toast("Salve estações favoritas no Rádio para trocar por aqui"); return }
        val cur = RadioPlayer.current.removePrefix("Sem sinal: ")
        val i = f.indexOfFirst { it.name == cur }
        val n = f[((if (i < 0) 0 else i + dir) % f.size + f.size) % f.size]
        RadioPlayer.play(n.name, n.url)
    }

    /** Pausa qualquer outro player que esteja tocando (a última escolha vence). */
    private fun pauseOthers() {
        var done = false
        try {
            if (listenerOk()) {
                val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                for (c in msm.getActiveSessions(ComponentName(this, MusicListener::class.java)))
                    if (c.playbackState?.state == PlaybackState.STATE_PLAYING) { c.transportControls.pause(); done = true }
            }
        } catch (e: Exception) { }
        if (!done && audio().isMusicActive) sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
    }

    private fun otherPlaying(): Boolean = try {
        listenerOk() && (getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager)
            .getActiveSessions(ComponentName(this, MusicListener::class.java)).any { it.playbackState?.state == PlaybackState.STATE_PLAYING }
    } catch (e: Exception) { false }

    private fun refreshMusic() {
        // outro player começou a tocar depois do rádio: ele passa a valer e o rádio para
        if (RadioPlayer.active && RadioPlayer.playing && SystemClock.elapsedRealtime() - RadioPlayer.startedAt > 3500 && otherPlaying()) RadioPlayer.stop()
        if (RadioPlayer.active) {
            ctrl = null
            val nm = RadioPlayer.current.removePrefix("Sem sinal: ")
            musicTitle.text = nm
            musicArtist.text = if (RadioPlayer.current.startsWith("Sem sinal")) "Rádio · sem sinal" else if (RadioPlayer.playing) "Rádio · ao vivo" else "Rádio · pausado"
            val fq = Regex("\\d{2,3}[.,]\\d").find(nm)?.value?.replace(',', '.')
            radioTag.text = if (fq != null) "FM  $fq" else "AO VIVO"
            radioTag.visibility = View.VISIBLE
            (musicFill.parent as? View)?.visibility = View.GONE
            musicLyric.visibility = View.GONE
            musicLyric.text = ""
            navTitle.text = nm
            navSub.text = musicArtist.text
            lyricLines = emptyList(); lastTrack = "radio"
            if (artKey != "radio") { artKey = "radio"; musicArt.setImageDrawable(RadioArt()) }
            val lpf = musicFill.layoutParams
            if (lpf.width != 0) { lpf.width = 0; musicFill.layoutParams = lpf }
            return
        }
        if (artKey == "radio") artKey = ""
        radioTag.visibility = View.GONE
        (musicFill.parent as? View)?.visibility = View.VISIBLE
        musicLyric.visibility = View.VISIBLE
        val c = activeController()
        ctrl = c
        if (c == null) {
            val lo = listenerOk()
            val on = audio().isMusicActive
            musicTitle.text = if (on) "Tocando agora" else "Música"
            musicArtist.text = if (lo) (if (on) "Player sem informações" else "Nenhum player ativo") else (if (on) "Toque aqui para ver título e letra" else "Toque aqui para liberar a música")
            musicLyric.text = ""
            navTitle.text = musicTitle.text
            lyricLines = emptyList(); lastTrack = ""
            if (artKey != "note") { artKey = "note"; musicArt.setImageDrawable(NoteArt()) }
            return
        }
        val md = c.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        musicTitle.text = if (title.isEmpty()) "Música" else title
        musicArtist.text = if (artist.isEmpty()) (if (playing) "Tocando" else "Parado") else artist
        navTitle.text = if (title.isEmpty()) "Música" else title
        navSub.text = if (artist.isEmpty()) (if (playing) "Tocando" else "Parado") else artist
        val key = "$artist|$title"
        if (key != artKey) {
            artKey = key
            var bmp: Bitmap? = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            if (bmp == null) {
                val uri = md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) ?: md?.getString(MediaMetadata.METADATA_KEY_ART_URI) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                if (uri != null) try { contentResolver.openInputStream(Uri.parse(uri))?.use { bmp = android.graphics.BitmapFactory.decodeStream(it) } } catch (e: Exception) { }
            }
            if (bmp != null) musicArt.setImageBitmap(bmp) else musicArt.setImageDrawable(NoteArt())
        }
        if (key != lastTrack) {
            lastTrack = key
            lyricLines = emptyList()
            musicLyric.text = ""
            if (title.isNotEmpty() && artist.isNotEmpty() && prefs.getBoolean("lyrics", true)) {
                Thread {
                    val l = Lyrics.fetch(artist, title)
                    ui.post { if (lastTrack == key) lyricLines = l }
                }.start()
            }
        }
    }

    private val lyricTick = object : Runnable {
        override fun run() {
            val c = ctrl
            val st = c?.playbackState
            if (c != null && st != null) {
                var pos = st.position
                if (st.state == PlaybackState.STATE_PLAYING) pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
                val dur = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                val par = musicFill.parent as? View
                val fw = if (dur > 0 && par != null && par.width > 0) (par.width * (pos.toFloat() / dur).coerceIn(0f, 1f)).toInt() else 0
                val lpf = musicFill.layoutParams
                if (lpf.width != fw) { lpf.width = fw; musicFill.layoutParams = lpf }
                if (lyricLines.isNotEmpty()) musicLyric.text = Lyrics.at(lyricLines, pos)
            }
            ui.postDelayed(this, 500)
        }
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
        val say = when (alertStep) {
            1 -> "Atenção. Farol apagado."
            2 -> "Atenção. Motor quente."
            3 -> "Atenção. Pneu com pressão baixa."
            4 -> "Atenção. Porta aberta."
            5 -> "Atenção. Vários alertas."
            else -> ""
        }
        if (say.isNotEmpty()) speak(say)
    }

    // ---------- voz do GPS ----------
    private fun openTtsSettings() {
        val tries = listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent().setClassName("com.android.settings", "com.android.settings.Settings\$TextToSpeechSettingsActivity"),
            Intent().setClassName("com.android.settings", "com.android.settings.tts.TextToSpeechSettings"),
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_LOCALE_SETTINGS),
            Intent(Settings.ACTION_SETTINGS))
        for (i in tries) { try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); return } catch (e: Exception) { } }
        toast("Abra Ajustes > Idiomas > Saída de texto para fala")
    }

    private fun voiceHelp(name: String, pkg: String, steps: String) {
        AlertDialog.Builder(this).setTitle("Voz do $name em português").setMessage(steps)
            .setPositiveButton("Abrir o $name") { _, _ ->
                (packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } ?: toast("$name não encontrado"))
            }
            .setNeutralButton("Idioma do Android") { _, _ -> try { startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { openTtsSettings() } }
            .setNegativeButton("Fechar", null).show()
    }

    private fun testVoice() {
        var t: TextToSpeech? = null
        t = TextToSpeech(applicationContext) { st ->
            val tt = t ?: return@TextToSpeech
            if (st != TextToSpeech.SUCCESS) { toast("O Android não tem motor de voz instalado"); return@TextToSpeech }
            val r = tt.isLanguageAvailable(Locale("pt", "BR"))
            if (r < TextToSpeech.LANG_AVAILABLE) {
                AlertDialog.Builder(this).setTitle("Falta a voz em português")
                    .setMessage("Este motor de voz não tem português (Brasil). Instale a voz e tente de novo.")
                    .setPositiveButton("Instalar voz") { _, _ ->
                        try { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { openTtsSettings() }
                    }.setNegativeButton("Fechar", null).show()
                tt.shutdown()
            } else {
                tt.setLanguage(Locale("pt", "BR"))
                tt.speak("Siga em frente por quinhentos metros e vire à direita", TextToSpeech.QUEUE_FLUSH, null, "teste")
                toast("Se a voz falou em português, o Android está certo. Se o Maps ainda fala inglês, troque no próprio Maps.")
            }
        }
    }

    // ---------- aviso por voz ----------
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsPending: String? = null

    private fun speak(t: String, force: Boolean = false) {
        if (!force && !prefs.getBoolean("voice", true)) return
        if (tts == null) {
            ttsPending = t
            tts = TextToSpeech(applicationContext) { st ->
                if (st == TextToSpeech.SUCCESS) {
                    tts?.setLanguage(Locale("pt", "BR"))
                    ttsReady = true
                    val p = ttsPending
                    ttsPending = null
                    if (p != null) tts?.speak(p, TextToSpeech.QUEUE_FLUSH, null, "painel")
                }
            }
        } else if (ttsReady) {
            tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "painel")
        }
    }

    override fun onDestroy() {
        try { tts?.shutdown() } catch (e: Exception) { }
        pushOn = false
        super.onDestroy()
    }

    // ---------- tutorial e novidades ----------
    private val NEWS_VER = "2026.12.08"

    private fun showWelcomeIfNeeded() {
        if (isFinishing) return
        try {
            val ob = getSharedPreferences("diag", MODE_PRIVATE).getString("build", null)
            if (ob != null && ob != android.os.Build.DISPLAY) toast("O sistema da multimídia mudou. Refaça o diagnóstico em Ajustes.")
        } catch (e: Exception) { }
        val seen = prefs.getString("news_ver", null)
        if (!prefs.getBoolean("tour_done", false) && seen == null) { showTour(0); return }
        if (seen != NEWS_VER) showNews()
    }

    private fun endTour() {
        prefs.edit().putBoolean("tour_done", true).putString("news_ver", NEWS_VER).apply()
    }

    private fun showTour(i: Int) {
        val steps = arrayOf(
            "Rádio" to "Toque no atalho laranja da barra de baixo. Busque emissoras e toque na ☆ para favoritar. A lista fica salva e a rádio continua tocando com a tela fechada.",
            "Menu de apps" to "Toque no botão verde da barra de baixo. Segure um app para favoritar, ocultar ou fixar na barra de atalhos.",
            "Configurações" to "Toque na engrenagem. Cada item tem um botão ? que explica para que serve. Em Dispositivo você escolhe se os alertas falam em voz alta."
        )
        val last = i == steps.size - 1
        AlertDialog.Builder(this)
            .setTitle("Bem-vindo · " + steps[i].first)
            .setMessage(steps[i].second)
            .setCancelable(false)
            .setPositiveButton(if (last) "Começar" else "Próximo") { _, _ -> if (last) endTour() else showTour(i + 1) }
            .setNegativeButton("Pular") { _, _ -> endTour() }
            .show()
    }

    private fun showNews() {
        val done = { prefs.edit().putString("news_ver", NEWS_VER).apply() }
        AlertDialog.Builder(this)
            .setTitle("O que mudou")
            .setMessage("• Botão início com ícone de casa, que funciona com o rádio aberto\n• O rádio guarda as últimas emissoras buscadas\n• No menu de apps, segure um app e escolha Fixar na barra de atalhos\n• Os alertas podem falar em voz alta (Ajustes › Dispositivo › OBD)\n• Tutorial e novidades em Ajustes › Sobre")
            .setPositiveButton("Entendi") { _, _ -> done() }
            .setOnCancelListener { done() }
            .show()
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

    // ---------- atualização sozinha em segundo plano ----------
    private var updBusy = false
    private var phoneTick = 0
    private val updRun = Runnable { autoUpdate() }

    // memória automática: se a RAM livre ficar abaixo de ~18%, fecha o que está escondido em segundo plano
    private val memRun = object : Runnable {
        override fun run() {
            try {
                if (getSharedPreferences("painel", MODE_PRIVATE).getBoolean("memguard", false)) {
                    Thread {
                        try {
                            val m = java.io.File("/proc/meminfo").readLines().associate { it.substringBefore(":") to (it.substringAfter(":").trim().split(" ")[0].toLongOrNull() ?: 0L) }
                            val tot = m["MemTotal"] ?: 0L; val av = m["MemAvailable"] ?: 0L
                            if (ShellAccess.granted()) { if (tot > 0 && av * 100 / tot < 18) ShellAccess.run("am kill-all") }
                            else if (tot > 0 && av * 100 / tot < 25) Limpeza.killBackground(this@MainActivity)
                        } catch (e: Exception) { }
                    }.start()
                }
            } catch (e: Exception) { }
            ui.postDelayed(this, 120000)
        }
    }

    // aviso instantâneo de versão nova: o GitHub Actions publica no ntfy.sh ao terminar a compilação
    // e o painel, com uma conexão aberta, confere e instala na hora (sem esperar o relógio)
    @Volatile private var pushOn = false
    private fun startPush() {
        if (pushOn) return
        pushOn = true
        Thread {
            while (pushOn) {
                try {
                    val since = prefs.getString("pushid", "") ?: ""
                    val u = "https://ntfy.sh/%s/json" + (if (since.isNotEmpty()) "?since=" + since else "")
                    val c = java.net.URL(String.format(u, "painelhilux-fce9b92fb96bca7f")).openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 10000
                    c.readTimeout = 120000
                    c.setRequestProperty("User-Agent", "PainelHilux/1.0")
                    c.inputStream.bufferedReader().use { r ->
                        while (pushOn) {
                            val ln = r.readLine() ?: break
                            if (ln.contains("\"event\":\"message\"")) {
                                val id = Regex("\"id\":\"([^\"]+)\"").find(ln)?.groupValues?.get(1)
                                if (id != null) prefs.edit().putString("pushid", id).apply()
                                ui.post { updLog("aviso de versão nova recebido"); ui.removeCallbacks(updRun); ui.post(updRun) }
                            }
                        }
                    }
                } catch (e: Exception) { }
                try { Thread.sleep(15000) } catch (e: Exception) { }
            }
        }.start()
    }

    private fun carMoving() = (lastLoc?.speed ?: 0f) * 3.6f > 5f

    private fun updLog(t: String) {
        val h = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())
        prefs.edit().putString("updstat", h + " " + t).apply()
    }

    private fun autoUpdate() {
        var next = 20L * 60 * 1000
        try {
            if (!prefs.getBoolean("autoupd", true)) { updLog("desligada"); return }
            if (updBusy) return
            if (carMoving()) { next = 3L * 60 * 1000; updLog("carro andando, espera parar"); return }
            updBusy = true
            Thread {
                try {
                    val cur = Updater.current(this)
                    val info = Updater.latest()
                    if (info == null) { updLog("sem internet / GitHub não respondeu"); return@Thread }
                    if (info.tag <= cur) { updLog("em dia (1." + cur + ")"); return@Thread }
                    val fails = prefs.getInt("updfail_" + info.tag, 0)
                    if (fails >= 4) { updLog("1." + info.tag + " falhou 4 vezes: use Atualizar versão"); return@Thread }
                    if (!ShellAccess.granted() && !packageManager.canRequestPackageInstalls()) {
                        updLog("falta permitir 'Instalar apps desconhecidos'")
                        ui.post {
                            if (!prefs.getBoolean("upd_perm_asked", false)) {
                                prefs.edit().putBoolean("upd_perm_asked", true).apply()
                                toast("Para atualizar sozinho, permita instalar apps do Painel (só uma vez)")
                                try { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) } catch (e: Exception) { }
                            }
                        }
                        return@Thread
                    }
                    updLog("baixando 1." + info.tag)
                    val f = Updater.download(this, info.url)
                    if (f == null) { prefs.edit().putInt("updfail_" + info.tag, fails + 1).apply(); updLog("falha ao baixar 1." + info.tag); return@Thread }
                    if (carMoving()) { updLog("baixou, espera o carro parar"); next = 3L * 60 * 1000; return@Thread }
                    ui.post { toast("Atualizando o painel para a versão 1." + info.tag + "…") }
                    val msg = Updater.install(this, f)
                    if (msg.startsWith("Não")) prefs.edit().putInt("updfail_" + info.tag, fails + 1).apply()
                    updLog(msg)
                    ui.post { toast(msg) }
                } catch (e: Exception) {
                    updLog("erro: " + (e.message ?: e.javaClass.simpleName).take(40))
                } finally { updBusy = false }
            }.start()
        } finally { ui.removeCallbacks(updRun); ui.postDelayed(updRun, next) }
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
            place(mapCard, 25, 57, 870, 598)
            place(heroCard, 910, 57, 345, 240)
            place(truck, 914, 66, 337, 176)
            place(cpPanel, 910, 57, 345, 240)
            volPanel.visibility = View.GONE
        } else {
            place(mapCard, 25, 57, 738, 598)
            place(heroCard, 781, 57, 475, 338)
            place(truck, 785, 84, 467, 250)
            place(cpPanel, 781, 57, 475, 338)
        }
        applyCards()
        expIc.kind = if (v) 2 else 1; expIc.invalidate()
        expBtn.contentDescription = if (v) "Recolher" else "Expandir"
    }

    private fun vis(key: String, def: Boolean = true) = if (prefs.getBoolean(key, def)) View.VISIBLE else View.GONE

    // Cartão de música no canto de baixo à direita (igual à prévia)
    private fun layoutMusic() {
        val p = musicCard.layoutParams as FrameLayout.LayoutParams
        val big = mapExpanded
        if (big) { p.leftMargin = d(910); p.topMargin = d(313); p.width = d(345); p.height = d(342) }
        else { p.leftMargin = d(781); p.topMargin = d(412); p.width = d(475); p.height = d(242) }
        musicCard.layoutParams = p
        val px = TypedValue.COMPLEX_UNIT_PX
        musicTitle.setTextSize(px, d(if (big) 27 else 31).toFloat())
        musicArtist.setTextSize(px, d(if (big) 19 else 21).toFloat())
        musicLyric.setTextSize(px, d(if (big) 22 else 17).toFloat())
        musicLyric.maxLines = if (big) 4 else 1
        val ap = musicArt.layoutParams as LinearLayout.LayoutParams
        ap.width = d(if (big) 84 else 112); ap.height = ap.width
        musicArt.layoutParams = ap
    }

    private fun applyCards() {
        if (mapExpanded) {
            speedCard.visibility = View.GONE
            musicCard.visibility = View.VISIBLE
        } else {
            speedCard.visibility = vis("show_speed")
            musicCard.visibility = vis("show_music")
        }
        layoutMusic()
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
        RouteOverlay.paused = true
        // abre na hora com a lista que já está em memória; a conferência de apps novos roda por trás
        if (apps.isEmpty()) { apps = AppUtils.listApps(this); adapter.update(apps) }
        else Thread {
            val n = AppUtils.listApps(this)
            ui.post { if (n.size != apps.size || n.map { it.pkg } != apps.map { it.pkg }) { apps = n; adapter.update(apps) } }
        }.start()
        drawer.translationX = root.width.toFloat()
        drawer.visibility = View.VISIBLE
        drawer.animate().translationX(0f).setDuration(220).start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        RouteOverlay.paused = setOpen; if (!setOpen) osm?.postInvalidate()
        drawer.animate().translationX(root.width.toFloat()).setDuration(220)
            .withEndAction { drawer.visibility = View.GONE }.start()
    }

    // ---------- tela inicial ----------

    private lateinit var heroCard: FrameLayout
    private lateinit var speedCard: FrameLayout
    private lateinit var motorCard: LinearLayout
    private lateinit var clockCard: LinearLayout
    private lateinit var speedTv: TextView

    // datas e textos do Painel sempre em português do Brasil, mesmo com o sistema em inglês
    override fun attachBaseContext(base: Context) {
        val loc = java.util.Locale("pt", "BR")
        java.util.Locale.setDefault(loc)
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    private fun clockText(fmt: String, size: Int, color: Int, bold: Boolean): android.widget.TextClock {
        val c = android.widget.TextClock(this)
        c.format24Hour = fmt
        c.format12Hour = fmt
        c.timeZone = "America/Fortaleza"
        c.setTextSize(TypedValue.COMPLEX_UNIT_PX, d(size).toFloat())
        c.setTextColor(color)
        if (bold) c.setTypeface(c.typeface, Typeface.BOLD)
        return c
    }

    private fun pillBg(col: Int, stroke: Int = 0): GradientDrawable {
        val g = bg(col, 20)
        if (stroke != 0) g.setStroke(d(1), stroke)
        return g
    }

    private fun buildHome() {
        // faixa de cima: data
        dateTv = text("", 18, ACCENT, true)
        root.addView(dateTv, lp(WRAP, WRAP, d(30), d(14)))
        updateDate()

        // cartão da Hilux
        heroCard = FrameLayout(this)
        heroCard.background = bg(Color.WHITE, 30)
        heroCard.elevation = d(6).toFloat()
        root.addView(heroCard, pv(769, 52, 435, 310))
        truck = TruckView(this)
        truck.elevation = d(8).toFloat()
        root.addView(truck, pv(773, 76, 428, 230))
        reverseTag = text("RÉ ENGATADA", 22, Color.WHITE, true)
        reverseTag.background = bg(Color.parseColor("#D93A3A"), 18)
        reverseTag.setPadding(d(22), d(8), d(22), d(8))
        reverseTag.visibility = View.GONE
        reverseTag.elevation = d(9).toFloat()
        root.addView(reverseTag, lp(WRAP, WRAP, d(fx(986)) - d(95), d(fy(66))))
        truck.onLightsChanged = { on -> mapCar?.lightsOn = on }
        // Farol e Ré no pé do cartão
        val strip = LinearLayout(this)
        chipLight = text("💡 Farol", 16, SUB)
        chipLight.background = pillBg(Color.WHITE, Color.parseColor("#D9E0EC"))
        chipLight.setPadding(d(14), d(6), d(14), d(6))
        chipRev = text("↩ Ré", 16, SUB)
        chipRev.background = pillBg(Color.WHITE, Color.parseColor("#D9E0EC"))
        chipRev.setPadding(d(14), d(6), d(14), d(6))
        strip.addView(chipLight)
        chipPhone = text("📱 --%", 16, SUB)
        chipPhone.background = pillBg(Color.WHITE, Color.parseColor("#D9E0EC"))
        chipPhone.setPadding(d(14), d(6), d(14), d(6))
        chipPhone.visibility = View.GONE
        val cp2 = LinearLayout.LayoutParams(WRAP, WRAP)
        cp2.leftMargin = d(8)
        strip.addView(chipRev, cp2)
        val cp3 = LinearLayout.LayoutParams(WRAP, WRAP)
        cp3.leftMargin = d(8)
        strip.addView(chipPhone, cp3)
        val sp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START)
        sp.leftMargin = d(20); sp.bottomMargin = d(16)
        heroCard.addView(strip, sp)

        // temperatura e bateria no canto do cartão (valores reais virão do OBD-II)
        motorCard = LinearLayout(this)
        motorCard.orientation = LinearLayout.VERTICAL
        motorCard.gravity = Gravity.END
        for (t in arrayOf("— °C", "— V")) {
            val pl = text(t, 20, TEXT, true)
            pl.background = pillBg(Color.parseColor("#EEF2F9"))
            pl.setPadding(d(18), d(8), d(18), d(8))
            val q = LinearLayout.LayoutParams(WRAP, WRAP)
            q.bottomMargin = d(8)
            motorCard.addView(pl, q)
        }
        val mp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END)
        mp.topMargin = d(18); mp.rightMargin = d(18)
        heroCard.addView(motorCard, mp)
        clockCard = LinearLayout(this)

        // Painel do CarPlay (aparece no modo CarPlay)
        cpPanel = LinearLayout(this)
        cpPanel.orientation = LinearLayout.VERTICAL
        cpPanel.gravity = Gravity.CENTER
        cpPanel.background = bg(Color.parseColor("#1C2433"), 30)
        cpPanel.visibility = View.GONE
        cpPanel.elevation = d(9).toFloat()
        cpPanel.addView(text("Apple CarPlay", 38, Color.WHITE, true))
        cpPanel.addView(text("Conexão pelo ZLink", 22, Color.parseColor("#9FB0C8")))
        val cpBtn = text("Abrir CarPlay", 28, Color.WHITE)
        cpBtn.background = bg(ACCENT, 30)
        cpBtn.setPadding(d(44), d(14), d(44), d(14))
        cpBtn.setOnClickListener { openZlink() }
        val bp = LinearLayout.LayoutParams(WRAP, WRAP)
        bp.topMargin = d(24)
        cpPanel.addView(cpBtn, bp)
        root.addView(cpPanel, pv(769, 52, 435, 310))

        // Chave Multimídia | CarPlay, na faixa de cima
        val seg = LinearLayout(this)
        seg.orientation = LinearLayout.HORIZONTAL
        seg.background = bg(Color.parseColor("#E3E9F3"), 22)
        seg.setPadding(d(4), d(4), d(4), d(4))
        segM = text("Multimídia", 19, Color.WHITE)
        segC = text("CarPlay", 19, Color.WHITE)
        segM.setPadding(d(20), d(6), d(20), d(6))
        segC.setPadding(d(20), d(6), d(20), d(6))
        segM.gravity = Gravity.CENTER
        segC.gravity = Gravity.CENTER
        segM.setOnClickListener { setMode(false) }
        segC.setOnClickListener {
            setMode(true)
            openZlink()
        }
        seg.addView(segM)
        seg.addView(segC)
        seg.visibility = View.GONE
        root.addView(seg, lp(WRAP, WRAP, d(500), d(10)))
        setMode(false)

        // ícones de internet, som e microfone na faixa de cima
        fun topBtn(kind: Int, x: Int, a: () -> Unit): SideIcon {
            val b = FrameLayout(this)
            val ic = SideIcon(this, kind)
            b.addView(ic, FrameLayout.LayoutParams(d(30), d(30), Gravity.CENTER))
            b.setOnClickListener { a() }
            root.addView(b, lp(d(54), d(44), d(fx(x)) - d(27), d(2)))
            return ic
        }
        sideNet = topBtn(0, 1097) { connectInternet() }
        sideAud = topBtn(1, 1141) { toggleVolPanel() }
        sideMic = topBtn(2, 1185) { toggleMic() }
        buildVolPanel()

        // cartões
        buildMapCard()
        buildMusicCard()
        buildAppsCard()
        appsCard.visibility = View.GONE

        // velocidade sobre o mapa
        speedCard = FrameLayout(this)
        speedCard.background = bg(Color.WHITE, 18)
        speedCard.elevation = d(6).toFloat()
        root.addView(speedCard, pv(90, 520, 62, 68))
        speedTv = text("0", 34, TEXT, true)
        speedCard.addView(speedTv, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_HORIZONTAL).also { it.topMargin = d(6) })
        speedCard.addView(text("km/h", 13, SUB), FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM).also { it.bottomMargin = d(7) })
        // limite de velocidade da via
        limitTv = text("", 26, TEXT, true)
        limitTv.gravity = Gravity.CENTER
        limitTv.background = GradientDrawable().also { g -> g.shape = GradientDrawable.OVAL; g.setColor(Color.WHITE); g.setStroke(d(5), Color.parseColor("#D93A3A")) }
        limitTv.visibility = View.GONE
        limitTv.elevation = d(8).toFloat()
        root.addView(limitTv, pv(681, 529, 58, 58))
    }

    private fun sideButton(parent: FrameLayout, kind: Int, left: Int, action: () -> Unit): SideIcon {
        val b = FrameLayout(this)
        b.background = bg(Color.parseColor("#EEF2F8"), 16)
        val ic = SideIcon(this, kind)
        b.addView(ic, FrameLayout.LayoutParams(d(46), d(46), Gravity.CENTER))
        b.setOnClickListener { action() }
        parent.addView(b, lp(d(76), d(64), d(left), d(116)))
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
        volPanel.elevation = d(14).toFloat()
        root.addView(volPanel, lp(d(240), d(190), d(1012), d(56)))
    }

    private fun buildMapCard() {
        val card = FrameLayout(this)
        mapCar = MapCardView(this)
        try {
            val cfg = org.osmdroid.config.Configuration.getInstance()
            cfg.userAgentValue = packageName
            cfg.osmdroidBasePath = java.io.File(filesDir, "osm")
            cfg.osmdroidTileCache = java.io.File(filesDir, "osm/tiles")
            val mv = StaticMap(this)
            mv.setTileSource(org.osmdroid.tileprovider.tilesource.TileSourceFactory.MAPNIK)
            mv.setMultiTouchControls(false)
            mv.zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            mv.controller.setZoom(16.0)
            cfg.tileFileSystemCacheMaxBytes = 500L * 1024 * 1024
            cfg.tileFileSystemCacheTrimBytes = 400L * 1024 * 1024
            cfg.tileDownloadThreads = 6
            cfg.tileFileSystemThreads = 4
            cfg.expirationOverrideDuration = 7L * 24 * 3600 * 1000
            mv.isTilesScaledToDpi = false
            val sla = prefs.getFloat("lastlat", -3.7319f).toDouble(); val slo = prefs.getFloat("lastlon", -38.5267f).toDouble()
            mv.controller.setCenter(org.osmdroid.util.GeoPoint(sla, slo))
            card.addView(mv, FrameLayout.LayoutParams(MATCH, MATCH))
            osm = mv
            mapCar!!.overlay = true
            ui.postDelayed({ refreshFlow() }, 1500)
        } catch (e: Throwable) { }
        card.addView(mapCar, FrameLayout.LayoutParams(MATCH, MATCH))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.VERTICAL
        fun mbtn(kind: Int, fill: Int, tint: Int, cd: String, act: () -> Unit): Pair<FrameLayout, MapIcon> {
            val ic = MapIcon(this, kind); ic.tint = tint
            val f = FrameLayout(this)
            f.background = oval(fill); f.elevation = d(3).toFloat(); f.contentDescription = cd
            f.addView(ic, FrameLayout.LayoutParams(d(30), d(30), Gravity.CENTER))
            f.setOnClickListener { act() }
            val lp = LinearLayout.LayoutParams(d(64), d(64)); lp.bottomMargin = d(10)
            bar.addView(f, lp)
            return Pair(f, ic)
        }
        val eb = mbtn(1, Color.parseColor("#F2FFFFFF"), TEXT, "Expandir") { if (autoBig && mapExpanded) userOverride = true; autoBig = false; setExpanded(!mapExpanded) }
        expBtn = eb.first; expIc = eb.second
        val rtb = mbtn(0, Color.parseColor("#F2FFFFFF"), TEXT, "Rota") { toggleRouteBar() }
        val gb = mbtn(4, ACCENT, Color.WHITE, "Abrir no Google") { val ne = navEntry(); if (ne != null) launchPkg(ne.pkg) else launchPkg("com.google.android.apps.maps") }
        gBtn = gb.first
        navLabel()
        val bp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START)
        bp.topMargin = d(14)
        bp.leftMargin = d(14)
        card.addView(bar, bp)

        // atalhos de rota: Casa, Trabalho e Buscar (abrem o Google Maps já com o trânsito)
        val routes = LinearLayout(this)
        routes.gravity = Gravity.CENTER
        fun chip(label: String, key: String?): TextView {
            val c = text(label, 22, TEXT, true)
            c.background = bg(Color.parseColor("#F2FFFFFF"), 26)
            c.setPadding(d(24), d(15), d(24), d(15))
            c.setOnClickListener {
                routeBar?.visibility = View.GONE
                val nome = label.drop(2).trim()
                if (key == null) askDestination("Para onde vamos?", "") { showRoute("Destino", it) }
                else {
                    val saved = prefs.getString(key, "") ?: ""
                    if (saved.isEmpty()) askDestination("Endereço de " + nome, "") { a -> prefs.edit().putString(key, a).apply(); showRoute(nome, a) }
                    else showRoute(nome, saved)
                }
            }
            if (key != null) c.setOnLongClickListener {
                askDestination("Salvar endereço de " + label.drop(2).trim(), prefs.getString(key, "") ?: "") { a -> prefs.edit().putString(key, a).apply(); toast("Salvo") }
                true
            }
            val lpp = LinearLayout.LayoutParams(WRAP, WRAP)
            lpp.leftMargin = d(5); lpp.rightMargin = d(5)
            routes.addView(c, lpp)
            return c
        }
        chip("🏠 Casa", "dest_home")
        chip("🏢 Trabalho", "dest_work")
        chip("🔍 Buscar", null)
        routeBar = routes
        routes.visibility = View.GONE
        val rlp = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM); rlp.bottomMargin = d(16); rlp.leftMargin = d(100); rlp.rightMargin = d(90)
        card.addView(routes, rlp)

        // faixa com tempo estimado, trânsito e botões Navegar / limpar
        val eta = LinearLayout(this)
        eta.gravity = Gravity.CENTER_VERTICAL
        eta.background = bg(Color.parseColor("#F2FFFFFF"), 26)
        eta.setPadding(d(22), d(10), d(12), d(10))
        etaText = text("", 21, TEXT, true)
        eta.addView(etaText, LinearLayout.LayoutParams(0, WRAP, 1f))
        val nav = text("Navegar", 21, Color.WHITE, true)
        nav.background = bg(ACCENT, 22)
        nav.minimumHeight = d(56)
        nav.gravity = Gravity.CENTER
        nav.setPadding(d(28), d(12), d(28), d(12))
        nav.setOnClickListener { if (routeDest.isNotEmpty()) go(routeDest) }
        val np = LinearLayout.LayoutParams(WRAP, WRAP)
        np.leftMargin = d(10)
        eta.addView(nav, np)
        val x = text("✕", 26, SUB, true)
        x.gravity = Gravity.CENTER
        x.setPadding(d(18), d(10), d(14), d(10))
        x.setOnClickListener { clearRoute() }
        eta.addView(x)
        eta.visibility = View.GONE
        etaBar = eta
        val elp = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM); elp.bottomMargin = d(16); elp.leftMargin = d(100); elp.rightMargin = d(90)
        card.addView(eta, elp)

        // arrastar o mapa com o dedo: fica livre por 15 s e volta sozinho para o carro
        val rc = text("◎ Centralizar", 16, Color.WHITE)
        rc.background = bg(ACCENT, 22)
        rc.elevation = d(4).toFloat()
        rc.setPadding(d(16), d(8), d(16), d(8))
        rc.visibility = View.GONE
        rc.setOnClickListener { recenter() }
        recenterBtn = rc
        val rcp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START)
        rcp.topMargin = d(14); rcp.leftMargin = d(90)
        card.addView(rc, rcp)
        var tx = 0f; var ty = 0f; var drag = false
        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
        card.setOnTouchListener { _, ev ->
            val mv = osm
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { tx = ev.x; ty = ev.y; drag = false; false }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (mv == null) false else {
                        if (!drag && Math.hypot((ev.x - tx).toDouble(), (ev.y - ty).toDouble()) > slop) { drag = true; card.parent?.requestDisallowInterceptTouchEvent(true) }
                        if (drag) {
                            val pr = mv.projection
                            val gp = pr.fromPixels(mv.width / 2 - (ev.x - tx).toInt(), mv.height / 2 - (ev.y - ty).toInt())
                            mv.controller.setCenter(gp)
                            tx = ev.x; ty = ev.y
                            freeUntil = SystemClock.elapsedRealtime() + 15000
                            rc.visibility = View.VISIBLE
                            true
                        } else false
                    }
                }
                android.view.MotionEvent.ACTION_UP -> { if (drag) { drag = false; true } else false }
                else -> false
            }
        }
        card.setOnClickListener { if (autoBig && mapExpanded) userOverride = true; autoBig = false; setExpanded(!mapExpanded) }
        card.setOnLongClickListener { pickNavApp(); true }
        clipRound(card, 30)
        card.elevation = d(6).toFloat()
        mapCard = card
        root.addView(card, pv(76, 52, 677, 548))
    }

    private var routeBar: LinearLayout? = null
    private var etaBar: LinearLayout? = null
    private lateinit var etaText: TextView
    private var routeDest = ""
    private var routeName = ""
    private var routeOv: RouteOverlay? = null
    private val routeTick = object : Runnable {
        override fun run() {
            if (routeDest.isNotEmpty()) { fetchRoute(false); ui.postDelayed(this, 150000) }
        }
    }

    private fun updateLimit() {
        if (speedLimit > 0 && prefs.getBoolean("speedlim", true)) { limitTv.text = speedLimit.toString(); limitTv.visibility = View.VISIBLE }
        else limitTv.visibility = View.GONE
    }

    private fun toggleRouteBar() {
        val rb = routeBar ?: return
        val show = rb.visibility != View.VISIBLE
        rb.visibility = if (show) View.VISIBLE else View.GONE
        ui.removeCallbacks(hideRoutes)
        if (show) ui.postDelayed(hideRoutes, 9000)
    }
    private val hideRoutes = Runnable { routeBar?.visibility = View.GONE }

    private fun clearRoute() {
        prefs.edit().remove("route_dest").remove("route_name").apply()
        routeDest = ""
        ui.removeCallbacks(routeTick)
        etaBar?.visibility = View.GONE
        osm?.let { mv -> routeOv?.let { mv.overlays.remove(it) }; mv.invalidate() }
        routeOv = null
    }

    private fun showRoute(name: String, dest: String) {
        routeName = name
        routeDest = dest
        prefs.edit().putString("route_dest", dest).putString("route_name", name).apply()
        etaBar?.visibility = View.VISIBLE
        etaText.text = "Calculando rota…"
        ui.removeCallbacks(routeTick)
        ui.postDelayed(routeTick, 150000)
        fetchRoute(true)
    }

    private fun fmtMin(sec: Int): String {
        val m = (sec + 30) / 60
        return if (m < 60) "$m min" else (m / 60).toString() + " h " + (m % 60) + " min"
    }

    private var offCount = 0
    private var lastReroute = 0L

    // saiu do traço azul: recalcula a partir de onde o carro está
    private fun checkReroute() {
        val ov = routeOv ?: return
        if (routeDest.isEmpty()) return
        if (ov.offM > 45.0) offCount++ else offCount = 0
        val now = SystemClock.elapsedRealtime()
        if (offCount >= 2 && now - lastReroute > 8000) {
            lastReroute = now
            offCount = 0
            etaText.text = routeName + " · recalculando…"
            fetchRoute(false)
        }
    }

    // app de navegação escolhido (segure o dedo no mapa): Google Maps, Waze, etc.
    private var gBtn: View? = null
    private val navKnown = listOf("com.google.android.apps.maps", "com.waze", "com.sygic.aura", "com.here.app.maps", "net.osmand", "net.osmand.plus", "ru.yandex.yandexnavi", "ru.yandex.yandexmaps", "com.tomtom.gplay.navapp", "com.mapfactor.navigator", "com.navmii.android.regular.navmii", "com.mapswithme.maps.pro", "app.organicmaps", "com.autonavi.minimap", "com.baidu.BaiduMap")
    private fun navEntry(): AppEntry? {
        val p = prefs.getString("navapp", "") ?: ""
        return if (p.isEmpty()) null else apps.firstOrNull { it.pkg == p }
    }
    private fun navLabel() { gBtn?.contentDescription = "Abrir no " + (navEntry()?.label ?: "Google") }
    private fun pickNavApp() {
        val c = apps.filter { it.pkg in navKnown || it.label.contains("Waze", true) || it.label.contains("Maps", true) || it.label.contains("Mapa", true) || it.label.contains("Navega", true) || it.label.contains("GPS", true) }.distinctBy { it.pkg }
        val names = ArrayList<String>(); names.add("Google Maps (padrão)")
        val list = ArrayList<AppEntry?>(); list.add(null)
        c.filter { it.pkg != "com.google.android.apps.maps" }.forEach { names.add(it.label); list.add(it) }
        AlertDialog.Builder(this).setTitle("Abrir o mapa com…")
            .setItems(names.toTypedArray()) { _, i ->
                prefs.edit().putString("navapp", list[i]?.pkg ?: "").apply(); navLabel()
                toast(if (list[i] == null) "Google Maps" else list[i]!!.label)
            }.setNegativeButton("Fechar", null).show()
    }

    /** Ajuda das janelas livres (aberta pelas configurações). */
    private fun freeformHelp() {
        val dev = try { Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 } catch (e: Exception) { false }
        val msg = "Situação agora:\n• Opções do desenvolvedor: " + (if (dev) "LIGADAS ✔" else "DESLIGADAS ✘") +
            "\n• Janelas livres: " + (if (freeformOn()) "LIGADAS ✔" else "DESLIGADAS ✘") + "\n\n" +
            (if (!dev) "1. Toque em \"Sobre o dispositivo\" (abaixo) e toque 7 vezes seguidas em \"Número da versão\" (ou \"Versão do sistema\"). Aparece \"Você agora é um desenvolvedor\".\n2. Volte aqui e toque em \"Opções do desenvolvedor\".\n"
            else "1. Toque em \"Opções do desenvolvedor\" (abaixo).\n") +
            "3. Ligue \"Ativar janelas de forma livre\" e \"Forçar atividades a serem redimensionáveis\".\n4. Reinicie a multimídia.\n5. Aqui, ligue \"Janela sobre o cartão\" e toque no ↗.\n\nSe a sua multimídia esconder o menu de desenvolvedor, me diga o que aparece em Ajustes > Sobre."
        AlertDialog.Builder(this).setTitle("Janelas livres").setMessage(msg)
            .setPositiveButton(if (dev) "Opções do desenvolvedor" else "Sobre o dispositivo") { _, _ ->
                val acts = if (dev) listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) else listOf(Settings.ACTION_DEVICE_INFO_SETTINGS, Settings.ACTION_SETTINGS)
                var ok = false
                for (a in acts) { if (ok) break; try { startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); ok = true } catch (e: Exception) { } }
                if (!ok) toast("Abra Ajustes > Sobre o dispositivo")
            }
            .setNeutralButton(if (dev) "Sobre o dispositivo" else "Opções do desenvolvedor") { _, _ ->
                val a = if (dev) Settings.ACTION_DEVICE_INFO_SETTINGS else Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                try { startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast("Não abriu: ative primeiro as opções do desenvolvedor") }
            }
            .setNegativeButton("Fechar", null).show()
                    
                    
    }

    /** Opção "Google Maps no lugar do mapa prévia": esconde o mapa do Painel e abre o Maps na posição dele. */
    private fun applyMapGoogle(launch: Boolean) {
        val on = prefs.getBoolean("mapgoogle", false)
        prefs.edit().putBoolean("mapwin", on).apply()
        if (!::mapCard.isInitialized) return
        mapCard.visibility = if (on) View.INVISIBLE else View.VISIBLE
        if (on && launch) {
            lastAutoWin = SystemClock.elapsedRealtime()
            ui.postDelayed({ try { launchPkg(navEntry()?.pkg ?: "com.google.android.apps.maps") } catch (e: Exception) { } }, 500)
        } else if (!on && launch) toast("Mapa do Painel de volta. Feche a janela do Google Maps no Recentes")
    }

    private var geoFor = ""
    private var geoTo: DoubleArray? = null

    private fun fetchRoute(first: Boolean) {
        val l = lastLoc
        val dest = routeDest
        if (l == null) { etaText.text = "Sem sinal de GPS"; return }
        val key = prefs.getString("tomtom_key", "") ?: ""
        Thread {
            // o endereço já achado fica guardado: recalcular não precisa buscar de novo
            val cached = if (geoFor == dest) geoTo else null
            val to = cached ?: Route.geocode(this, dest, l.latitude, l.longitude)
            if (to != null) { geoFor = dest; geoTo = to }
            val r = if (to == null) null else Route.route(doubleArrayOf(l.latitude, l.longitude), to, key)
            ui.post {
                if (dest != routeDest) return@post
                if (to == null) { etaText.text = "Não achei: " + dest.take(40); return@post }
                if (r == null) { etaText.text = "Sem internet para a rota"; return@post }
                drawRoute(r, l)
                val km = String.format(java.util.Locale("pt", "BR"), "%.1f km", r.meters / 1000.0)
                var t = routeName + " · " + fmtMin(r.seconds) + " · " + km
                if (r.withTraffic) {
                    if (r.delaySeconds >= 120) t += "  (+" + fmtMin(r.delaySeconds) + " de trânsito)" else t += "  trânsito livre"
                } else t += if (r.approx) "  (linha reta: " + Route.err.toString().take(70) + ")" else "  (sem trânsito)"
                if (r.meters > 300000) t += "  · longe? segure o botão do atalho para corrigir o endereço"
                etaText.text = t
                etaText.setTextColor(if (r.withTraffic && r.delaySeconds >= 300) Color.parseColor("#C62828") else TEXT)
            }
        }.start()
    }

    private fun drawRoute(r: RouteInfo, me: Location) {
        val mv = osm ?: return
        routeOv?.let { mv.overlays.remove(it) }
        val ov = RouteOverlay(r.points, r.segs, { lastLoc }, resources.displayMetrics.density)
        mv.overlays.add(if (flowOv != null) 1 else 0, ov)
        routeOv = ov
        mv.invalidate()
    }

    // abre a rota no Google Maps (mostra o trânsito em tempo real)
    /** Janela sobre o cartão do mapa (precisa de "janelas de forma livre" ligadas no Android). */
    private fun freeformOn(): Boolean {
        val feat = packageManager.hasSystemFeature("android.software.freeform_window_management")
        val gl = try { Settings.Global.getInt(contentResolver, "enable_freeform_support", 0) == 1 } catch (e: Exception) { false }
        return feat || gl
    }

    private fun startMap(i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (prefs.getBoolean("mapwin", false)) {
            try {
                HiddenApi.unseal()
                val loc = IntArray(2); mapCard.getLocationOnScreen(loc)
                val r = Rect(loc[0], loc[1], loc[0] + (mapCard.width * mapCard.scaleX).toInt(), loc[1] + (mapCard.height * mapCard.scaleY).toInt())
                val o = android.app.ActivityOptions.makeBasic().setLaunchBounds(r)
                var modo = "modo livre ok"
                try {
                    val m = android.app.ActivityOptions::class.java.getDeclaredMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
                    m.isAccessible = true; m.invoke(o, 5)
                } catch (e: Throwable) { modo = "modo livre ERRO: " + (e.cause ?: e).javaClass.simpleName }
                winTryAt = SystemClock.elapsedRealtime()
                toast(modo + " · Janela: " + r.left + "," + r.top + " → " + r.right + "," + r.bottom + "  (tela " + resources.displayMetrics.widthPixels + "×" + resources.displayMetrics.heightPixels + ")")
                startActivity(i, o.toBundle())
                ui.postDelayed({
                    if (winTryAt == 0L) toast(if (freeformOn()) "O Android abriu em tela cheia. Segure o ↗ > Como ativar" else "Abriu em tela cheia: ligue as janelas livres e reinicie (segure o ↗ > Como ativar)")
                    winTryAt = 0
                }, 2700)
                return
            } catch (e: Exception) { }
        }
        startActivity(i)
    }

    private fun launchPkg(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) toast("App não encontrado") else startMap(i)
    }

    private fun go(dest: String) {
        val ne = navEntry()
        if (ne != null) {
            val u = if (ne.pkg == "com.waze") "waze://?q=" + Uri.encode(dest) + "&navigate=yes" else "geo:0,0?q=" + Uri.encode(dest)
            try {
                val w = Intent(Intent.ACTION_VIEW, Uri.parse(u)); w.setPackage(ne.pkg); w.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startMap(w); return
            } catch (e: Exception) { launchPkg(ne.pkg); return }
        }
        val uri = Uri.parse("google.navigation:q=" + Uri.encode(dest) + "&mode=d")
        val i = Intent(Intent.ACTION_VIEW, uri)
        i.setPackage("com.google.android.apps.maps")
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startMap(i); return } catch (e: Exception) { }
        try {
            val j = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(dest)))
            j.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startMap(j)
        } catch (e: Exception) { toast("Google Maps não encontrado") }
    }

    private var voiceCb: ((String) -> Unit)? = null

    /** Reconhecimento de voz em português do Brasil (usa o serviço de voz do aparelho). */
    private fun speak(prompt: String, cb: (String) -> Unit) {
        voiceCb = cb
        try {
            val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            i.putExtra(android.speech.RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
            i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, prompt)
            i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            startActivityForResult(i, 91)
        } catch (e: Exception) { voiceCb = null; toast("Reconhecimento de voz não encontrado neste aparelho") }
    }

    /** Alfinete vermelho para marcar o destino. */
    private fun pinDrawable(): Drawable {
        val w = d(40); val h = d(54)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val r = w / 2f - d(3)
        val cx = w / 2f; val cy = r + d(3)
        pt.color = Color.parseColor("#E5484D")
        val path = android.graphics.Path()
        path.addCircle(cx, cy, r, android.graphics.Path.Direction.CW)
        path.moveTo(cx - r * 0.78f, cy + r * 0.62f); path.lineTo(cx, h - d(2).toFloat()); path.lineTo(cx + r * 0.78f, cy + r * 0.62f); path.close()
        c.drawPath(path, pt)
        pt.color = Color.WHITE
        c.drawCircle(cx, cy, r * 0.42f, pt)
        return android.graphics.drawable.BitmapDrawable(resources, bmp)
    }

    private var flowOv: org.osmdroid.views.overlay.TilesOverlay? = null
    private var flowKey = ""

    /** Camada de trânsito ao vivo (TomTom) sobre o mapa: verde livre, amarelo/laranja lento, vermelho parado. Renova a cada 3 min. */
    private fun refreshFlow() {
        ui.removeCallbacks(flowTick)
        val mv = osm ?: return
        val key = prefs.getString("tomtom_key", "") ?: ""
        try {
            flowOv?.let { mv.overlays.remove(it); it.onDetach(mv) }
            flowOv = null
            if (key.isEmpty()) { mv.invalidate(); return }
            val bucket = System.currentTimeMillis() / 180000L
            val src = object : org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase("TTflowd" + bucket, 6, 18, 256, ".png", arrayOf("https://api.tomtom.com/traffic/map/4/tile/flow/relative-delay/")) {
                override fun getTileURLString(t: Long): String =
                    baseUrl + org.osmdroid.util.MapTileIndex.getZoom(t) + "/" + org.osmdroid.util.MapTileIndex.getX(t) + "/" + org.osmdroid.util.MapTileIndex.getY(t) + ".png?key=" + key + "&thickness=4"
            }
            val prov = org.osmdroid.tileprovider.MapTileProviderBasic(applicationContext, src)
            val ov = org.osmdroid.views.overlay.TilesOverlay(prov, applicationContext)
            ov.loadingBackgroundColor = Color.TRANSPARENT
            ov.loadingLineColor = Color.TRANSPARENT
            ov.setColorFilter(android.graphics.ColorMatrixColorFilter(floatArrayOf(1f,0f,0f,0f,0f, 0f,1f,0f,0f,0f, 0f,0f,1f,0f,0f, 0f,0f,0f,0.62f,0f)))
            mv.overlays.add(0, ov)
            flowOv = ov
            mv.invalidate()
        } catch (e: Throwable) { }
        ui.postDelayed(flowTick, 180000L)
    }
    private val flowTick = Runnable { refreshFlow() }

    private var destMarker: org.osmdroid.views.overlay.Marker? = null

    private fun clearDestMarker() {
        val mv = osm
        destMarker?.let { m -> mv?.overlays?.remove(m); mv?.invalidate() }
        destMarker = null
    }

    /** Depois da voz: acha o lugar, mostra o ponto no mapa e pede confirmação antes de traçar a rota. */
    private fun confirmDest(title: String, spoken: String, done: (String) -> Unit) {
        val l = lastLoc
        toast("Procurando: " + spoken.take(40))
        Thread {
            val to = try { Route.geocode(this, spoken, l?.latitude ?: -3.73, l?.longitude ?: -38.52) } catch (e: Exception) { null }
            var addr = ""
            if (to != null) try {
                if (android.location.Geocoder.isPresent()) {
                    @Suppress("DEPRECATION")
                    val r = android.location.Geocoder(this, java.util.Locale("pt", "BR")).getFromLocation(to[0], to[1], 1)
                    if (r != null && r.isNotEmpty()) addr = r[0].getAddressLine(0) ?: ""
                }
            } catch (e: Exception) { }
            ui.post {
                val retry = { askDestination(title, "", true, done) }
                if (to == null) {
                    AlertDialog.Builder(this).setTitle("Não encontrei")
                        .setMessage("Entendi: \"" + spoken + "\"\nNão achei esse lugar.")
                        .setPositiveButton("Falar de novo") { _, _ -> retry() }
                        .setNegativeButton("Cancelar", null).show()
                    return@post
                }
                // mostra o destino de perto no mapa (como no Uber) com uma barra de confirmação embaixo
                val mv = osm
                val wasBig = mapExpanded
                var panel: LinearLayout? = null
                fun finish(go: Boolean, again: Boolean) {
                    panel?.let { mapCard.removeView(it) }; panel = null
                    clearDestMarker()
                    mapCar?.visibility = View.VISIBLE
                    if (!wasBig && mapExpanded) setExpanded(false)
                    recenter()
                    if (go) done(spoken) else if (again) retry()
                }
                try {
                    if (mv != null) {
                        clearDestMarker()
                        val mk = org.osmdroid.views.overlay.Marker(mv)
                        mk.position = org.osmdroid.util.GeoPoint(to[0], to[1])
                        mk.setAnchor(org.osmdroid.views.overlay.Marker.ANCHOR_CENTER, org.osmdroid.views.overlay.Marker.ANCHOR_BOTTOM)
                        mk.icon = pinDrawable()
                        mapCar?.visibility = View.INVISIBLE
                        mv.overlays.add(mk); destMarker = mk
                        freeUntil = Long.MAX_VALUE / 2
                        if (!mapExpanded) setExpanded(true)
                        mv.controller.setZoom(17.0)
                        mv.controller.setCenter(mk.position)
                        mv.invalidate()
                    }
                } catch (e: Exception) { }
                var msg = if (addr.isNotEmpty()) addr else spoken
                if (l != null) {
                    val res = FloatArray(1); Location.distanceBetween(l.latitude, l.longitude, to[0], to[1], res)
                    msg += "  ·  " + String.format(java.util.Locale("pt", "BR"), "%.1f km em linha reta", res[0] / 1000f)
                }
                val pn = LinearLayout(this); pn.orientation = LinearLayout.VERTICAL
                pn.background = bg(Color.WHITE, 24); pn.elevation = d(12).toFloat()
                pn.setPadding(d(20), d(14), d(20), d(14))
                val t1 = text("É esse o lugar?", 22, TEXT, true)
                val t2 = text(msg, 16, SUB); t2.maxLines = 3
                val row = LinearLayout(this); row.gravity = Gravity.CENTER
                fun btn(label: String, primary: Boolean, act: () -> Unit): TextView {
                    val bt = text(label, 20, if (primary) Color.WHITE else TEXT, true); bt.gravity = Gravity.CENTER
                    bt.background = bg(Color.parseColor(if (primary) "#2F6FC0" else "#E6EBF5"), 22)
                    bt.setPadding(d(10), d(14), d(10), d(14))
                    bt.setOnClickListener { act() }
                    row.addView(bt, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.setMargins(d(4), d(10), d(4), 0) })
                    return bt
                }
                btn("Cancelar", false) { finish(false, false) }
                btn("Falar de novo", false) { finish(false, true) }
                btn("Confirmar", true) { finish(true, false) }
                pn.addView(t1); pn.addView(t2); pn.addView(row)
                panel = pn
                mapCard.addView(pn, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).also { it.setMargins(d(12), 0, d(12), d(12)) })
            }
        }.start()
    }

    private fun askDestination(title: String, current: String, voice: Boolean = true, done: (String) -> Unit) {
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL; box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(d(24), d(12), d(24), d(4))
        val et = EditText(this)
        et.setText(current)
        et.hint = if (voice) "ou digite o endereço" else "Cole aqui"
        et.setSingleLine(true)
        lateinit var dlg: AlertDialog
        if (voice) {
            val mic = text("🎤", 44, Color.WHITE); mic.gravity = Gravity.CENTER
            mic.background = oval(Color.parseColor("#2F6FC0"))
            val lbl = text("Toque e fale o destino", 18, SUB); lbl.gravity = Gravity.CENTER
            mic.setOnClickListener {
                speak("Para onde vamos?") { r -> dlg.dismiss(); confirmDest(title, r, done) }
            }
            box.addView(mic, LinearLayout.LayoutParams(d(110), d(110)))
            box.addView(lbl, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = d(8); it.bottomMargin = d(10) })
        }
        box.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
        val b = AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("Ir") { _, _ -> val t = et.text.toString().trim(); if (t.isNotEmpty()) { if (voice) confirmDest(title, t, done) else done(t) } }
            .setNegativeButton("Cancelar", null)
        val l = lastLoc
        if (l != null && voice) b.setNeutralButton("Aqui") { _, _ -> done(l.latitude.toString() + "," + l.longitude.toString()) }
        dlg = b.create()
        dlg.show()
        // dirigindo: já abre ouvindo
        if (voice && current.isEmpty()) ui.postDelayed({ if (dlg.isShowing) speak("Para onde vamos?") { r -> dlg.dismiss(); confirmDest(title, r, done) } }, 350)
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
        card.setPadding(d(26), d(22), d(26), d(18))
        card.background = bg(Color.WHITE, 30)
        card.elevation = d(6).toFloat()
        musicTitle = text("Música", 31, TEXT, true)
        musicTitle.maxLines = 1
        musicTitle.ellipsize = android.text.TextUtils.TruncateAt.END
        musicArtist = text("Parado", 21, SUB)
        musicArtist.maxLines = 1
        musicArtist.ellipsize = android.text.TextUtils.TruncateAt.END
        musicLyric = text("", 17, ACCENT, true)
        musicLyric.maxLines = 1
        musicLyric.ellipsize = android.text.TextUtils.TruncateAt.END
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_VERTICAL
        musicText = col
        col.addView(musicTitle)
        col.addView(musicArtist)
        col.addView(musicLyric)
        radioTag = text("", 13, Color.parseColor("#B8700F"), true)
        radioTag.gravity = Gravity.CENTER
        radioTag.letterSpacing = 0.12f
        radioTag.background = bg(Color.parseColor("#FFF3E2"), 10)
        radioTag.setPadding(d(14), d(1), d(14), d(1))
        radioTag.visibility = View.GONE
        col.addView(radioTag, LinearLayout.LayoutParams(WRAP, d(22)).also { it.topMargin = d(8) })
        val prog = FrameLayout(this)
        prog.background = bg(Color.parseColor("#DCE4F2"), 4)
        musicFill = View(this)
        musicFill.background = bg(ACCENT, 4)
        prog.addView(musicFill, FrameLayout.LayoutParams(0, MATCH))
        col.addView(prog, LinearLayout.LayoutParams(MATCH, d(7)).also { it.topMargin = d(12) })
        musicArt = ImageView(this)
        musicArt.scaleType = ImageView.ScaleType.CENTER_CROP
        musicArt.setImageDrawable(NoteArt())
        musicArt.background = bg(Color.parseColor("#DCE4F2"), 20)
        musicArt.clipToOutline = true
        musicArt.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, d(20).toFloat()) }
        }
        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(musicArt, LinearLayout.LayoutParams(d(112), d(112)).also { it.rightMargin = d(22) })
        top.addView(col, LinearLayout.LayoutParams(0, d(112), 1f))
        card.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
        card.setOnClickListener {
            if (!listenerOk()) {
                try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (e: Exception) { toast("Abra Ajustes > Notificações > Acesso") }
            }
        }
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(roundBtn("◀◀", 54, false) { if (RadioPlayer.active) radioStep(-1) else sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) })
        playBtn = roundBtn("▶", 68, true) {
            if (RadioPlayer.active) { if (RadioPlayer.playing) RadioPlayer.pause() else RadioPlayer.resume() }
            else sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ui.postDelayed({ refreshStates() }, 700)
        }
        row.addView(playBtn)
        row.addView(roundBtn("▶▶", 54, false) { if (RadioPlayer.active) radioStep(1) else sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) })
        row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        // alterna o cartão entre música e rádio (segurar abre a tela do rádio)
        modeIc = MapIcon(this, 6)
        modeBtn = FrameLayout(this)
        modeBtn.addView(modeIc, FrameLayout.LayoutParams(d(26), d(26), Gravity.CENTER))
        modeBtn.setOnClickListener {
            if (RadioPlayer.active) {
                RadioPlayer.stop()
                ui.postDelayed({ sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY); refreshStates() }, 350)
            } else if (RadioPlayer.url.isNotEmpty()) RadioPlayer.resume()
            else openRadio()
            ui.postDelayed({ refreshStates() }, 200)
        }
        modeBtn.setOnLongClickListener { openRadio(); true }
        row.addView(modeBtn, LinearLayout.LayoutParams(d(54), d(54)))
        musicRow = row
        card.addView(row, LinearLayout.LayoutParams(MATCH, 0, 1f))

        clipRound(card, 30)
        musicCard = card
        root.addView(card, pv(769, 378, 435, 222))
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
        drawer.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#E6ECF8"), Color.parseColor("#EAF2EE")))
        drawer.visibility = View.GONE
        drawer.elevation = d(20).toFloat()

        // cartão da esquerda: busca, abas e a grade de apps
        val left = FrameLayout(this)
        left.background = bg(Color.WHITE, 30)
        left.elevation = d(6).toFloat()
        drawer.addView(left, pv(76, 52, 697, 548))

        val back = text("‹ Início", 21, TEXT)
        back.background = bg(Color.parseColor("#F3F6FB"), 22)
        back.setPadding(d(20), d(9), d(20), d(9))
        back.setOnClickListener { closeDrawer() }
        left.addView(back, lp(WRAP, WRAP, d(22), d(20)))

        searchBox = EditText(this)
        searchBox.hint = "Buscar app"
        searchBox.setSingleLine(true)
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_PX, d(22).toFloat())
        searchBox.setTextColor(TEXT)
        searchBox.setHintTextColor(Color.parseColor("#8A96A8"))
        searchBox.background = bg(Color.parseColor("#F3F6FB"), 24)
        searchBox.setPadding(d(24), d(8), d(24), d(8))
        searchBox.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        searchBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { refreshApps() }
            override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        left.addView(searchBox, lp(d(560), d(54), d(150), d(18)))

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.setPadding(d(4), d(4), d(4), d(4))
        tabs.background = bg(Color.parseColor("#EEF2F9"), 26)
        val names = arrayOf("Todos", "★ Favoritos", "Carro", "Ocultos")
        for (i in names.indices) {
            val t = text(names[i], 20, TEXT, true)
            t.gravity = Gravity.CENTER
            t.setOnClickListener { tab = i; refreshApps() }
            tabs.addView(t, LinearLayout.LayoutParams(d(150), d(48)))
            tabViews.add(t)
        }
        left.addView(tabs, lp(WRAP, WRAP, d(22), d(88)))

        val rv = RecyclerView(this)
        rv.layoutManager = GridLayoutManager(this, 5)
        adapter = AppsAdapter(
            apps, s,
            onClick = { AppUtils.launch(this, it) },
            onLong = { appMenu(it) },
            isFav = { favSet().contains(appKey(it)) }
        )
        rv.adapter = adapter
        left.addView(rv, lp(d(716), d(440), d(22), d(152)))

        val scroll = ScrollView(this)
        scroll.background = bg(Color.WHITE, 30)
        scroll.elevation = d(6).toFloat()
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(d(24), d(20), d(24), d(16))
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
            r.background = bg(Color.parseColor("#F3F6FB"), 16)
            r.setPadding(d(18), d(11), d(16), d(11))
            r.setOnClickListener { action() }
            val p = LinearLayout.LayoutParams(MATCH, WRAP)
            p.topMargin = d(8)
            panel.addView(r, p)
        }
        addRow("Ajustes do painel  ›") { openSettingsScreen() }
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
        clipRound(scroll, 30)
        drawer.addView(scroll, pv(791, 52, 413, 548))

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

    /** Painel Hilux e Diagnóstico são fixos: nunca podem ser ocultados. */
    private fun isPinned(a: AppEntry) =
        a.pkg == packageName && (a.cls.endsWith("MainActivity") || a.cls.endsWith("ToolsActivity"))

    private fun isHid(a: AppEntry, hid: Set<String>) = hid.contains(appKey(a)) && !isPinned(a)

    private fun refreshApps() {
        val q = searchBox.text.toString().trim().lowercase()
        val fav = favSet()
        val hid = hidSet()
        val base = apps.filter { q.isEmpty() || it.label.lowercase().contains(q) }
        val list = when (tab) {
            1 -> base.filter { fav.contains(appKey(it)) && !isHid(it, hid) }
            2 -> base.filter { carApp(it) && !isHid(it, hid) }
            3 -> base.filter { isHid(it, hid) }
            else -> base.filter { !isHid(it, hid) }
        }
        adapter.update(list)
        for (i in tabViews.indices) {
            val on = i == tab
            tabViews[i].background = bg(if (on) ACCENT else Color.TRANSPARENT, 22)
            tabViews[i].setTextColor(if (on) Color.WHITE else TEXT)
        }
    }

    private fun appMenu(a: AppEntry) {
        if (isPinned(a)) { toast("App fixo: fica sempre no início da lista"); return }
        val fav = favSet()
        val hid = hidSet()
        val k = appKey(a)
        val opts = arrayOf(
            if (fav.contains(k)) "Remover dos favoritos" else "Favoritar",
            if (hid.contains(k)) "Mostrar de novo" else "Ocultar do menu",
            "Fixar na barra de atalhos"
        )
        AlertDialog.Builder(this).setTitle(a.label).setItems(opts) { _, w ->
            if (w == 2) {
                pinToNav(a)
            } else {
                if (w == 0) {
                    if (!fav.remove(k)) fav.add(k)
                    prefs.edit().putStringSet("fav", fav).apply()
                } else {
                    if (!hid.remove(k)) hid.add(k)
                    prefs.edit().putStringSet("hid", hid).apply()
                }
                refreshApps()
            }
        }.show()
    }

    private fun pinToNav(a: AppEntry) {
        val names = Array(NAV_SLOTS) { i -> "Atalho " + (i + 1) + " · " + (navApp(i)?.label ?: "vazio") }
        AlertDialog.Builder(this).setTitle("Fixar " + a.label + " em qual atalho?")
            .setItems(names) { _, i ->
                prefs.edit().putString("nav$i", appKey(a)).apply()
                refreshNavSlots()
                toast(a.label + " fixado no atalho " + (i + 1))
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

    // ---------- barra inferior fixa (estilo DuDu) ----------

    private val NAV = 60
    private val NAV_SLOTS = 7
    private lateinit var navPlay: RailIcon
    private lateinit var navSub: TextView
    private lateinit var navTitle: TextView
    private lateinit var navBar: LinearLayout
    private lateinit var navHandle: View
    private var navHidden = false
    private val navSlots = ArrayList<FrameLayout>()
    private val NAVGREY = Color.parseColor("#2F6FC0")

    /** Rádio do Painel: aparece como app nos atalhos (padrão do atalho 4). */
    private fun radioEntry() = AppEntry("Rádio", packageName, AppUtils.RADIO_CLS, RadioGlyph())
    private fun isOwnRadio(a: AppEntry) = a.pkg == packageName && a.cls == AppUtils.RADIO_CLS

    private fun navApp(i: Int): AppEntry? {
        val k = prefs.getString("nav$i", null)
        if (k != null) {
            val all = listOf(radioEntry()) + apps
            all.firstOrNull { appKey(it) == k }?.let { return it }
            // atalhos antigos do Diagnóstico/Otimizar agora abrem as Ferramentas
            if (k.endsWith("DiagActivity") || k.endsWith("OtimizarActivity")) return all.firstOrNull { it.cls.endsWith("ToolsActivity") }
            return null
        }
        return when (i) {
            0 -> AppUtils.find(apps, "Maps", "Mapas")
            1 -> AppUtils.find(apps, "Deezer")
            2 -> AppUtils.find(apps, "ZLINK")
            3 -> radioEntry()
            else -> null
        }
    }

    private fun navKey(i: Int): String = prefs.getString("nav$i", null) ?: (navApp(i)?.let { appKey(it) } ?: "")

    /** Troca de lugar dois atalhos da barra (guarda os dois explicitamente). */
    private fun swapNav(a: Int, b: Int) {
        val ka = navKey(a); val kb = navKey(b)
        prefs.edit().putString("nav$a", kb).putString("nav$b", ka).apply()
        refreshNavSlots()
    }

    private var editNav = false
    private var editPill: View? = null

    /** Modo mover: qualquer atalho pode ser arrastado na hora, até tocar em Concluir. */
    private fun startNavEdit() {
        editNav = true
        val pill = text("Concluir", 24, Color.WHITE, true)
        pill.gravity = Gravity.CENTER
        pill.background = bg(Color.parseColor("#2F6FC0"), 22)
        pill.setPadding(d(34), d(10), d(34), d(10))
        pill.elevation = d(10).toFloat()
        pill.setOnClickListener { stopNavEdit() }
        val lp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        lp.bottomMargin = d(NAV + 14)
        findViewById<ViewGroup>(android.R.id.content).addView(pill, lp)
        editPill = pill
        refreshNavSlots()
        toast("Arraste qualquer atalho para mudar de lugar")
    }

    private fun stopNavEdit() {
        editNav = false
        editPill?.let { (it.parent as? ViewGroup)?.removeView(it) }; editPill = null
        refreshNavSlots()
    }
    private val tintCache = HashMap<Long, Drawable>()
    private val diagGlyph = DiagGlyph()
    private val otimGlyph = OtimGlyph()
    private val hubGlyph = HubGlyph()
    private val zlinkGlyph = ZlinkGlyph()
    private val iconBgNames = arrayOf("Azul", "Grafite", "Branco", "Verde", "Roxo", "Laranja", "Vermelho", "Sem fundo")
    private val iconBgColors = intArrayOf(0xFF2C4F86.toInt(), 0xFF2B3340.toInt(), 0xFFF1F4F9.toInt(), 0xFF1F7A5A.toInt(), 0xFF5B3FA0.toInt(), 0xFFC96A1A.toInt(), 0xFFB23A3A.toInt(), 0)
    private fun iconBg(): Int {
        val n = prefs.getString("iconbg", "Azul") ?: "Azul"
        val i = iconBgNames.indexOf(n)
        return iconBgColors[if (i < 0) 0 else i]
    }

    /** Ícone padronizado: mesmo fundo e bordas arredondadas; o desenho mantém a cor original do app. */
    private fun tintIcon(src: Drawable): Drawable {
        val bgc = iconBg()
        val key = (if (src is RadioGlyph || src is DiagGlyph) src.javaClass.name.hashCode() else System.identityHashCode(src)).toLong() * 4294967311L + (bgc.toLong() and 0xFFFFFFFFL)
        return tintCache.getOrPut(key) {
            try {
                val n = 128
                val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(bmp)
                if (src is RadioGlyph || src is DiagGlyph) {
                    // desenhados direto: só as linhas, sem fundo para eliminar
                    val gp0 = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                    gp0.style = android.graphics.Paint.Style.STROKE; gp0.strokeWidth = 2.3f
                    gp0.strokeCap = android.graphics.Paint.Cap.ROUND; gp0.strokeJoin = android.graphics.Paint.Join.ROUND
                    c.save(); c.scale(n / 24f, n / 24f)
                    if (src is RadioGlyph) { gp0.color = 0xFFF28A1E.toInt(); drawRadioFilled(c, gp0) } else if (src is ZlinkGlyph) { gp0.color = 0xFF1B9AAA.toInt(); drawZlink(c, gp0) } else if (src is HubGlyph) { gp0.color = 0xFF2F6FC0.toInt(); drawHub(c, gp0) } else if (src is OtimGlyph) { gp0.color = 0xFF1FB57A.toInt(); drawOtim(c, gp0) } else { gp0.color = 0xFF1FB8D0.toInt(); drawDiag(c, gp0) }
                    c.restore()
                } else {
                    val ob = src.copyBounds()
                    src.setBounds(0, 0, n, n); src.draw(c); src.bounds = ob
                }
                val px = IntArray(n * n); bmp.getPixels(px, 0, n, 0, 0, n, n)
                // 1) o ícone tem um fundo próprio (cor dominante)? então só o desenho passa
                var opaque = 0
                val hist = HashMap<Int, IntArray>()
                for (v in px) if ((v ushr 24) > 200) {
                    opaque++
                    val kq = ((Color.red(v) shr 4) shl 8) or ((Color.green(v) shr 4) shl 4) or (Color.blue(v) shr 4)
                    val h = hist.getOrPut(kq) { IntArray(4) }
                    h[0]++; h[1] += Color.red(v); h[2] += Color.green(v); h[3] += Color.blue(v)
                }
                var dom: IntArray? = null
                for (h in hist.values) if (dom == null || h[0] > dom[0]) dom = h
                val hasBg = dom != null && opaque > n * n * 0.55 && dom[0] > opaque * 0.4
                val br = if (hasBg) dom!![1] / dom[0] else 0
                val bgg = if (hasBg) dom!![2] / dom[0] else 0
                val bb = if (hasBg) dom!![3] / dom[0] else 0
                val mask = IntArray(n * n)
                for (k in px.indices) {
                    val v = px[k]
                    val al = (v ushr 24)
                    mask[k] = if (hasBg) {
                        val dd = Math.abs(Color.red(v) - br) + Math.abs(Color.green(v) - bgg) + Math.abs(Color.blue(v) - bb)
                        (dd * 255 / 150).coerceIn(0, 255) * al / 255
                    } else al
                }
                // 2) cor média do desenho; se for parecida com o fundo escolhido, usa branco/escuro
                var sr = 0L; var sg = 0L; var sb = 0L; var sw = 0L
                for (k in px.indices) { val a2 = mask[k]; if (a2 > 40) { val v = px[k]; sr += Color.red(v) * a2.toLong(); sg += Color.green(v) * a2.toLong(); sb += Color.blue(v) * a2.toLong(); sw += a2 } }
                val trans = bgc == 0
                val refc = if (trans) 0xFFEDF2FA.toInt() else bgc
                val dist = if (sw > 0) Math.abs((sr / sw).toInt() - Color.red(refc)) + Math.abs((sg / sw).toInt() - Color.green(refc)) + Math.abs((sb / sw).toInt() - Color.blue(refc)) else 999
                val bl = (Color.red(refc) * 30 + Color.green(refc) * 59 + Color.blue(refc) * 11) / 100
                val force = dist < 110
                val avgL = if (sw > 0) ((sr / sw) * 30 + (sg / sw) * 59 + (sb / sw) * 11) / 100 else 128L
                // desenho claro demais sobre fundo claro (ex.: Z-Link): escurece e satura para ler bem
                val drawn = src is RadioGlyph || src is DiagGlyph
                val boost = !force && !drawn && Math.abs(avgL - bl) < 70
                val fc = if (bl > 128) Color.parseColor("#22324A") else Color.WHITE
                val glyph = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
                val gp = IntArray(n * n) { k ->
                    val v = px[k]
                    val rgb = if (force) fc else if (boost) {
                        // mantém a cor original: só aumenta a saturação e escurece/clareia o tom
                        val hsv = FloatArray(3); Color.colorToHSV(v or (0xFF shl 24), hsv)
                        if (bl > 128) { hsv[1] = (hsv[1] * 1.6f + 0.18f).coerceAtMost(1f); hsv[2] = hsv[2].coerceIn(0.35f, 0.82f) }
                        else { hsv[1] = (hsv[1] * 1.3f).coerceAtMost(1f); hsv[2] = (hsv[2] * 1.2f + 0.2f).coerceAtMost(1f) }
                        Color.HSVToColor(hsv)
                    } else v
                    (mask[k] shl 24) or (rgb and 0x00FFFFFF)
                }
                glyph.setPixels(gp, 0, n, 0, 0, n, n)
                val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
                val oc = android.graphics.Canvas(out)
                val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
                pt.color = bgc
                if (!trans) oc.drawRoundRect(android.graphics.RectF(0f, 0f, n.toFloat(), n.toFloat()), n * 0.24f, n * 0.24f, pt)
                val m = if (trans) n * 0.06f else n * 0.17f
                val pb = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
                if (src is RadioGlyph || src is HubGlyph || src is ZlinkGlyph) {
                    // sombra leve embaixo do desenho, como nos ícones ao lado
                    val sm = Bitmap.createScaledBitmap(glyph, n / 6, n / 6, true)
                    val sp = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                    sp.colorFilter = android.graphics.PorterDuffColorFilter(0x4D000000, android.graphics.PorterDuff.Mode.SRC_IN)
                    oc.drawBitmap(sm, null, android.graphics.RectF(m, m + n * 0.03f, n - m, n - m + n * 0.03f), sp)
                }
                oc.drawBitmap(glyph, null, android.graphics.RectF(m, m, n - m, n - m), pb)
                android.graphics.drawable.BitmapDrawable(resources, out)
            } catch (e: Exception) { src }
        }
    }

    private fun slotMenu(i: Int) {
        val host = findViewById<ViewGroup>(android.R.id.content)
        val scrim = FrameLayout(this)
        scrim.setOnClickListener { host.removeView(scrim) }
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = bg(Color.WHITE, 24)
        card.elevation = d(14).toFloat()
        card.setPadding(d(10), d(10), d(10), d(10))
        fun item(glyph: String, label: String, tint: String, act: () -> Unit) {
            val r = LinearLayout(this)
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(d(10), d(8), d(22), d(8))
            val g = text(glyph, 26, Color.parseColor(tint), true)
            g.gravity = Gravity.CENTER
            g.background = oval(Color.parseColor("#EDF2FA"))
            r.addView(g, LinearLayout.LayoutParams(d(46), d(46)))
            val t = text(label, 24, TEXT, true)
            r.addView(t, LinearLayout.LayoutParams(WRAP, WRAP).also { it.leftMargin = d(16) })
            r.setOnClickListener { host.removeView(scrim); act() }
            card.addView(r, LinearLayout.LayoutParams(WRAP, d(62)))
        }
        item("✥", "Mover atalhos", "#2F6FC0") { startNavEdit() }
        item("⇄", "Trocar app", "#2F6FC0") { pickNavApp(i) }
        val loc = IntArray(2); navSlots[i].getLocationOnScreen(loc)
        val lp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START)
        lp.leftMargin = (loc[0] - d(70)).coerceAtLeast(d(12))
        lp.bottomMargin = d(NAV + 12)
        scrim.addView(card, lp)
        host.addView(scrim, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun refreshNavSlots() {
        for (i in navSlots.indices) {
            val slot = navSlots[i]
            slot.removeAllViews()
            val a = navApp(i)
            if (a != null) {
                slot.background = null
                val img = ImageView(this)
                if ((prefs.getString("iconstyle", "Padronizado") ?: "Padronizado") == "Padronizado") {
                    img.setImageDrawable(tintIcon(if (a.cls.endsWith("ToolsActivity") || a.cls.endsWith("OtimizarActivity") || a.cls.endsWith("DiagActivity")) hubGlyph else if (AppUtils.find(apps, "ZLINK")?.pkg == a.pkg) zlinkGlyph else a.icon))
                    val sz = if (editNav) 40 else 46
                    slot.addView(img, FrameLayout.LayoutParams(d(sz), d(sz), Gravity.CENTER))
                } else {
                    img.setImageDrawable(a.icon)
                    slot.addView(img, FrameLayout.LayoutParams(d(42), d(42), Gravity.CENTER))
                }
                if (editNav) slot.background = bg(Color.parseColor("#CFE0F7"), 12)
            } else {
                slot.background = bg(Color.parseColor(if (editNav) "#CFE0F7" else "#ECEFF4"), 11)
                val pl = RailIcon(this, 13)
                pl.tint = Color.parseColor("#9AA4B5")
                slot.addView(pl, FrameLayout.LayoutParams(d(26), d(26), Gravity.CENTER))
            }
        }
    }

    private fun pickNavApp(i: Int) {
        val hid = hidSet()
        val list = listOf(radioEntry()) + apps.filter { !hid.contains(appKey(it)) }
        AlertDialog.Builder(this).setTitle("Atalho " + (i + 1) + " da barra")
            .setItems(list.map { it.label }.toTypedArray()) { _, w ->
                prefs.edit().putString("nav$i", appKey(list[w])).apply()
                refreshNavSlots()
            }.show()
    }

    // segurar a casinha: trocar de launcher ou reiniciar o painel se travar
    private fun shizukuAction() {
        val li = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (li != null) { li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(li); return }
        toast("Baixando o Shizuku…")
        Thread {
            val f = Updater.shizukuApk(this)
            val msg = if (f == null) "Não consegui baixar o Shizuku" else Updater.install(this, f)
            ui.post { toast(msg) }
        }.start()
    }

    private fun launcherMenu() {
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val others = packageManager.queryIntentActivities(q, 0).filter { it.activityInfo.packageName != packageName }
        val names = ArrayList<String>()
        for (o in others) names.add("Abrir: " + o.loadLabel(packageManager))
        val shz = try { packageManager.getPackageInfo("moe.shizuku.privileged.api", 0); true } catch (e: Exception) { false }
        names.add(if (shz) "Abrir o Shizuku" else "Instalar o Shizuku (necessário)")
        names.add("↻  Reiniciar o painel")
        names.add("Escolher launcher padrão (Android)")
        AlertDialog.Builder(this).setTitle("Painel Hilux")
            .setItems(names.toTypedArray()) { _, i ->
                when {
                    i < others.size -> {
                        val a = others[i].activityInfo
                        try {
                            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                                .setClassName(a.packageName, a.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) { toast("Não consegui abrir esse launcher") }
                    }
                    i == others.size -> shizukuAction()
                    i == others.size + 1 -> {
                        toast("Reiniciando…")
                        ui.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 300)
                    }
                    else -> {
                        try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e: Exception) { try { startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Exception) { toast("Abra Configurações > Apps") } }
                    }
                }
            }.setNegativeButton("Fechar", null).show()
    }

    private fun goHome() {
        closeRadio()
        closeSettingsScreen()
        closeDrawer()
    }

    private fun setNavHidden(h: Boolean) {
        navHidden = h
        navBar.visibility = if (h) View.GONE else View.VISIBLE
        navHandle.visibility = if (h) View.VISIBLE else View.GONE
        val hh = resources.displayMetrics.heightPixels
        val k = if (h) 1f else (hh - d(NAV)) / hh.toFloat()
        root.animate().scaleX(k).scaleY(k).setDuration(180).start()
    }

    private fun buildNavHandle(): View {
        val hnd = FrameLayout(this)
        hnd.background = bg(Color.parseColor("#F4F7FC"), 16)
        val ic = RailIcon(this, 15)
        ic.tint = NAVGREY
        hnd.addView(ic, FrameLayout.LayoutParams(d(30), d(30), Gravity.CENTER))
        hnd.setOnClickListener { setNavHidden(false) }
        hnd.visibility = View.GONE
        navHandle = hnd
        return hnd
    }

    private fun buildNav(): LinearLayout {
        val n = LinearLayout(this)
        n.orientation = LinearLayout.HORIZONTAL
        n.gravity = Gravity.CENTER_VERTICAL
        n.setBackgroundColor(Color.WHITE)
        n.elevation = d(10).toFloat()
        n.setPadding(d(18), 0, d(18), 0)
        navBar = n

        fun icon(kind: Int, w: Int, lng: (() -> Unit)? = null, act: () -> Unit): RailIcon {
            val ic = RailIcon(this, kind)
            ic.tint = NAVGREY
            val box = FrameLayout(this)
            box.addView(ic, FrameLayout.LayoutParams(d(28), d(28), Gravity.CENTER))
            box.setOnClickListener { act() }
            if (lng != null) box.setOnLongClickListener { lng(); true }
            n.addView(box, LinearLayout.LayoutParams(d(w), MATCH))
            return ic
        }
        fun sep() {
            val v = View(this)
            v.setBackgroundColor(Color.parseColor("#E1E6EF"))
            val q = LinearLayout.LayoutParams(d(1), d(30))
            q.leftMargin = d(10); q.rightMargin = d(10)
            n.addView(v, q)
        }
        // o mini-player saiu da barra (o cartão de música da tela inicial já faz isso)
        navPlay = RailIcon(this, 11)
        navTitle = text("Música", 18, TEXT)
        navSub = text("Parado", 15, SUB)

        icon(8, 60) { setNavHidden(true) }
        icon(0, 56) { if (radioOpen) closeRadio() else if (setOpen) closeSettingsScreen() else if (drawerOpen) closeDrawer() }
        icon(10, 60, { launcherMenu() }) { goHome() }
        icon(12, 60) { if (drawerOpen) closeDrawer() else openDrawer() }
        sep()
        // volume − 18 +
        fun vbtn(t: String, up: Boolean) {
            val b = text(t, 34, NAVGREY)
            b.gravity = Gravity.CENTER
            b.setOnClickListener { changeVol(up) }
            n.addView(b, LinearLayout.LayoutParams(d(44), MATCH))
        }
        vbtn("−", false)
        navVolTv = text("0", 30, TEXT, true)
        navVolTv.gravity = Gravity.CENTER
        n.addView(navVolTv, LinearLayout.LayoutParams(d(56), MATCH))
        vbtn("+", true)
        sep()

        // atalhos de apps (toque abre, segurar: menu Mover / Trocar app, ou arrastar)
        fun slot(i: Int) {
            val sl = FrameLayout(this)
            var downX = 0f; var downY = 0f; var fired = false; var cur = i; var moved = false; var dragged = false
            var ghost: ImageView? = null
            val lp = Runnable {
                val a = navApp(i)
                if (a == null) { pickNavApp(i); return@Runnable }
                fired = true; cur = i; dragged = false
                sl.parent?.requestDisallowInterceptTouchEvent(true)
                sl.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                navSlots[i].alpha = 0.25f
                val g = ImageView(this); g.setImageDrawable(a.icon)
                g.scaleX = 1.3f; g.scaleY = 1.3f; g.elevation = d(12).toFloat()
                findViewById<ViewGroup>(android.R.id.content).addView(g, FrameLayout.LayoutParams(d(46), d(46), Gravity.TOP or Gravity.START))
                g.translationX = downX - d(23); g.translationY = downY - d(70)
                ghost = g
            }
            sl.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; fired = false; moved = false; cur = i; if (editNav) { if (navApp(i) != null) lp.run() } else v.postDelayed(lp, 380) }
                    MotionEvent.ACTION_MOVE -> {
                        if (!fired && (abs(e.rawX - downX) > d(16) || abs(e.rawY - downY) > d(16))) { moved = true; v.removeCallbacks(lp) }
                        val g = ghost
                        if (fired && (abs(e.rawX - downX) > d(24) || abs(e.rawY - downY) > d(24))) dragged = true
                        if (fired && g != null) {
                            g.translationX = e.rawX - d(23); g.translationY = e.rawY - d(70)
                            val loc = IntArray(2)
                            for (j in navSlots.indices) {
                                if (j == cur) continue
                                navSlots[j].getLocationOnScreen(loc)
                                if (e.rawX >= loc[0] - d(4) && e.rawX <= loc[0] + navSlots[j].width + d(4)) {
                                    swapNav(cur, j)
                                    navSlots[cur].alpha = 1f
                                    cur = j
                                    navSlots[cur].alpha = 0.25f
                                    break
                                }
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.removeCallbacks(lp)
                        ghost?.let { (it.parent as? ViewGroup)?.removeView(it) }; ghost = null
                        if (fired) {
                            for (s in navSlots) s.alpha = 1f
                            fired = false
                            if (!editNav && !dragged && e.actionMasked == MotionEvent.ACTION_UP) slotMenu(i)
                        }
                        else if (e.actionMasked == MotionEvent.ACTION_UP && !moved) {
                            if (!editNav) {
                                val a = navApp(i)
                                if (a == null) pickNavApp(i) else if (isOwnRadio(a)) openRadio() else AppUtils.launch(this, a)
                            }
                        }
                    }
                }
                true
            }
            navSlots.add(sl)
            val q = LinearLayout.LayoutParams(d(46), d(46))
            q.leftMargin = d(7); q.rightMargin = d(7)
            n.addView(sl, q)
        }
        for (i in 0 until NAV_SLOTS) slot(i)
        refreshNavSlots()
        if (!prefs.getBoolean("dock", true)) for (sl in navSlots) sl.visibility = View.GONE

        n.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        sep()
        icon(19, 54) {
            val nx = if (isNight) "Dia" else "Noite"
            prefs.edit().putString("daynight", nx).apply()
            applyDayNight()
            toast("Modo " + nx.lowercase())
        }
        icon(9, 54) { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        icon(5, 54) { openSettings(Settings.ACTION_WIFI_SETTINGS) }
        sep()
        icon(1, 54) { if (setOpen) closeSettingsScreen() else openSettingsScreen() }
        val clock = android.widget.TextClock(this)
        clock.format24Hour = "HH:mm"
        clock.format12Hour = "HH:mm"
        clock.timeZone = "America/Fortaleza"
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, d(28).toFloat())
        clock.setTextColor(TEXT)
        clock.gravity = Gravity.CENTER
        clock.setOnLongClickListener { openSettingsScreen(); true }
        n.addView(clock, LinearLayout.LayoutParams(d(96), MATCH))
        return n
    }

    // ---------- tela de ajustes em 3 colunas (estilo DuDu) ----------

    private var setOpen = false
    private var sCat = 0
    private var sPage = 0
    private lateinit var setScreen: FrameLayout
    private lateinit var railBox: LinearLayout
    private lateinit var subBox: LinearLayout
    private lateinit var setBody: LinearLayout

    private class SRow(
        val kind: Int, val title: String, val value: String = "", val key: String? = null,
        val opts: Array<String>? = null, val action: (() -> Unit)? = null
    )
    private class SPage(val name: String, val rows: () -> List<SRow>)
    private class SCat(val name: String, val icon: Int, val pages: List<SPage>)

    private fun sec(t: String) = SRow(0, t)
    private fun nav(t: String, v: String = "", a: (() -> Unit)? = null) = SRow(1, t, v, null, null, a)
    private fun soon(t: String) = SRow(1, t, "Em breve", null, null) { toast("Em breve") }
    private fun tog(t: String, key: String, def: Boolean) = SRow(2, t, if (def) "1" else "0", key)
    private fun seg(t: String, key: String, opts: Array<String>) = SRow(3, t, "", key, opts)

    private fun togGet(key: String, def: Boolean): Boolean =
        if (key == "@mic") !audio().isMicrophoneMute else prefs.getBoolean(key, def)

    private fun togSet(key: String, v: Boolean) {
        if (key == "@mic") { toggleMic(); return }
        prefs.edit().putBoolean(key, v).apply()
        if (key == "mapgoogle") applyMapGoogle(true)
        if (key == "dock") for (s in navSlots) s.visibility = if (v) View.VISIBLE else View.GONE
        if (key.startsWith("show_")) applyCards()
    }

    private fun appName(i: Int) = navApp(i)?.label ?: "Toque para escolher"

    // ---------- PIP: abre o app numa janela flutuante (quando o Android da multimídia permite) ----------
    private fun pipApp(i: Int): AppEntry? {
        val k = prefs.getString("pip$i", null) ?: return null
        return apps.firstOrNull { appKey(it) == k }
    }

    private fun pipName(i: Int) = pipApp(i)?.label ?: "Toque para escolher"

    private fun pickPipApp(i: Int) {
        val hid = hidSet()
        val list = apps.filter { !hid.contains(appKey(it)) }
        AlertDialog.Builder(this).setTitle("App do PIP " + (i + 1))
            .setItems(list.map { it.label }.toTypedArray()) { _, w ->
                prefs.edit().putString("pip$i", appKey(list[w])).apply()
                renderSettings()
            }.show()
    }

    private fun openPip(i: Int) {
        val a = pipApp(i)
        if (a == null) { pickPipApp(i); return }
        val dm = resources.displayMetrics
        val w = dm.widthPixels * 2 / 5
        val h = dm.heightPixels * 2 / 5
        val r = Rect(dm.widthPixels - w - d(20), dm.heightPixels - h - d(NAV) - d(20), dm.widthPixels - d(20), dm.heightPixels - d(NAV) - d(20))
        val it = Intent(Intent.ACTION_MAIN)
        it.addCategory(Intent.CATEGORY_LAUNCHER)
        it.setClassName(a.pkg, a.cls)
        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        try {
            val o = android.app.ActivityOptions.makeBasic().setLaunchBounds(r)
            closeSettingsScreen()
            startActivity(it, o.toBundle())
            toast("Abrindo " + a.label + " em janela (se o sistema permitir)")
        } catch (e: Exception) {
            toast("Não consegui abrir " + a.label)
        }
    }

    // ---------- fundo da tela inicial ----------
    private val bgNames = arrayOf("Azul claro", "Cinza claro", "Branco", "Verde suave", "Areia")
    private val bgColors = arrayOf(
        intArrayOf(Color.parseColor("#E4EAF3"), Color.parseColor("#EDF1F7")),
        intArrayOf(Color.parseColor("#E6E8EC"), Color.parseColor("#F0F1F4")),
        intArrayOf(Color.parseColor("#F2F4F8"), Color.parseColor("#FAFBFD")),
        intArrayOf(Color.parseColor("#E1EBE4"), Color.parseColor("#EDF4EF")),
        intArrayOf(Color.parseColor("#EBE5DA"), Color.parseColor("#F4F0E8")))

    private fun applyBackground() {
        val n = prefs.getString("bgname", bgNames[0]) ?: bgNames[0]
        val c = bgColors[bgNames.indexOf(n).coerceAtLeast(0)]
        val photo = java.io.File(filesDir, "bg.jpg")
        if (prefs.getBoolean("bgphoto", false) && photo.exists()) {
            val bmp = android.graphics.BitmapFactory.decodeFile(photo.path)
            if (bmp != null) { root.background = android.graphics.drawable.BitmapDrawable(resources, bmp); return }
        }
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, c)
        shellView?.setBackgroundColor(c[0])
    }

    private fun pickPhoto() {
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "image/*"
            startActivityForResult(i, 77)
        } catch (e: Exception) { toast("Não achei um app de fotos/arquivos") }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 91) {
            val cb = voiceCb; voiceCb = null
            val r = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (resultCode == RESULT_OK && cb != null && !r.isNullOrBlank()) cb(r.trim())
            return
        }
        if (requestCode != 77 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val o = android.graphics.BitmapFactory.Options()
            o.inJustDecodeBounds = true
            contentResolver.openInputStream(uri).use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (o.outWidth / (sample * 2) >= 1280 && o.outHeight / (sample * 2) >= 720) sample *= 2
            val o2 = android.graphics.BitmapFactory.Options()
            o2.inSampleSize = sample
            val src = contentResolver.openInputStream(uri).use { android.graphics.BitmapFactory.decodeStream(it, null, o2) } ?: return
            // recorta no formato da tela (1280x720) sem esticar
            val tw = 1280; val th = 720
            val sc = maxOf(tw / src.width.toFloat(), th / src.height.toFloat())
            val sw = (src.width * sc).toInt(); val sh = (src.height * sc).toInt()
            val scaled = android.graphics.Bitmap.createScaledBitmap(src, sw, sh, true)
            val out = android.graphics.Bitmap.createBitmap(scaled, (sw - tw) / 2, (sh - th) / 2, tw, th)
            java.io.File(filesDir, "bg.jpg").outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
            prefs.edit().putBoolean("bgphoto", true).apply()
            applyBackground()
            renderSettings()
            toast("Foto de fundo aplicada")
        } catch (e: Exception) { toast("Não consegui usar essa foto") }
    }

    private fun pickBackground() {
        AlertDialog.Builder(this).setTitle("Fundo da tela inicial").setItems(bgNames) { _, w ->
            prefs.edit().putString("bgname", bgNames[w]).putBoolean("bgphoto", false).apply()
            applyBackground()
            renderSettings()
        }.show()
    }

    private fun pickNumber(title: String, key: String, opts: Array<String>) {
        AlertDialog.Builder(this).setTitle(title).setItems(opts) { _, w ->
            prefs.edit().putString(key, opts[w]).apply(); renderSettings()
        }.show()
    }

    private fun setCats(): List<SCat> {
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" }
        fun open(vararg w: String) = { AppUtils.launch(this, AppUtils.find(apps, *w)) }
        return listOf(
            SCat("Sistema", 1, listOf(
                SPage("Idioma") { listOf(
                    sec("Idioma do sistema e do GPS"),
                    nav("Idioma do Android", "Escolha Português (Brasil)") {
                        try { startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast("Abra Ajustes > Sistema > Idioma") }
                    },
                    nav("Voz do Android (texto para fala)", "Idioma e motor da voz") { openTtsSettings() },
                    nav("Voz do Google Maps", "Passo a passo para trocar para português") { voiceHelp("Google Maps", "com.google.android.apps.maps",
                        "1. No Maps, toque na sua foto (canto de cima) → Configurações.\n2. Configurações de navegação → Volume e voz do guia → Idioma da voz.\n3. Escolha Português (Brasil).\n\nSe a opção não aparecer, troque também o Idioma do Android para Português (Brasil).") },
                    nav("Voz do Waze", "Passo a passo para trocar para português") { voiceHelp("Waze", "com.waze",
                        "1. No Waze, toque em Meu Waze → Configurações (engrenagem).\n2. Voz e som → Idioma da voz.\n3. Escolha Português (Brasil).") },
                    nav("Testar voz em português", "O painel fala uma frase de teste") { testVoice() }) },
                SPage("Horário") { listOf(
                    sec("Horário"),
                    nav("Fuso horário", "Fortaleza (UTC-3)") { fixTimeZone(true) },
                    nav("Corrigir horário agora") { fixTimeZone(true) }) },
                SPage("Atualização") { listOf(
                    sec("Atualização do Painel"),
                    tog("Atualizar sozinho", "autoupd", true),
                    nav("Shizuku", if (try { packageManager.getPackageInfo("moe.shizuku.privileged.api", 0); true } catch (e: Exception) { false }) "instalado: toque para abrir" else "não instalado: toque para baixar e instalar") {
                        val pk = "moe.shizuku.privileged.api"
                        val li = packageManager.getLaunchIntentForPackage(pk)
                        if (li != null) { li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(li) }
                        else {
                            toast("Baixando o Shizuku…")
                            Thread {
                                val f = Updater.shizukuApk(this)
                                val msg = if (f == null) "Não consegui baixar o Shizuku" else Updater.install(this, f)
                                ui.post { toast(msg) }
                            }.start()
                        }
                    },
                    nav("Estado da atualização", prefs.getString("updstat", "ainda não verificou") ?: "") { ui.removeCallbacks(updRun); ui.post(updRun); toast("Verificando agora…") },
                    nav("Versão instalada", ver),
                    nav("Atualizar versão", "GitHub") { closeSettingsScreen(); checkUpdate() }) },
                SPage("Conexões") { listOf(
                    sec("Internet e rede"),
                    nav("Internet do celular", "Rotina automática") { connectInternet() },
                    nav("Wi-Fi") { openSettings(Settings.ACTION_WIFI_SETTINGS) },
                    nav("Bluetooth") { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) },
                    nav("Hotspot") { openTether() }) },
                SPage("Android") { listOf(
                    sec("Sistema original"),
                    nav("Configurações do Android") { openSettings(Settings.ACTION_SETTINGS) }) }
            )),
            SCat("Início", 2, listOf(
                SPage("Layout") { listOf(
                    sec("Configurações básicas"),
                    sec("Cartões da tela inicial"),
                    tog("Velocidade e atalhos (Wi-Fi, som, microfone)", "show_speed", true),
                    tog("Música", "show_music", true),
                    tog("Motor e bateria", "show_motor", false),
                    tog("Relógio e data", "show_clock", false),
                    sec("Ao iniciar"),
                    seg("Tela inicial", "bigstart", arrayOf("Mapa + Hilux", "Mapa grande")),
                    sec("Barra de atalhos (DOCK)"),
                    tog("Modo dirigindo (mapa grande em movimento)", "drive", true),
                    tog("Mostrar limite de velocidade da via", "speedlim", true),
                    tog("Mostrar atalhos na barra inferior", "dock", true),
                    nav("Atalho 1", appName(0)) { pickNavApp(0) },
                    nav("Atalho 2", appName(1)) { pickNavApp(1) },
                    nav("Atalho 3", appName(2)) { pickNavApp(2) },
                    nav("Atalho 4", appName(3)) { pickNavApp(3) },
                    nav("Atalho 5", appName(4)) { pickNavApp(4) },
                    nav("Restaurar atalhos padrão") {
                        prefs.edit().remove("nav0").remove("nav1").remove("nav2").remove("nav3").remove("nav4").apply(); refreshNavSlots(); renderSettings(); toast("Atalhos restaurados")
                    }) },
                SPage("Ícones") { listOf(
                    sec("Barra de atalhos"),
                    seg("Estilo dos ícones", "iconstyle", arrayOf("Original", "Padronizado")),
                    seg("Cor do fundo", "iconbg", iconBgNames)) },
                SPage("Apps") { listOf(
                    sec("Menu de apps"),
                    nav("Apps favoritos", "") { closeSettingsScreen(); tab = 1; refreshApps(); openDrawer() },
                    nav("Apps ocultos", "") { closeSettingsScreen(); tab = 3; refreshApps(); openDrawer() },
                    nav("Pasta Carro", "") { closeSettingsScreen(); tab = 2; refreshApps(); openDrawer() }) },
                SPage("PIP") { listOf(
                    sec("Janela flutuante (PIP)"),
                    nav("App PIP 1", pipName(0)) { pickPipApp(0) },
                    nav("App PIP 2", pipName(1)) { pickPipApp(1) },
                    nav("App PIP 3", pipName(2)) { pickPipApp(2) },
                    sec("Abrir agora"),
                    nav("Abrir PIP 1", "") { openPip(0) },
                    nav("Abrir PIP 2", "") { openPip(1) },
                    nav("Abrir PIP 3", "") { openPip(2) },
                    sec("PIP duplo"),
                    tog("Ativar PIP duplo", "dualpip", false)) },
                SPage("Dia/Noite") { listOf(
                    sec("Tema"),
                    seg("Modo", "daynight", arrayOf("Farol", "Automático", "Dia", "Noite")),
                    seg("Escurecer à noite", "nightdim", arrayOf("Leve", "Nenhum", "Médio", "Forte"))) },
                SPage("Fundo") { listOf(
                    sec("Fundo da tela inicial"),
                    nav("Fundo atual", prefs.getString("bgname", "Azul claro") ?: "Azul claro") { pickBackground() },
                    nav("Foto de fundo", if (prefs.getBoolean("bgphoto", false)) "Em uso" else "Escolher foto") { pickPhoto() },
                    nav("Remover foto de fundo", "") { prefs.edit().putBoolean("bgphoto", false).apply(); applyBackground(); renderSettings() },
                    soon("Fundo por terreno (câmera)")) },
                SPage("Mapa") { listOf(
                    sec("Rota e trânsito na tela inicial"),
                    tog("Google Maps no lugar do mapa prévia", "mapgoogle", false),
                    nav("Ativar janelas livres (ajuda)", if (freeformOn()) "Ligadas" else "Desligadas") { freeformHelp() },
                    nav("Chave TomTom (trânsito ao vivo)", if ((prefs.getString("tomtom_key", "") ?: "").isNotEmpty()) "Configurada" else "Não configurada") {
                        askDestination("Cole a chave TomTom", prefs.getString("tomtom_key", "") ?: "", false) { k -> prefs.edit().putString("tomtom_key", k.trim()).apply(); refreshFlow(); renderSettings() }
                    },
                    nav("Como conseguir a chave (grátis)", "developer.tomtom.com") {
                        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developer.tomtom.com/user/register")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast("Abra developer.tomtom.com") }
                    },
                    nav("Limpar a rota da tela inicial", "") { clearRoute() }) },
                SPage("Barra de navegação") { listOf(
                    sec("Barra inferior"),
                    tog("Mostrar relógio", "showclock", true)) }
            )),
            SCat("Veículo", 3, listOf(
                SPage("Carro") { listOf(
                    sec("Apps do carro"),
                    nav("Ajustes do carro", "Car Settings", open("Car Settings")),
                    nav("Carro original", "", open("Original Car")),
                    nav("Câmera 360°", "", open("360")),
                    nav("Ferramentas Painel", "", open("Ferramentas"))) },
                SPage("CANBUS") { listOf(
                    sec("CANBUS"),
                    nav("Caixa CAN", "Sem CANBUS"),
                    soon("Configurações do CANBUS")) },
                SPage("Câmera de ré") { listOf(
                    sec("Câmera de ré"),
                    nav("Entrada de vídeo (Avin)", "", open("Avin")),
                    soon("Linhas de guia")) },
                SPage("Volante (SWC)") { listOf(
                    sec("Botões do volante"),
                    nav("Aprender botões", "Car Settings", open("Car Settings"))) },
                SPage("Fábrica") { listOf(
                    sec("Parâmetros de fábrica"),
                    nav("Abrir ajustes de fábrica", "", open("Car Settings")),
                    nav("Faixa do rádio", "Região Brasil 87,5–108")) }
            )),
            SCat("Som", 4, listOf(
                SPage("Volume") { listOf(
                    sec("Volume"),
                    nav("Aumentar volume", "+") { changeVol(true) },
                    nav("Diminuir volume", "−") { changeVol(false) }) },
                SPage("Equalizador") { listOf(
                    sec("Equalizador"),
                    nav("Abrir equalizador", "DspSetting", open("Dsp"))) },
                SPage("Música") { listOf(
                    sec("Música que está tocando"),
                    nav("Acesso à música", if (listenerOk()) "Liberado" else "Toque para liberar") {
                        try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (e: Exception) { toast("Abra Ajustes > Notificações > Acesso") }
                    },
                    tog("Mostrar letra (precisa de internet)", "lyrics", true)) },
                SPage("Microfone") { listOf(
                    sec("Microfone"),
                    tog("Microfone ligado", "@mic", true)) }
            )),
            SCat("Interação", 6, listOf(
                SPage("Gestos") { listOf(
                    sec("Gestos"),
                    tog("Deslizar para a esquerda abre os apps", "swipe", true)) }
            )),
            SCat("Dispositivo", 5, listOf(
                SPage("OBD") { listOf(
                    sec("Leitura do motor (OBD-II)"),
                    soon("Conectar adaptador OBD-II"),
                    nav("Temperatura limite do motor", prefs.getString("tmax", "105") + " °C") { pickNumber("Limite do motor (°C)", "tmax", arrayOf("95", "100", "105", "110")) },
                    nav("Testar alertas", "") { closeSettingsScreen(); testAlerts() },
                    tog("Aviso por voz dos alertas", "voice", true),
                    nav("Testar a voz", "Ouvir um aviso") { speak("Atenção. Temperatura do motor alta. Pare em local seguro.", true) }) },
                SPage("TPMS") { listOf(
                    sec("Pressão dos pneus (TPMS)"),
                    nav("Categoria", "Sem CANBUS"),
                    nav("Pressão mínima", (prefs.getString("pmin", "29.0") ?: "29.0")) { pickNumber("Pressão mínima", "pmin", arrayOf("26.0", "27.0", "28.0", "29.0", "30.0", "32.0")) },
                    nav("Pressão máxima", (prefs.getString("pmax", "50.8") ?: "50.8")) { pickNumber("Pressão máxima", "pmax", arrayOf("40.0", "45.0", "50.8", "55.0")) },
                    seg("Unidade", "tpmsunit", arrayOf("BAR", "KPA", "PSI")),
                    sec("Trocar sensor TPMS"),
                    nav("Sensor FL", "Dianteiro esquerdo"), nav("Sensor FR", "Dianteiro direito"),
                    nav("Sensor RL", "Traseiro esquerdo"), nav("Sensor RR", "Traseiro direito")) },
                SPage("Temperatura") { listOf(
                    sec("Temperatura"),
                    nav("Unidade", "°C")) }
            )),
            SCat("Outros", 6, listOf(
                SPage("Laboratório") { listOf(
                    sec("Outras funções"),
                    nav("Configurações do Android") { openSettings(Settings.ACTION_SETTINGS) },
                    sec("Ajustar a interface"),
                    tog("Ampliar toda a interface dos ajustes", "bigui", false)) }
            )),
            SCat("Sobre", 7, listOf(
                SPage("Painel Hilux") { listOf(
                    sec("Sobre"),
                    nav("Painel Hilux", "Versão $ver"),
                    nav("Veículo", "Hilux 2011 3.0"),
                    nav("Multimídia", "GearForce GR5-360 · Android 13"),
                    sec("Ajuda"),
                    nav("Tutorial de boas-vindas", "Rever o passo a passo") { closeSettingsScreen(); showTour(0) },
                    nav("Novidades desta versão", "Ver o que mudou") { closeSettingsScreen(); showNews() }) }
            ))
        )
    }

    private fun buildSettingsScreen() {
        setScreen = FrameLayout(this)
        setScreen.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#E6ECF8"), Color.parseColor("#EAF2EE")))
        setScreen.visibility = View.GONE
        setScreen.elevation = d(22).toFloat()
        // cartão 1: categorias
        railBox = LinearLayout(this)
        railBox.orientation = LinearLayout.VERTICAL
        railBox.background = bg(Color.WHITE, 30)
        railBox.elevation = d(6).toFloat()
        railBox.setPadding(d(14), d(16), d(14), d(10))
        setScreen.addView(railBox, pv(76, 52, 212, 548))
        // cartão 2: subpáginas
        subBox = LinearLayout(this)
        subBox.orientation = LinearLayout.VERTICAL
        subBox.background = bg(Color.WHITE, 30)
        subBox.elevation = d(6).toFloat()
        subBox.setPadding(d(12), d(16), d(12), d(10))
        setScreen.addView(subBox, pv(300, 52, 168, 548))
        // cartão 3: conteúdo
        val sc = ScrollView(this)
        sc.isVerticalScrollBarEnabled = false
        sc.background = bg(Color.WHITE, 30)
        sc.elevation = d(6).toFloat()
        clipRound(sc, 30)
        setBody = LinearLayout(this)
        setBody.orientation = LinearLayout.VERTICAL
        setBody.setPadding(d(30), d(26), d(30), d(22))
        sc.addView(setBody, ViewGroup.LayoutParams(MATCH, WRAP))
        setScreen.addView(sc, pv(480, 52, 724, 548))
        root.addView(setScreen, FrameLayout.LayoutParams(MATCH, MATCH))
        renderSettings()
    }

    private fun renderSettings() {
        val cats = setCats()
        if (sCat >= cats.size) sCat = 0
        val cat = cats[sCat]
        if (sPage >= cat.pages.size) sPage = 0

        railBox.removeAllViews()
        fun railItem(icon: Int, label: String, on: Boolean, click: () -> Unit) {
            val it = LinearLayout(this)
            it.orientation = LinearLayout.HORIZONTAL
            it.gravity = Gravity.CENTER_VERTICAL
            it.setPadding(d(16), 0, d(6), 0)
            val dark = on
            if (on) it.background = bg(ACCENT, 20)
            else if (icon == 0) it.background = bg(Color.parseColor("#F3F6FB"), 22)
            val ic = RailIcon(this, icon)
            ic.tint = if (dark) Color.WHITE else Color.parseColor("#4A5568")
            it.addView(ic, LinearLayout.LayoutParams(d(24), d(24)))
            val t = text(label, 19, if (dark) Color.WHITE else Color.parseColor("#4A5568"), dark)
            t.setPadding(d(14), 0, 0, 0)
            it.addView(t)
            it.setOnClickListener { click() }
            railBox.addView(it, LinearLayout.LayoutParams(MATCH, d(56)).also { q -> q.bottomMargin = d(4) })
        }
        railItem(0, "Voltar", false) { closeSettingsScreen() }
        for (i in cats.indices) railItem(cats[i].icon, cats[i].name, i == sCat) { sCat = i; sPage = 0; renderSettings() }

        subBox.removeAllViews()
        for (i in cat.pages.indices) {
            val on = i == sPage
            val t = text(cat.pages[i].name, 20, if (on) ACCENT else Color.parseColor("#6B7686"), on)
            t.gravity = Gravity.CENTER_VERTICAL
            t.setPadding(d(16), 0, d(8), 0)
            if (on) t.background = bg(Color.parseColor("#E8F0FC"), 18)
            t.setOnClickListener { sPage = i; renderSettings() }
            subBox.addView(t, LinearLayout.LayoutParams(MATCH, d(54)).also { q -> q.bottomMargin = d(4) })
        }

        setBody.removeAllViews()
        setBody.addView(text(cat.pages[sPage].name, 32, TEXT, true))
        for (r in cat.pages[sPage].rows()) {
            when (r.kind) {
                0 -> {
                    val t = text(r.title.uppercase(), 15, Color.parseColor("#7B8798"), true)
                    t.letterSpacing = 0.08f
                    val q = LinearLayout.LayoutParams(WRAP, WRAP)
                    q.topMargin = d(18); q.bottomMargin = d(10); q.leftMargin = d(4)
                    setBody.addView(t, q)
                }
                else -> setBody.addView(settingRow(r), LinearLayout.LayoutParams(MATCH, d(66)).also { it.bottomMargin = d(9); if (setBody.childCount == 1) it.topMargin = d(14) })
            }
        }
    }


    // texto do botão "?" de cada ajuste
    private fun helpFor(t: String): String? {
        val h = mapOf(
            "Horário" to "",
            "Fuso horário" to "Define o fuso usado pelo relógio do Painel (Fortaleza, UTC-3). Se o relógio da multimídia estiver adiantado ou atrasado, toque para corrigir.",
            "Corrigir horário agora" to "Ajusta o fuso e a hora do Painel agora, sem esperar. Use quando o relógio aparecer errado depois de religar o carro.",
            "Estado da atualização" to "Mostra o que a atualização automática fez por último. Tocar verifica agora."
            , "Atualizar sozinho" to "O painel procura versão nova a cada 20 minutos e instala sozinho, só com o carro parado. Precisa de internet.",
            "Versão instalada" to "Mostra qual versão do Painel está instalada nesta multimídia.",
            "Atualizar versão" to "Procura no GitHub uma versão mais nova do Painel, baixa e pede para instalar. Precisa de internet.",
            "Internet do celular" to "Liga a internet do iPhone para a multimídia (compartilhamento). É a rotina automática que o botão de Wi-Fi da tela inicial também usa.",
            "Wi-Fi" to "Abre as configurações de Wi-Fi do Android para escolher a rede ou o hotspot do celular.",
            "Bluetooth" to "Abre as configurações de Bluetooth do Android para parear ou trocar de celular.",
            "Hotspot" to "Abre as configurações de compartilhamento de internet (zona Wi-Fi) da multimídia.",
            "Idioma do Android" to "Abre a tela de idioma do sistema. Escolha Português (Brasil) em primeiro para notificações e textos do sistema virem em português.",
            "Voz do Android (texto para fala)" to "Abre as configurações de voz do Android, onde se escolhe o idioma da voz que lê avisos do sistema.",
            "Voz do Google Maps" to "Abre o Google Maps. A voz da navegação é ajustada dentro dele: sua foto > Configurações > Configurações de navegação > Voz do guia.",
            "Configurações do Android" to "Abre as configurações originais do Android da multimídia.",
            "Velocidade e atalhos (Wi-Fi, som, microfone)" to "Mostra ou esconde o cartão com a velocidade do GPS e os três botões de Wi-Fi, som e microfone.",
            "Música" to "Mostra ou esconde o cartão do player de música na tela inicial.",
            "Motor e bateria" to "Mostra ou esconde o cartão de temperatura do motor e tensão da bateria. Só mostra números com um adaptador OBD-II conectado; por isso vem desligado.",
            "Relógio e data" to "Mostra ou esconde o cartão grande de hora e data. O relógio já aparece na barra de baixo, por isso vem desligado.",
            "Tela inicial" to "Escolhe como a tela inicial abre: mapa pequeno com a Hilux, ou mapa grande.",
            "Mostrar atalhos na barra inferior" to "Liga ou desliga os quadradinhos de atalho de apps na barra de baixo.",
            "Atalho 1" to "Escolhe qual app abre neste atalho da barra de baixo.",
            "Atalho 2" to "Escolhe qual app abre neste atalho da barra de baixo.",
            "Atalho 3" to "Escolhe qual app abre neste atalho da barra de baixo.",
            "Atalho 4" to "Escolhe qual app abre neste atalho da barra de baixo.",
            "Atalho 5" to "Escolhe qual app abre neste atalho da barra de baixo.",
            "Restaurar atalhos padrão" to "Volta os atalhos da barra de baixo para os apps originais.",
            "Apps favoritos" to "Escolhe quais apps aparecem na aba Favoritos do menu de apps.",
            "Apps ocultos" to "Esconde apps que você não quer ver no menu de apps.",
            "Pasta Carro" to "Escolhe quais apps ficam agrupados na aba Carro do menu de apps.",
            "App PIP 1" to "Escolhe o app que abre em janela pequena flutuante (PIP) no canto da tela, por cima do Painel.",
            "App PIP 2" to "Escolhe o app que abre em janela pequena flutuante (PIP) no canto da tela, por cima do Painel.",
            "App PIP 3" to "Escolhe o app que abre em janela pequena flutuante (PIP) no canto da tela, por cima do Painel.",
            "Abrir PIP 1" to "Abre agora o app PIP 1 em janela flutuante.",
            "Abrir PIP 2" to "Abre agora o app PIP 2 em janela flutuante.",
            "Abrir PIP 3" to "Abre agora o app PIP 3 em janela flutuante.",
            "Ativar PIP duplo" to "Permite abrir duas janelas flutuantes ao mesmo tempo.",
            "Escurecer à noite" to "Quanto a tela escurece com o farol aceso. Leve é o padrão; Nenhum deixa a tela como de dia.",
            "Modo" to "Define o escurecimento da tela: Automático (noite das 18h às 5h), Farol (escurece só com o farol aceso e depois das 18h), Dia ou Noite fixo.",
            "Fundo atual" to "Escolhe a cor de fundo da tela inicial.",
            "Foto de fundo" to "Usa uma foto sua como fundo da tela inicial.",
            "Remover foto de fundo" to "Tira a foto de fundo e volta para a cor escolhida.",
            "Fundo por terreno (câmera)" to "Em breve: o fundo mudaria conforme o terreno visto pela câmera. Ainda não disponível.",
            "Modo dirigindo (mapa grande em movimento)" to "Quando o carro passa de 25 km/h por alguns segundos, o mapa aumenta sozinho e os cartões menores somem. Ao parar por 10 segundos, volta ao normal. Se você tocar em Recolher, ele para de aumentar até o carro parar.",
            "Mostrar limite de velocidade da via" to "Mostra no cartão de velocidade a placa com o limite da via e deixa o número vermelho quando você passa. O limite vem do OpenStreetMap e pode estar desatualizado ou faltar em algumas ruas. Precisa de internet.",
            "Mostrar relógio" to "Mostra ou esconde o relógio no canto direito da barra de baixo.",
            "Ajustes do carro" to "Abre os ajustes originais do carro da multimídia.",
            "Carro original" to "Abre o aplicativo original do carro, com as informações de fábrica.",
            "Câmera 360°" to "Abre o aplicativo da câmera 360° da multimídia.",
            "Ferramentas Painel" to "Abre as ferramentas do Painel: Diagnóstico (lê os sinais do carro) e Otimizar (libera memória).",
            "Caixa CAN" to "Mostra se há uma caixa CANBUS ligada ao carro. Sem ela não há leitura de portas, combustível etc.",
            "Configurações do CANBUS" to "Em breve: ajustes da caixa CANBUS. Ainda não disponível.",
            "Entrada de vídeo (Avin)" to "Abre os ajustes da entrada de vídeo usada pela câmera de ré.",
            "Linhas de guia" to "Em breve: linhas de orientação sobre a câmera de ré. Ainda não disponível.",
            "Aprender botões" to "Abre o ajuste de botões do volante para você ensinar o que cada tecla faz.",
            "Abrir ajustes de fábrica" to "Abre as configurações de fábrica da multimídia. Mexa só se souber o que está fazendo.",
            "Faixa do rádio" to "Mostra a região da faixa de FM usada pelo rádio (Brasil, 87,5 a 108 MHz).",
            "Aumentar volume" to "Aumenta o volume da música em um passo.",
            "Diminuir volume" to "Diminui o volume da música em um passo.",
            "Abrir equalizador" to "Abre o equalizador de som da multimídia.",
            "Acesso à música" to "Permite que o Painel leia título, artista e capa da música do player. Se estiver como 'Toque para liberar', toque e ative o Painel Hilux.",
            "Mostrar letra (precisa de internet)" to "Mostra a letra da música em tempo real no cartão de música. Busca a letra na internet.",
            "Microfone ligado" to "Liga ou desliga o microfone da multimídia.",
            "Deslizar para a esquerda abre os apps" to "Ao deslizar o dedo para a esquerda na tela inicial, abre o menu de apps.",
            "Temperatura limite do motor" to "Temperatura a partir da qual o Painel mostra o alerta de motor quente. Só funciona com OBD-II.",
            "Testar alertas" to "Mostra os alertas na tela para você ver como ficam.",
            "Aviso por voz dos alertas" to "Fala o alerta em voz alta, para você não precisar olhar a tela enquanto dirige.",
            "Testar a voz" to "Toca um aviso de exemplo para você ajustar o volume.",
            "Tutorial de boas-vindas" to "Mostra de novo as três telas de boas-vindas: rádio, menu de apps e configurações.",
            "Novidades desta versão" to "Lista o que mudou na última atualização do painel.",
            "Categoria" to "Tipo de sensor de pneus. Sem CANBUS, não há leitura de pneus.",
            "Pressão mínima" to "Pressão abaixo da qual o Painel avisa pneu baixo.",
            "Pressão máxima" to "Pressão acima da qual o Painel avisa pneu muito cheio.",
            "Unidade" to "Unidade usada nas medidas (pressão ou temperatura).",
            "Sensor FL" to "Sensor do pneu dianteiro esquerdo.",
            "Sensor FR" to "Sensor do pneu dianteiro direito.",
            "Sensor RL" to "Sensor do pneu traseiro esquerdo.",
            "Sensor RR" to "Sensor do pneu traseiro direito.",
            "Conectar adaptador OBD-II" to "Em breve: conexão com um adaptador OBD-II Bluetooth para ler temperatura do motor e bateria. Ainda não disponível.",
            "Ampliar toda a interface dos ajustes" to "Aumenta o tamanho dos textos e botões desta tela de ajustes.",
            "Painel Hilux" to "Versão do Painel instalada.",
            "Veículo" to "Modelo do veículo em que o Painel foi feito.",
            "Multimídia" to "Modelo da multimídia e versão do Android.",
            "Chave TomTom (trânsito ao vivo)" to "Chave gratuita da TomTom que libera o trânsito ao vivo na rota do mapa (cores nos trechos lentos e o atraso). Sem ela a rota aparece sem trânsito.",
            "Como conseguir a chave (grátis)" to "Abre o site da TomTom para você criar uma conta gratuita e gerar a chave.",
            "Limpar a rota da tela inicial" to "Apaga a rota e a faixa de tempo do mapa da tela inicial."
        )
        val r = h[t] ?: return null
        return if (r.isEmpty()) null else r
    }

    private fun showHelp(title: String, text: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("Entendi", null).show()
    }

    private fun settingRow(r: SRow): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = bg(Color.parseColor("#F3F6FB"), 18)
        row.setPadding(d(22), 0, d(18), 0)
        row.addView(text(r.title, 21, TEXT), LinearLayout.LayoutParams(0, WRAP, 1f))
        helpFor(r.title)?.let { ht ->
            val q = text("?", 16, Color.parseColor("#9AA4B5"), true)
            q.gravity = Gravity.CENTER
            q.background = oval(Color.parseColor("#F0F2F6"))
            q.setOnClickListener { showHelp(r.title, ht) }
            val qp = LinearLayout.LayoutParams(d(34), d(34))
            qp.rightMargin = d(14)
            row.addView(q, qp)
        }
        when (r.kind) {
            1 -> {
                if (r.value.isNotEmpty()) {
                    val v = text(r.value, 19, SUB)
                    v.setPadding(0, 0, d(12), 0)
                    row.addView(v)
                }
                if (r.action != null) {
                    val ch = text("›", 26, Color.parseColor("#7B8698"), true)
                    ch.gravity = Gravity.CENTER
                    ch.background = oval(Color.parseColor("#F0F2F6"))
                    row.addView(ch, LinearLayout.LayoutParams(d(34), d(34)))
                    row.setOnClickListener { r.action.invoke() }
                }
            }
            2 -> {
                val key = r.key ?: ""
                val tv = ToggleView(this, togGet(key, r.value == "1"))
                row.addView(tv, LinearLayout.LayoutParams(d(56), d(30)))
                row.setOnClickListener {
                    val n = !tv.on
                    togSet(key, n)
                    tv.on = if (key == "@mic") togGet(key, true) else n
                    tv.invalidate()
                }
            }
            3 -> {
                val opts = r.opts ?: arrayOf()
                val key = r.key ?: ""
                val cur = prefs.getString(key, opts.firstOrNull() ?: "") ?: ""
                val box = LinearLayout(this)
                box.orientation = LinearLayout.HORIZONTAL
                box.background = bg(Color.parseColor("#EEF1F6"), 10)
                box.setPadding(d(3), d(3), d(3), d(3))
                for (o in opts) {
                    val on = o == cur
                    val t = text(o, 19, if (on) Color.WHITE else TEXT)
                    t.gravity = Gravity.CENTER
                    t.setPadding(d(16), d(7), d(16), d(7))
                    if (on) t.background = bg(ACCENT, 8)
                    t.setOnClickListener { prefs.edit().putString(key, o).apply(); if (key.startsWith("icon")) refreshNavSlots(); renderSettings() }
                    box.addView(t)
                }
                row.addView(box)
            }
        }
        return row
    }

    private lateinit var radioScreen: RadioScreen
    private var radioOpen = false

    private fun buildRadioScreen() {
        radioScreen = RadioScreen(this, { d(it) }) { closeRadio() }
        RadioPlayer.init(this)
        RadioPlayer.onStart = { ui.post { pauseOthers() } }
        RadioPlayer.onChange2 = { ui.post { refreshStates() } }
        radioScreen.visibility = View.GONE
        radioScreen.elevation = d(24).toFloat()
        root.addView(radioScreen, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun openRadio() {
        radioOpen = true
        radioScreen.open()
        radioScreen.visibility = View.VISIBLE
    }

    private fun closeRadio() {
        radioOpen = false
        radioScreen.visibility = View.GONE
    }

    private fun openSettingsScreen() {
        if (setOpen) return
        setOpen = true
        RouteOverlay.paused = true
        renderSettings()
        setScreen.visibility = View.VISIBLE
    }

    private fun closeSettingsScreen() {
        if (!setOpen) return
        setOpen = false
        RouteOverlay.paused = drawerOpen; if (!drawerOpen) osm?.postInvalidate()
        setScreen.visibility = View.GONE
    }
}
