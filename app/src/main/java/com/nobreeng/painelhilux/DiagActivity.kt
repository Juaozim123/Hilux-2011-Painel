package com.nobreeng.painelhilux

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.content.ClipData
import android.content.ClipboardManager
import android.database.ContentObserver
import android.graphics.Color
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.view.InputDevice
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.view.KeyEvent
import android.hardware.usb.UsbManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import java.io.File
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnóstico completo. Mostra, em tempo real, tudo que muda no sistema quando você
 * aciona algo no carro (farol, freio, ré, ar-condicionado, porta...), e um resumo do
 * que a multimídia tem (sensores, apps de fábrica, serviços, Bluetooth).
 * Só LÊ informações. Não envia comandos ao carro.
 */
class DiagActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var log: TextView
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView
    private lateinit var bStart: Button
    private var running = false
    private var prev: Map<String, String>? = null
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private var ticks = 0
    private val seenLog = HashSet<String>()
    private var useLogcat = false
    private var logcatBusy = false

    private val actions = listOf(
        "android.intent.action.CONFIGURATION_CHANGED",
        "android.intent.action.SCREEN_ON", "android.intent.action.SCREEN_OFF",
        "android.intent.action.ACTION_POWER_CONNECTED", "android.intent.action.ACTION_POWER_DISCONNECTED",
        "android.intent.action.ACTION_SHUTDOWN", "android.intent.action.BATTERY_CHANGED",
        "com.nwd.action.ACTION_MCU_STATE_CHANGE", "com.nwd.ACTION_AFTER_BOOT_COMPLETED",
        "com.nwd.action.ACTION_GOHOME", "byd.intent.action.MEDIA_MODE",
        "android.bluetooth.adapter.action.STATE_CHANGED", "android.net.wifi.WIFI_STATE_CHANGED",
        "android.intent.action.HEADSET_PLUG", "android.media.VOLUME_CHANGED_ACTION",
        "android.intent.action.DOCK_EVENT", "android.app.action.ENTER_CAR_MODE", "android.app.action.EXIT_CAR_MODE",
        "com.android.systemui.NIGHT_MODE", "android.os.action.POWER_SAVE_MODE_CHANGED",
        "android.hardware.usb.action.USB_DEVICE_ATTACHED", "android.hardware.usb.action.USB_DEVICE_DETACHED",
        "android.bluetooth.device.action.ACL_CONNECTED", "android.bluetooth.device.action.ACL_DISCONNECTED",
        "android.intent.action.AIRPLANE_MODE", "android.intent.action.LOCALE_CHANGED",
        "byd.intent.action.MEDIA_BUTTON", "byd.intent.minikaraoke_micpowerevent", "com.acloud.action.home",
        "android.intent.action.USER_PRESENT", "android.intent.action.MEDIA_MOUNTED", "android.intent.action.MEDIA_UNMOUNTED"
    )

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i == null) return
            if (i.action == Intent.ACTION_BATTERY_CHANGED) return
            val ex = try {
                i.extras?.keySet()?.joinToString(", ") { k -> k + "=" + i.extras?.get(k) } ?: ""
            } catch (e: Exception) { "" }
            add("EVENTO  " + i.action + (if (ex.isNotEmpty()) "  [" + ex + "]" else ""))
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            try {
                val cur = snapshot()
                val p = prev
                if (p != null) {
                    for ((k, v) in cur) {
                        val o = p[k]
                        if (o != v && !ignore(k)) add("MUDOU  " + k + ":  " + (o ?: "(novo)") + "  ->  " + v)
                    }
                    for (k in p.keys) if (!cur.containsKey(k) && !ignore(k)) add("SAIU  " + k)
                }
                prev = cur
                ticks++
                status.text = "Monitorando: " + ticks + " leituras, " + cur.size + " itens" +
                    (if (useLogcat) " + registro do sistema" else "") + ". Aperte o botão da ação e faça no carro."
                if (useLogcat) { pollLogcat(); pollBroadcasts() }
                if (ticks % 30 == 0) saveReport()
            } catch (e: Exception) {
                add("erro: " + e.message)
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun ignore(k: String): Boolean {
        val l = k.lowercase(Locale.US)
        return l.contains("time") || l.contains("uptime") || l.contains("elapsed") || l.contains("clock") ||
            l.contains("date") || l.contains("battery_level") || l.contains("heap")
    }

    private fun add(s: String) {
        lines.addLast(fmt.format(Date()) + "  " + s)
        while (lines.size > 600) lines.removeFirst()
        log.text = lines.joinToString("\n")
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun snapshot(): Map<String, String> {
        val m = HashMap<String, String>()
        try {
            val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (b != null) {
                m["bateria.tensao_mV"] = b.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1).toString()
                m["bateria.ligado_na_energia"] = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1).toString()
                m["bateria.temperatura_dC"] = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1).toString()
            }
        } catch (e: Exception) { }
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            m["audio.modo"] = am.mode.toString()
            m["audio.mudo"] = am.isMicrophoneMute.toString()
            for (s in listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_VOICE_CALL, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM))
                m["audio.volume." + s] = am.getStreamVolume(s).toString()
        } catch (e: Exception) { }
        m["uiMode.noite"] = ((resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES).toString()
        for (pair in listOf("system" to Settings.System.CONTENT_URI, "secure" to Settings.Secure.CONTENT_URI, "global" to Settings.Global.CONTENT_URI)) {
            try {
                contentResolver.query(pair.second, arrayOf("name", "value"), null, null, null)?.use { c ->
                    while (c.moveToNext()) m[pair.first + "/" + c.getString(0)] = c.getString(1) ?: ""
                }
            } catch (e: Exception) { }
        }
        try {
            val pr = Runtime.getRuntime().exec(arrayOf("getprop"))
            pr.inputStream.bufferedReader().useLines { seq ->
                for (ln in seq) {
                    val i = ln.indexOf("]: [")
                    if (ln.startsWith("[") && i > 0) m["prop/" + ln.substring(1, i)] = ln.substring(i + 4).trimEnd(']')
                }
            }
        } catch (e: Exception) { }
        return m
    }

    private val keys = listOf("light", "lamp", "ill", "acc", "brake", "reverse", "backcar", "door", "belt", "gear", "speed", "temp", "tpms", "hvac", "air", "mcu", "canbus", "can_", "obd", "lock", "handbrake", "park", "turn", "signal", "beam", "fog", "night")

    private fun pollLogcat() {
        if (logcatBusy) return
        logcatBusy = true
        Thread {
            var out = ShellAccess.run("logcat -b all -d -v time -t 300")
            if (out.isBlank()) out = ShellAccess.run("logcat -d -v time -t 300")
            handler.post {
                var shown = 0
                var other = 0
                for (ln in out.lines()) {
                    if (ln.isBlank() || ln.contains("painelhilux") || ln.contains("DiagActivity")) continue
                    if (seenLog.add(ln) && prev != null && ticks > 2) {
                        val low = ln.lowercase(Locale.US)
                        if (keys.any { low.contains(it) }) {
                            if (shown < 15) { add("SISTEMA*  " + ln.take(230)); shown++ }
                        } else other++
                    }
                }
                if (other > 0) add("(" + other + " linhas de sistema sem palavra de carro; ficam no relatório salvo)")
                if (seenLog.size > 8000) seenLog.clear()
                logcatBusy = false
            }
        }.start()
    }

    private val seenBc = HashSet<String>()
    private var bcBusy = false
    private val noisyBc = listOf("TIME_TICK", "BATTERY_CHANGED", "DROPBOX", "CLOSE_SYSTEM_DIALOGS", "UPDATE_APP_OPS", "PACKAGE_RESTARTED")

    private fun pollBroadcasts() {
        if (bcBusy) return
        bcBusy = true
        Thread {
            val out = ShellAccess.run("dumpsys activity broadcasts")
            handler.post {
                var shown = 0
                for (ln in out.lines()) {
                    val i = ln.indexOf("act=")
                    if (i < 0) continue
                    val a = ln.substring(i).trim().take(200)
                    if (noisyBc.any { a.contains(it) }) continue
                    if (seenBc.add(a)) {
                        if (prev != null && ticks > 2 && shown < 12) { add("BROADCAST  " + a); shown++ }
                    }
                }
                if (seenBc.size > 4000) seenBc.clear()
                bcBusy = false
            }
        }.start()
    }

    private fun rawInput() {
        if (!ShellAccess.granted()) { add("Teclas cruas: precisa do Shizuku ligado."); return }
        add("Teclas cruas: aperte botões do volante/painel nos próximos 10 segundos...")
        Thread {
            val out = ShellAccess.run("timeout 10 getevent -lt")
            handler.post {
                if (out.isBlank()) add("Teclas cruas: nada recebido")
                else for (l in out.lines().takeLast(60)) add("RAW  " + l.take(160))
                add("Teclas cruas: fim")
            }
        }.start()
    }

    private val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (running) {
                var v = ""
                try {
                    val p = uri?.pathSegments
                    if (p != null && p.size >= 2) {
                        val k = p[1]
                        v = when (p[0]) {
                            "system" -> Settings.System.getString(contentResolver, k)
                            "global" -> Settings.Global.getString(contentResolver, k)
                            "secure" -> Settings.Secure.getString(contentResolver, k)
                            else -> null
                        } ?: "(vazio)"
                    }
                } catch (e: Exception) { v = "(sem leitura)" }
                add("AJUSTE-INSTANTE  " + uri + (if (v.isNotEmpty()) "  = " + v else ""))
            }
        }
    }

    private var gps: LocationListener? = null

    private val sensorLast = HashMap<String, String>()
    private val sensorTime = HashMap<String, Long>()
    private var sensing = false
    private val sl = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val v = e.values.take(3).joinToString(",") { x -> String.format(Locale.US, "%.1f", x) }
            val n = e.sensor.name
            val now = System.currentTimeMillis()
            if (sensorLast[n] != v && now - (sensorTime[n] ?: 0L) > 1500L) {
                sensorLast[n] = v; sensorTime[n] = now
                add("SENSOR  " + n + " = " + v)
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private fun toggleSensors() {
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        if (sensing) { sm.unregisterListener(sl); sensing = false; add("Sensores ao vivo: parado"); return }
        var n = 0
        for (s in sm.getSensorList(Sensor.TYPE_ALL)) {
            if (s.type == Sensor.TYPE_ACCELEROMETER || s.type == Sensor.TYPE_GYROSCOPE) continue
            try { sm.registerListener(sl, s, SensorManager.SENSOR_DELAY_NORMAL); n++ } catch (e: Exception) { }
        }
        sensing = true
        add("Sensores ao vivo: " + n + " ligados (só mostra quando o valor muda)")
    }

    private var camCb: CameraManager.AvailabilityCallback? = null

    private fun toggleCamera() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            if (camCb != null) { cm.unregisterAvailabilityCallback(camCb!!); camCb = null; add("Câmeras: parado"); return }
            for (id in cm.cameraIdList) {
                val ch = cm.getCameraCharacteristics(id)
                add("CÂMERA id=" + id + " lado=" + ch.get(CameraCharacteristics.LENS_FACING))
            }
            val cb = object : CameraManager.AvailabilityCallback() {
                override fun onCameraAvailable(id: String) { add("CÂMERA id=" + id + " ficou LIVRE (fechou)") }
                override fun onCameraUnavailable(id: String) { add("CÂMERA id=" + id + " foi ABERTA por algum app") }
            }
            cm.registerAvailabilityCallback(cb, handler)
            camCb = cb
            add("Câmeras: monitorando (engate a ré para ver se a câmera abre)")
        } catch (e: Exception) { add("Câmeras: erro " + e.message) }
    }

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
            add("TECLA  " + KeyEvent.keyCodeToString(ev.keyCode) + " (" + ev.keyCode + ")")
        }
        return super.dispatchKeyEvent(ev)
    }

    private fun toggleGps() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (gps != null) {
            try { lm.removeUpdates(gps!!) } catch (e: Exception) { }
            gps = null; add("GPS: parado"); return
        }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 2)
            add("GPS: aceite a permissão e toque de novo"); return
        }
        val l = object : LocationListener {
            override fun onLocationChanged(loc: Location) {
                add("GPS  vel=" + String.format(Locale.US, "%.1f", loc.speed * 3.6f) + " km/h  prec=" + loc.accuracy.toInt() + "m  rumo=" + loc.bearing.toInt())
            }
            @Deprecated("x") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, l)
            gps = l; add("GPS: ligado (ande com o carro ou espere o sinal)")
        } catch (e: Exception) { add("GPS erro: " + e.message) }
    }

    private fun report(): String = lines.joinToString("\n")

    private fun saveReport(): String {
        return try {
            val f = File(getExternalFilesDir(null), "diagnostico-painel.txt")
            f.writeText(report() + "\n\n=== registro bruto do sistema ===\n" + seenLog.joinToString("\n"))
            f.absolutePath
        } catch (e: Exception) { "erro: " + e.message }
    }

    /** Grava um .txt em Downloads (sem permissão extra) e abre o Google Drive para salvar. */
    private fun exportReport() {
        try {
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date())
            val name = "diagnostico-hilux-" + stamp + ".txt"
            val txt = report() + "\n\n=== registro bruto do sistema ===\n" + seenLog.joinToString("\n")
            val v = android.content.ContentValues()
            v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Painel Hilux")
            val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
            if (uri == null) { add("Exportar: não consegui criar o arquivo"); return }
            contentResolver.openOutputStream(uri)?.use { it.write(txt.toByteArray(Charsets.UTF_8)) }
            add("Arquivo salvo em Downloads/Painel Hilux/" + name)
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_STREAM, uri)
            i.putExtra(Intent.EXTRA_SUBJECT, name)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val drive = "com.google.android.apps.docs"
            val hasDrive = try { packageManager.getPackageInfo(drive, 0); true } catch (e: Exception) { false }
            if (hasDrive) {
                i.setPackage(drive)
                startActivity(i)
                add("Drive aberto: escolha a pasta 'launcher multimídia' e toque em Salvar")
            } else {
                add("Google Drive não está instalado nesta multimídia: escolha outro destino")
                startActivity(Intent.createChooser(i, "Enviar diagnóstico"))
            }
        } catch (e: Exception) { add("erro ao exportar: " + e.message) }
    }

    private fun summary() {
        add("========== RESUMO DO APARELHO ==========")
        add("Modelo: " + Build.MANUFACTURER + " " + Build.MODEL + " | Android " + Build.VERSION.RELEASE + " | " + Build.DISPLAY)
        try {
            val pr = Runtime.getRuntime().exec(arrayOf("getprop"))
            add("--- Plataforma (propriedades) ---")
            pr.inputStream.bufferedReader().useLines { seq ->
                for (ln in seq) {
                    val x = ln.lowercase(Locale.US)
                    if (listOf("ro.board.platform", "ro.hardware", "ro.product.model", "ro.product.brand", "ro.product.device", "mcu", "canbus", "ro.build.display", "ro.build.fingerprint", "ro.boot.hardware", "persist.sys.", "ro.sys.").any { x.contains(it) }) add("  " + ln.take(200))
                }
            }
        } catch (e: Exception) { }
        try {
            val pr = Runtime.getRuntime().exec(arrayOf("ls", "/dev"))
            val devs = pr.inputStream.bufferedReader().readLines().filter { d -> val x = d.lowercase(Locale.US); listOf("tty", "can", "mcu", "spi", "i2c", "uinput", "input", "video", "usb").any { x.contains(it) } }
            add("--- Portas do aparelho (/dev) ---")
            add("  " + devs.joinToString(" "))
        } catch (e: Exception) { }
        try {
            add("--- Dispositivos de entrada (botões do volante, painel) ---")
            for (id in InputDevice.getDeviceIds()) {
                val d = InputDevice.getDevice(id) ?: continue
                add("  " + d.name + "  (id " + id + ", fonte " + d.sources + ")")
            }
        } catch (e: Exception) { }
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                add("--- Saídas e entradas de áudio ---")
                for (d in am.getDevices(AudioManager.GET_DEVICES_ALL)) add("  " + d.productName + "  tipo " + d.type + (if (d.isSink) " (saída)" else " (entrada)"))
            }
        } catch (e: Exception) { }
        try {
            val um = getSystemService(Context.USB_SERVICE) as UsbManager
            add("--- Dispositivos USB ---")
            if (um.deviceList.isEmpty()) add("  nenhum")
            for (d in um.deviceList.values) add("  " + d.deviceName + "  id=" + d.vendorId + ":" + d.productId + "  " + (d.productName ?: ""))
        } catch (e: Exception) { }
        try {
            val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val ss: List<Sensor> = sm.getSensorList(Sensor.TYPE_ALL)
            add("--- Sensores do Android (" + ss.size + ") ---")
            for (s in ss) add("  " + s.name + "  (tipo " + s.type + ")")
        } catch (e: Exception) { add("sensores: erro " + e.message) }
        try {
            val ad = BluetoothAdapter.getDefaultAdapter()
            add("--- Bluetooth pareado ---")
            if (ad == null) add("  sem Bluetooth")
            else for (d in ad.bondedDevices) add("  " + d.name + "  " + d.address)
        } catch (e: Exception) { add("  sem permissão de Bluetooth (" + e.javaClass.simpleName + ")") }
        try {
            val pats = listOf("syu", "nwd", "hct", "fyt", "microntek", "mcu", "canbus", "obd", "vehicle", "wits", "dsp", "avin", "zhonghang", "carsetting", "carservice", "carlauncher", "radio", "tpms", "can.")
            val pm = packageManager
            add("--- Apps/serviços de fábrica que podem guardar dados do carro ---")
            var n = 0
            for (a in pm.getInstalledApplications(0)) {
                val nm = a.packageName.lowercase(Locale.US)
                if (pats.any { nm.contains(it) }) {
                    val sys = if ((a.flags and ApplicationInfo.FLAG_SYSTEM) != 0) "sistema" else "instalado"
                    add("  " + a.packageName + "  (" + sys + ")")
                    n++
                }
            }
            if (n == 0) add("  nenhum encontrado")
        } catch (e: Exception) { add("apps: erro " + e.message) }
        if (ShellAccess.granted()) {
            add("--- Serviços do sistema (Shizuku) ---")
            Thread {
                val out = ShellAccess.run("service list")
                val keep = out.lines().filter { l ->
                    val x = l.lowercase(Locale.US)
                    listOf("car", "vehicle", "mcu", "can", "syu", "nwd", "hct", "fyt", "obd", "ill", "light", "tpms", "radio", "avm", "camera", "reverse", "backcar").any { x.contains(it) }
                }
                val ps = ShellAccess.run("ps -A").lines().filter { l ->
                    val x = l.lowercase(Locale.US)
                    listOf("mcu", "can", "syu", "nwd", "hct", "fyt", "obd", "car", "vehicle", "tpms", "avm", "carsvc", "wits").any { x.contains(it) }
                }
                val dl = ShellAccess.run("dumpsys -l").lines().filter { l ->
                    val x = l.lowercase(Locale.US)
                    listOf("car", "vehicle", "mcu", "can", "syu", "nwd", "hct", "fyt", "obd", "tpms", "avm", "reverse").any { x.contains(it) }
                }
                handler.post {
                    if (ps.isNotEmpty()) { add("--- Processos com nome de carro ---"); for (l in ps.take(40)) add("  " + l.trim().take(160)) }
                    if (dl.isNotEmpty()) { add("--- dumpsys (nomes com carro) ---"); for (l in dl.take(40)) add("  " + l.trim()) }
                    if (keep.isEmpty()) add("  nenhum serviço com nome de carro")
                    else for (l in keep.take(60)) add("  " + l.trim().take(180))
                    add("========== FIM DO RESUMO ==========")
                }
            }.start()
        } else {
            add("(Shizuku desligado: o resumo de serviços e o registro do sistema ficam de fora)")
            add("========== FIM DO RESUMO ==========")
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun btn(t: String, w: Int = ViewGroup.LayoutParams.WRAP_CONTENT): Button {
        val b = Button(this)
        b.text = t
        b.isAllCaps = false
        b.textSize = 12f
        return b
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        try {
            buildUi()
        } catch (t: Throwable) {
            // se algo falhar, mostra o erro na tela em vez de fechar sem avisar
            val tv = TextView(this)
            tv.setBackgroundColor(Color.parseColor("#101418"))
            tv.setTextColor(Color.WHITE)
            tv.textSize = 16f
            tv.setPadding(dp(16), dp(16), dp(16), dp(16))
            tv.text = "O diagnóstico encontrou um erro ao abrir.\nTire uma foto desta tela e envie.\n\n" + android.util.Log.getStackTraceString(t).take(1800)
            setContentView(tv)
        }
    }

    private fun buildUi() {
        if (Build.VERSION.SDK_INT >= 31) {
            try { requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1) } catch (e: Exception) { }
        }
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#101418"))
        root.setPadding(dp(12), dp(8), dp(12), dp(8))

        val title = TextView(this)
        title.text = "Diagnóstico do carro"
        title.setTextColor(Color.WHITE)
        title.textSize = 20f
        root.addView(title)
        status = TextView(this)
        status.setTextColor(Color.parseColor("#9fb3c8"))
        status.textSize = 13f
        status.text = "1) Toque em Iniciar.  2) Para cada ação: toque no botão dela, faça no carro, toque de novo para desfazer.  3) Tire fotos da tela."
        root.addView(status)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bStart = btn("Iniciar")
        val bClear = btn("Limpar")
        val bSum = btn("Resumo do aparelho")
        val bSh = btn("Shizuku: ligar leitura do sistema")
        val bGps = btn("Testar GPS/velocidade")
        val bApps = btn("Apps de sistema")
        val bSave = btn("Salvar relatório")
        val bCopy = btn("Copiar")
        val bShare = btn("Compartilhar")
        val bExp = btn("Exportar p/ Drive")
        bar.addView(bExp); bar.addView(bStart); bar.addView(bClear); bar.addView(bSum); bar.addView(bSh)
        val hs1 = HorizontalScrollView(this)
        hs1.addView(bar)
        root.addView(hs1)
        val bar2 = LinearLayout(this)
        bar2.orientation = LinearLayout.HORIZONTAL
        val bSens = btn("Sensores ao vivo")
        val bCam = btn("Câmeras (ré)")
        val bRaw = btn("Teclas cruas (10s)")
        bar2.addView(bGps); bar2.addView(bSens); bar2.addView(bCam); bar2.addView(bRaw); bar2.addView(bApps); bar2.addView(bSave); bar2.addView(bCopy); bar2.addView(bShare)
        val hs2 = HorizontalScrollView(this)
        hs2.addView(bar2)
        root.addView(hs2)

        val body = LinearLayout(this)
        body.orientation = LinearLayout.HORIZONTAL
        val left = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        left.addView(col)
        val marks = listOf(
            "Farol baixo: LIGUEI", "Farol baixo: DESLIGUEI",
            "Luz de posição/lanterna: LIGUEI", "Luz de posição/lanterna: DESLIGUEI",
            "Farol alto: LIGUEI", "Farol alto: DESLIGUEI",
            "Farol de milha: LIGUEI", "Farol de milha: DESLIGUEI",
            "Pisca esquerdo: LIGUEI", "Pisca direito: LIGUEI", "Pisca-alerta: LIGUEI", "Piscas: DESLIGUEI",
            "Freio: PISEI", "Freio: SOLTEI",
            "Ré: ENGATEI", "Ré: TIREI",
            "Freio de mão: PUXEI", "Freio de mão: SOLTEI",
            "Porta: ABRI", "Porta: FECHEI",
            "Cinto: DESAFIVELEI", "Cinto: AFIVELEI",
            "Ar-condicionado: LIGUEI", "Ar-condicionado: DESLIGUEI",
            "Temperatura do ar: AUMENTEI", "Temperatura do ar: DIMINUÍ",
            "Ventilador: AUMENTEI", "Ventilador: DIMINUÍ",
            "Botão do volante: APERTEI (qual?)",
            "Marcha: engatei (qual?)", "Sensor de estacionamento: APITOU", "Limpador: LIGUEI", "Limpador: DESLIGUEI",
            "Desembaçador traseiro: LIGUEI", "Recirculação de ar: LIGUEI", "Buzina: APERTEI", "Trava central: TRAVEI", "Trava central: DESTRAVEI",
            "Alarme/controle: ACIONEI", "Volume: AUMENTEI", "Volume: DIMINUÍ", "Vidro/trava: ACIONEI", "Chave: ACC", "Chave: LIGUEI motor", "Qualquer outra ação (anote)"
        )
        for (m in marks) {
            val mb = btn(m)
            mb.setOnClickListener { add("▶▶▶ AGORA: " + m) }
            col.addView(mb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        body.addView(left, LinearLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.MATCH_PARENT))

        scroll = ScrollView(this)
        log = TextView(this)
        log.setTextColor(Color.parseColor("#e6edf3"))
        log.typeface = Typeface.MONOSPACE
        log.textSize = 12f
        scroll.addView(log)
        body.addView(scroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        bStart.setOnClickListener {
            if (!running) {
                running = true; prev = null; bStart.text = "Parar"; handler.post(tick)
            } else {
                running = false; bStart.text = "Iniciar"; status.text = "Parado."
            }
        }
        bClear.setOnClickListener { lines.clear(); log.text = "" }
        bSum.setOnClickListener { summary() }
        bSh.setOnClickListener {
            if (!ShellAccess.running()) add("Shizuku não está ligado. Abra o app Shizuku e inicie primeiro.")
            else if (!ShellAccess.granted()) { ShellAccess.ask(); add("Aceite a permissão que apareceu e toque aqui de novo.") }
            else { useLogcat = !useLogcat; add(if (useLogcat) "Leitura do sistema LIGADA" else "Leitura do sistema desligada") }
        }

        bGps.setOnClickListener { toggleGps() }
        bSens.setOnClickListener { toggleSensors() }
        bCam.setOnClickListener { toggleCamera() }
        bRaw.setOnClickListener { rawInput() }
        bApps.setOnClickListener {
            add("--- Apps de sistema ---")
            val names = packageManager.getInstalledApplications(0).filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }.map { it.packageName }.sorted()
            add(names.joinToString("  "))
        }
        bExp.setOnClickListener { exportReport() }
        bSave.setOnClickListener { add("Salvo em: " + saveReport()) }
        bCopy.setOnClickListener {
            try {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("diag", report()))
                add("Copiado para a área de transferência")
            } catch (e: Exception) { add("erro ao copiar: " + e.message) }
        }
        bShare.setOnClickListener {
            try {
                val i = Intent(Intent.ACTION_SEND)
                i.type = "text/plain"
                i.putExtra(Intent.EXTRA_TEXT, report())
                startActivity(Intent.createChooser(i, "Enviar relatório"))
            } catch (e: Exception) { add("erro ao compartilhar: " + e.message) }
        }
        try {
            contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, obs)
            contentResolver.registerContentObserver(Settings.Secure.CONTENT_URI, true, obs)
            contentResolver.registerContentObserver(Settings.Global.CONTENT_URI, true, obs)
        } catch (e: Exception) { }

        val f = IntentFilter()
        for (a in actions) f.addAction(a)
        try { registerReceiver(rx, f) } catch (e: Exception) { }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(rx) } catch (e: Exception) { }
        try { contentResolver.unregisterContentObserver(obs) } catch (e: Exception) { }
        try { if (sensing) (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(sl) } catch (e: Exception) { }
        try { camCb?.let { (getSystemService(Context.CAMERA_SERVICE) as CameraManager).unregisterAvailabilityCallback(it) } } catch (e: Exception) { }
        try { gps?.let { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(it) } } catch (e: Exception) { }
        super.onDestroy()
    }
}
