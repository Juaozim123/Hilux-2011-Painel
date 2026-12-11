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
import android.widget.FrameLayout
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

    private val sigPrefixes = listOf("MUDOU", "SAIU", "EVENTO", "SISTEMA*", "BROADCAST", "AJUSTE-INSTANTE", "TECLA", "CÂMERA")
    private var sigTotal = 0
    private var winSig = 0
    private val winSamples = ArrayList<String>()
    private var winId = 0
    private var onlyChanges = false
    private val results = ArrayList<String>()
    private var okCount = 0
    private var noCount = 0
    private var wizResult: TextView? = null
    private var liveMode = false
    private val adviceSet = LinkedHashSet<String>()
    private var liveTv: TextView? = null
    private val winKeys = ArrayList<String>()
    private val winVals = HashMap<String, String>()
    private val valMap: org.json.JSONObject by lazy { try { org.json.JSONObject(dprefs.getString("vals", "{}") ?: "{}") } catch (e: Exception) { org.json.JSONObject() } }
    private var recording = false
    private var round = "ACC"
    private val resMap = LinkedHashMap<String, LinkedHashMap<String, Boolean>>()
    private var spdTest = false
    private var spdMax = 0f
    private var spdFix = 0
    private var spdSig = 0
    private val dprefs by lazy { getSharedPreferences("diag", MODE_PRIVATE) }
    private val learned: org.json.JSONObject by lazy { try { org.json.JSONObject(dprefs.getString("learned", "{}") ?: "{}") } catch (e: Exception) { org.json.JSONObject() } }

    private fun sigOf(s: String): String? = when {
        s.startsWith("MUDOU  ") -> "MUDOU " + s.removePrefix("MUDOU  ").substringBefore(":  ").trim()
        s.startsWith("EVENTO  ") -> "EVENTO " + s.removePrefix("EVENTO  ").substringBefore("  [").trim()
        s.startsWith("TECLA  ") -> "TECLA " + s.removePrefix("TECLA  ").trim()
        s.startsWith("AJUSTE-INSTANTE  ") -> "AJUSTE " + s.removePrefix("AJUSTE-INSTANTE  ").substringBefore("  =").trim()
        else -> null
    }

    private fun showLive(m: String) {
        val t = liveTv ?: return
        t.text = "Detectado: " + m.substringBefore(":")
        t.visibility = View.VISIBLE
        handler.removeCallbacks(hideLive)
        handler.postDelayed(hideLive, 3000)
    }
    private val hideLive = Runnable { liveTv?.visibility = View.GONE }

    private fun learn(mark: String) {
        if (mark.startsWith("Chave")) return
        for (k in winKeys) {
            val old = learned.optString(k, "")
            if (old.isEmpty()) learned.put(k, mark)
            else if (old != mark && old.substringBefore(":") != mark.substringBefore(":")) learned.put(k, "?")
        }
        dprefs.edit().putString("learned", learned.toString()).apply()
    }
    private var statsTv: TextView? = null

    private fun isKey(l: String) = l.contains("▶▶▶") || l.contains("RESULTADO") || sigPrefixes.any { l.contains("  " + it) }

    private fun refreshLog() {
        val src = if (onlyChanges) lines.filter { isKey(it) } else lines.toList()
        log.text = src.joinToString("\n")
        statsTv?.text = "Sinais captados: " + sigTotal + "     Testes com sinal: " + okCount + "     Sem sinal: " + noCount
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun add(s: String) {
        lines.addLast(fmt.format(Date()) + "  " + s)
        if (recording) try { File(getExternalFilesDir(null), "gravacao-sinais.txt").appendText(lines.last() + "\n") } catch (e: Exception) { }
        while (lines.size > 600) lines.removeFirst()
        if (spdTest && s.startsWith("MUDOU") && s.lowercase(Locale.US).let { it.contains("speed") || it.contains("vel") }) spdSig++
        if (sigPrefixes.any { s.startsWith(it) }) {
            sigTotal++
            val sg = sigOf(s)
            if (winId > 0) {
                winSig++
                if (winSamples.size < 3) winSamples.add(s.take(70))
                if (sg != null && winKeys.size < 4 && !winKeys.contains(sg)) winKeys.add(sg)
                if (s.startsWith("MUDOU  ")) {
                    val body = s.removePrefix("MUDOU  ")
                    winVals["MUDOU " + body.substringBefore(":  ").trim()] = body.substringAfterLast("->").trim()
                }
                wizResult?.text = "Sinal detectado agora: " + s.take(80)
            }
            if (liveMode && sg != null) {
                val m = learned.optString(sg, "")
                if (m.isNotEmpty() && m != "?") showLive(m)
            }
        }
        refreshLog()
    }

    /** Abre uma janela de 4 s depois de cada ação marcada e diz se o carro mandou algum sinal. */
    private fun startWindow(mark: String) {
        winId++
        val id = winId
        winSig = 0
        winSamples.clear()
        winKeys.clear()
        winVals.clear()
        wizResult?.text = "Escutando o carro por 4 segundos…"
        handler.postDelayed({
            if (id != winId) return@postDelayed
            val ok = winSig > 0
            if (ok) okCount++ else noCount++
            if (ok) {
                learn(mark)
                val mv = valMap.optJSONObject(mark) ?: org.json.JSONObject().also { valMap.put(mark, it) }
                for (k in winKeys) winVals[k]?.let { mv.put(k, it) }
                dprefs.edit().putString("vals", valMap.toString()).apply()
                buildCfg()
            }
            resMap.getOrPut(mark) { LinkedHashMap() }[round] = ok
            val line = "[" + round + "] " + (if (ok) "✔ " else "✖ ") + mark + (if (ok) "  (" + winSig + " sinais: " + winSamples.joinToString(" | ") + ")" else "  (nenhum sinal; a multimídia pode não receber isso)")
            results.add(line)
            add("RESULTADO  " + line)
            if (!ok) adviceSet.add(advice(mark))
            refreshSummary()
            wizResult?.text = if (ok) "✔ Detectado: " + winSamples.firstOrNull() else "✖ Nenhum sinal desta ação. " + advice(mark)
            winId = 0
        }, 4000)
    }

    private fun resultTable(): String {
        if (results.isEmpty()) return ""
        val sb = StringBuilder("=== RESULTADO POR TESTE ===\n")
        sb.append(results.joinToString("\n")).append("\n\n")
        val cmp = resMap.filter { it.value.size >= 2 }
        if (cmp.isNotEmpty()) {
            sb.append("=== COMPARAÇÃO ACC x MOTOR LIGADO ===\n")
            for ((m, r) in cmp) {
                val a = r["ACC"]; val b = r["MOTOR"]
                sb.append(m).append(":  ACC ").append(if (a == true) "✔" else "✖").append("  |  MOTOR ").append(if (b == true) "✔" else "✖")
                if (a != b) sb.append("   <- muda com o motor")
                sb.append("\n")
            }
            sb.append("\n")
        }
        if (adviceSet.isNotEmpty()) {
            sb.append("=== O QUE FAZER COM OS ✖ ===\n")
            for (a in adviceSet) sb.append("• ").append(a).append("\n")
            sb.append("\n")
        }
        sb.append("=== REGISTRO COMPLETO ===\n")
        return sb.toString()
    }

    private fun parseResults(t: String): Map<String, Boolean> {
        val out = LinkedHashMap<String, Boolean>()
        val re = Regex("^\\[(\\w+)\\] (✔|✖) (.*?)(  \\(|$)")
        for (l in t.lines()) { val m = re.find(l.trim()) ?: continue; out[m.groupValues[1] + " " + m.groupValues[3]] = m.groupValues[2] == "✔" }
        return out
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
            internalLaunch = true; requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 2)
            add("GPS: aceite a permissão e toque de novo"); return
        }
        val l = object : LocationListener {
            override fun onLocationChanged(loc: Location) {
                if (spdTest) { spdFix++; if (loc.speed * 3.6f > spdMax) spdMax = loc.speed * 3.6f }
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

    private fun report(): String = deviceInfo() + resultTable() + lines.joinToString("\n")

    private fun saveReport(): String {
        return try {
            val f = File(getExternalFilesDir(null), "diagnostico-painel.txt")
            f.writeText(report() + "\n\n=== registro bruto do sistema ===\n" + seenLog.joinToString("\n"))
            f.absolutePath
        } catch (e: Exception) { "erro: " + e.message }
    }

    /** Grava o arquivo em Downloads (sem permissão extra) e abre o Google Drive para salvar. */
    private fun shareFile(name: String, mime: String, txt: String) {
        try {
            val v = android.content.ContentValues()
            v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
            v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Painel Hilux")
            val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
            if (uri == null) { add("Exportar: não consegui criar o arquivo"); return }
            contentResolver.openOutputStream(uri)?.use { it.write(txt.toByteArray(Charsets.UTF_8)) }
            add("Arquivo salvo em Downloads/Painel Hilux/" + name)
            val i = Intent(Intent.ACTION_SEND)
            i.type = mime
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
                startActivity(Intent.createChooser(i, "Enviar"))
            }
        } catch (e: Exception) { add("erro ao exportar: " + e.message) }
    }

    private fun advice(mark: String): String {
        val m = mark.lowercase(Locale.US)
        return when {
            m.contains("farol") || m.contains("pisca") || m.contains("luz") -> "Luzes: o sinal vai pelo chicote do carro e não chega à multimídia. Solução: leitura OBD-II ou um fio de sinal ligado ao painel."
            m.contains("ré") -> "Ré: o sinal costuma ir por fio dedicado. Confira o fio de ré ligado na multimídia."
            m.contains("freio de mão") || m.contains("cinto") || m.contains("porta") -> "Freio de mão, cinto e porta: muitas multimídias só leem por fio dedicado. Veja o manual da GR5-360 ou use o OBD-II."
            m.contains("volante") -> "Botões do volante: configure os fios KEY no menu de fábrica da multimídia."
            m.contains("ar-cond") || m.contains("ventilador") || m.contains("temperatura") -> "Ar-condicionado: o carro não manda isso para a multimídia. Controle manual."
            m.contains("velocidade") -> "Velocidade: use o GPS (já funciona no painel) ou o OBD-II."
            m.contains("câmera") -> "Câmera: a ré é entrada de vídeo da placa, sem acesso do Android. A detecção de terreno precisaria de câmera Android ou externa."
            else -> "Repita na rodada MOTOR ligado ou ligue a leitura do sistema (Shizuku)."
        }
    }

    private fun saveHistory(): String {
        dprefs.edit().putLong("last", System.currentTimeMillis()).apply()
        val txt = report() + "\n\n=== registro bruto do sistema ===\n" + seenLog.joinToString("\n")
        try {
            val d = File(filesDir, "historico"); d.mkdirs()
            File(d, "diag-" + stamp() + ".txt").writeText(txt)
        } catch (e: Exception) { }
        return txt
    }

    private var trip = false
    private val tripSave = object : Runnable {
        override fun run() { if (!trip) return; saveHistory(); add("VIAGEM: histórico salvo"); handler.postDelayed(this, 300000) }
    }
    private fun toggleTrip(b: Button) {
        trip = !trip
        b.text = "Modo viagem: " + (if (trip) "sim" else "não")
        if (trip) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (!running) bStart.performClick()
            onlyChanges = true
            if (gps == null) toggleGps()
            add("VIAGEM: gravando. A tela fica acesa e o histórico é salvo a cada 5 minutos")
            handler.postDelayed(tripSave, 300000)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            handler.removeCallbacks(tripSave)
            onlyChanges = false
            saveHistory(); add("VIAGEM: encerrada e salva")
        }
        refreshLog()
    }

    private var tts: android.speech.tts.TextToSpeech? = null
    private var ttsOk = false
    private var voiceOn = true
    private var inFg = true
    private var internalLaunch = false
    override fun startActivity(intent: Intent?, options: Bundle?) { internalLaunch = true; super.startActivity(intent, options) }
    override fun startActivityForResult(intent: Intent?, requestCode: Int, options: Bundle?) { internalLaunch = true; super.startActivityForResult(intent, requestCode, options) }

    /** Encerra o diagnóstico: para a voz, o teste em andamento e o passo a passo. */
    private fun stopAll() {
        try { tts?.stop() } catch (e: Exception) { }
        try { wiz?.visibility = View.GONE } catch (e: Exception) { }
        if (trip || recording) return
        handler.removeCallbacksAndMessages(null)
        if (running) {
            running = false
            try { bStart.text = "Iniciar"; status.text = "Parado." } catch (e: Exception) { }
        }
        try { if (sensing) toggleSensors() } catch (e: Exception) { }
    }

    override fun onResume() { super.onResume(); inFg = true; internalLaunch = false }

    override fun onPause() {
        super.onPause()
        inFg = false
        if (internalLaunch) { try { tts?.stop() } catch (e: Exception) { }; return }
        stopAll()
        if (!isFinishing && !trip && !recording) finish()
    }

    private fun say(t: String) {
        if (!voiceOn || !inFg) return
        if (tts == null) {
            tts = android.speech.tts.TextToSpeech(applicationContext) { st ->
                if (st == android.speech.tts.TextToSpeech.SUCCESS) { tts?.language = Locale("pt", "BR"); ttsOk = true; tts?.speak(t, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "d") }
            }
        } else if (ttsOk) tts?.speak(t, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "d")
    }

    private fun applyDark(v: View, on: Boolean) {
        if (!on) { v.setLayerType(View.LAYER_TYPE_NONE, null); return }
        val m = android.graphics.ColorMatrix(floatArrayOf(
            0.574f, -1.43f, -0.144f, 0f, 255f,
            -0.426f, -0.43f, -0.144f, 0f, 255f,
            -0.426f, -1.43f, 0.856f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f))
        val pt = android.graphics.Paint()
        pt.colorFilter = android.graphics.ColorMatrixColorFilter(m)
        v.setLayerType(View.LAYER_TYPE_HARDWARE, pt)
    }

    private fun deviceInfo(): String {
        return try {
            val bi = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lv = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val tp = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            val vt = bi?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            "=== APARELHO ===\n" + Build.MANUFACTURER + " " + Build.MODEL + " | Android " + Build.VERSION.RELEASE + " | " + Build.DISPLAY +
                "\nBateria: " + lv + "%  ·  temperatura: " + String.format(Locale.US, "%.1f", tp) + " °C  ·  tensão: " + vt + " mV  ·  " + stamp() + "\n\n"
        } catch (e: Exception) { "" }
    }

    private fun stamp() = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())

    private fun exportReport() {
        val txt = saveHistory()
        shareFile("diagnostico-hilux-" + stamp() + ".txt", "text/plain", txt)
    }

    /** Arquivo de configuração com os sinais que funcionaram, para o painel final usar. */
    private fun exportConfig() {
        val o = org.json.JSONObject()
        o.put("aparelho", Build.MANUFACTURER + " " + Build.MODEL + " Android " + Build.VERSION.RELEASE)
        o.put("gerado", stamp())
        o.put("sinais", learned)
        val r = org.json.JSONObject()
        for ((m, mm) in resMap) { val x = org.json.JSONObject(); for ((k, v) in mm) x.put(k, v); r.put(m, x) }
        o.put("resultados", r)
        shareFile("hilux-sinais-" + stamp() + ".json", "application/json", o.toString(2))
    }

    private fun showHistory() {
        val fs = (File(filesDir, "historico").listFiles() ?: emptyArray()).sortedByDescending { it.name }
        if (fs.isEmpty()) { add("Histórico vazio: exporte um diagnóstico primeiro"); return }
        val names = fs.map { f ->
            val r = parseResults(f.readText())
            f.name.removePrefix("diag-").removeSuffix(".txt") + "  ·  " + r.values.count { it } + " ✔ / " + r.values.count { !it } + " ✖"
        }.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle("Diagnósticos salvos").setItems(names) { _, i ->
            val old = parseResults(fs[i].readText())
            val cur = parseResults(resultTable())
            val sb = StringBuilder()
            for ((k, v) in old) {
                val n = cur[k]
                sb.append(if (v) "✔ " else "✖ ").append(k)
                if (n != null && n != v) sb.append("   → agora ").append(if (n) "✔" else "✖").append(" (mudou)")
                sb.append("\n")
            }
            if (cur.isEmpty()) sb.append("\n(Rode o passo a passo agora para comparar com este.)")
            android.app.AlertDialog.Builder(this).setTitle(fs[i].name).setMessage(sb.toString()).setPositiveButton("Fechar", null).show()
        }.setNegativeButton("Fechar", null).show()
    }

    private fun speedTest() {
        if (spdTest) return
        val had = gps != null
        if (!had) toggleGps()
        if (gps == null) { add("Teste de velocidade: ligue o GPS e aceite a permissão, depois toque de novo"); return }
        spdTest = true; spdMax = 0f; spdFix = 0; spdSig = 0
        add("▶▶▶ AGORA: Teste de velocidade (60 s): dirija em linha reta e em local seguro")
        handler.postDelayed({
            spdTest = false
            val gpsOk = spdFix > 0
            val line = "[" + round + "] " + (if (gpsOk && spdMax > 3f) "✔ " else "✖ ") + "Velocidade: GPS " + spdFix + " leituras, máx " + String.format(Locale.US, "%.0f", spdMax) +
                " km/h; sinais de velocidade do carro: " + spdSig
            results.add(line); add("RESULTADO  " + line)
            if (gpsOk && spdMax > 3f) okCount++ else noCount++
            if (!had) toggleGps()
        }, 60000)
    }

    private fun cameraTest() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            internalLaunch = true; requestPermissions(arrayOf(Manifest.permission.CAMERA), 3)
            add("Câmera: aceite a permissão e toque de novo"); return
        }
        try {
            val mgr = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val ids = mgr.cameraIdList
            if (ids.isEmpty()) { add("CÂMERA TESTE: o Android não lista nenhuma câmera (a ré pode ser entrada de vídeo da placa, não câmera Android)") }
            var opened = 0
            for (id in ids) {
                try {
                    mgr.openCamera(id, object : android.hardware.camera2.CameraDevice.StateCallback() {
                        override fun onOpened(c: android.hardware.camera2.CameraDevice) { opened++; add("CÂMERA TESTE id=" + id + " ABRIU: o app consegue acessar a imagem"); c.close() }
                        override fun onDisconnected(c: android.hardware.camera2.CameraDevice) { c.close(); add("CÂMERA TESTE id=" + id + " desconectou") }
                        override fun onError(c: android.hardware.camera2.CameraDevice, e: Int) { c.close(); add("CÂMERA TESTE id=" + id + " erro " + e + " (1=em uso, 2=muitas abertas, 3=bloqueada, 4=falha)") }
                    }, handler)
                } catch (e: Exception) { add("CÂMERA TESTE id=" + id + " exceção: " + e.message) }
            }
            handler.postDelayed({
                val line = "[" + round + "] " + (if (opened > 0) "✔ " else "✖ ") + "Acesso à câmera: " + opened + " de " + ids.size + " abriram"
                results.add(line); add("RESULTADO  " + line)
                if (opened > 0) okCount++ else noCount++
            }, 3000)
        } catch (e: Exception) { add("Câmera erro: " + e.message) }
    }

    // ---------- resumo colorido, ligação com o painel, OBD-II ----------
    private var sumBox: LinearLayout? = null
    private val GREEN = Color.parseColor("#1F9D55")
    private val ORANGE = Color.parseColor("#E08A1E")
    private val RED = Color.parseColor("#D93A3A")
    private val GRAY = Color.parseColor("#8A97AA")

    private fun testable() = steps.filter { it.phases.isNotEmpty() && it.phases[0].second.isNotEmpty() }

    private fun needsHardware(t: String): Boolean {
        val x = t.lowercase(Locale.US)
        return listOf("farol", "pisca", "luz", "freio", "ré", "porta", "cinto", "marcha").any { x.contains(it) }
    }

    /** texto, cor e linha das rodadas (ACC x MOTOR) de cada função */
    private fun verdict(st: Step): Triple<String, Int, String> {
        val ms = st.phases.mapNotNull { resMap[it.second] }
        if (ms.isEmpty()) return Triple("não testado", GRAY, "")
        val any = ms.any { m -> m.values.any { it } }
        fun r(rd: String): String { val l = ms.mapNotNull { it[rd] }; return if (l.isEmpty()) "–" else if (l.any { it }) "✔" else "✖" }
        val a = r("ACC"); val b = r("MOTOR")
        val rounds = "ACC " + a + "  ·  MOTOR " + b + (if (a != "–" && b != "–" && a != b) "  (muda com o motor)" else "")
        return when {
            any && PainelCfg.has(this, st.title) -> Triple("Chega ao painel", GREEN, rounds)
            any -> Triple("Chega (tecla ou evento)", GREEN, rounds)
            needsHardware(st.title) -> Triple("Precisa de OBD-II ou fio", ORANGE, rounds)
            else -> Triple("Não chega", RED, rounds)
        }
    }

    private fun buildCfg() {
        val cfg = org.json.JSONObject()
        for (st in steps) {
            if (st.phases.size < 2) continue
            val onM = st.phases[0].second; val offM = st.phases[1].second
            if (onM.isEmpty()) continue
            val a = valMap.optJSONObject(onM) ?: continue
            val b = valMap.optJSONObject(offM) ?: continue
            val ks = a.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                if (!(k.startsWith("MUDOU system/") || k.startsWith("MUDOU secure/") || k.startsWith("MUDOU global/"))) continue
                val on = a.optString(k, ""); val off = b.optString(k, "")
                if (on.isEmpty() || off.isEmpty() || on == off) continue
                val lm = learned.optString(k, "")
                if (lm.isEmpty() || lm == "?" || lm.substringBefore(":") != onM.substringBefore(":")) continue
                val o = org.json.JSONObject()
                o.put("key", k.removePrefix("MUDOU ")); o.put("on", on); o.put("off", off)
                cfg.put(st.title, o)
                break
            }
        }
        dprefs.edit().putString("painelcfg", cfg.toString()).apply()
    }

    private val collapsed = HashSet<String>()

    private fun iconOf(t: String): String {
        val x = t.lowercase(Locale.US)
        return when {
            x.contains("chave") -> "🔑"
            x.contains("farol") || x.contains("luz") -> "💡"
            x.contains("pisca") -> "↔"
            x.contains("freio de mão") -> "🅿"
            x.contains("freio") -> "🛑"
            x.contains("ré") -> "↩"
            x.contains("porta") || x.contains("trava") -> "🚪"
            x.contains("cinto") -> "🪢"
            x.contains("buzina") -> "📣"
            x.contains("ar-cond") || x.contains("temperatura") -> "❄"
            x.contains("ventilador") -> "🌀"
            x.contains("volante") -> "🎛"
            x.contains("limpador") -> "🌧"
            x.contains("bluetooth") -> "ᛒ"
            x.contains("wi-fi") -> "📶"
            x.contains("microfone") -> "🎤"
            x.contains("volume") -> "🔊"
            else -> "•"
        }
    }

    private fun groupOf(t: String): String {
        val x = t.lowercase(Locale.US)
        return when {
            x.contains("chave") || x.contains("farol") || x.contains("luz") || x.contains("pisca") -> "Chave e luzes"
            x.contains("freio") || x.contains("ré") || x.contains("porta") || x.contains("cinto") || x.contains("trava") || x.contains("buzina") -> "Freios, portas e segurança"
            x.contains("ar-cond") || x.contains("ventilador") || x.contains("temperatura") -> "Clima"
            else -> "Volante e multimídia"
        }
    }

    private var onTested: (Boolean) -> Unit = {}
    private var startWizardBtn: Button? = null

    private fun refreshSummary() {
        val box = sumBox ?: return
        box.removeAllViews()
        val items = testable()
        val vs = items.map { verdict(it) }
        val tested = vs.count { it.second != GRAY }
        onTested(tested > 0)
        if (tested == 0) {
            val t = TextView(this)
            t.text = "Vamos testar o carro\n\nO app mostra cada ação, com figura. Você faz no carro e o resultado aparece aqui."
            t.textSize = 20f
            t.gravity = android.view.Gravity.CENTER
            t.setTextColor(Color.parseColor("#5C6B80"))
            t.setPadding(dp(18), dp(40), dp(18), dp(20))
            box.addView(t)
            val go = btn("▶  Começar", true)
            go.textSize = 22f
            go.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76)).also { it.setMargins(dp(60), dp(8), dp(60), dp(8)) }
            go.setOnClickListener { openWizard() }
            box.addView(go)
            return
        }
        // progresso
        val prog = TextView(this)
        prog.text = tested.toString() + " de " + items.size + " testados"
        prog.textSize = 15f; prog.setTypeface(null, Typeface.BOLD)
        prog.setTextColor(Color.parseColor("#1D2733"))
        prog.setPadding(dp(4), dp(2), dp(4), dp(4))
        box.addView(prog)
        val pb = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        pb.max = items.size; pb.progress = tested
        pb.progressDrawable.setColorFilter(Color.parseColor("#2F6FC0"), android.graphics.PorterDuff.Mode.SRC_IN)
        box.addView(pb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)).also { it.setMargins(dp(4), 0, dp(4), dp(6)) })
        val head = TextView(this)
        head.text = "●  " + vs.count { it.second == GREEN } + " chegam     ●  " + vs.count { it.second == ORANGE } + " precisam de OBD ou fio     ●  " + vs.count { it.second == RED } + " não chegam"
        head.textSize = 13f
        head.setTextColor(Color.parseColor("#5C6B80"))
        val sp = android.text.SpannableString(head.text)
        var pos = 0
        for (c in listOf(GREEN, ORANGE, RED)) { pos = head.text.indexOf('●', pos); sp.setSpan(android.text.style.ForegroundColorSpan(c), pos, pos + 1, 0); pos++ }
        head.text = sp
        head.setPadding(dp(4), 0, dp(4), dp(8))
        box.addView(head)
        val names = listOf("Chave e luzes", "Freios, portas e segurança", "Clima", "Volante e multimídia")
        for (g in names) {
            val idx = items.indices.filter { groupOf(items[it].title) == g }
            if (idx.isEmpty()) continue
            val open = !collapsed.contains(g)
            val h = TextView(this)
            h.text = (if (open) "▾  " else "▸  ") + g + "   (" + idx.count { vs[it].second != GRAY } + "/" + idx.size + ")"
            h.textSize = 16f; h.setTypeface(null, Typeface.BOLD)
            h.setTextColor(Color.parseColor("#1D2733"))
            h.setPadding(dp(6), dp(12), dp(6), dp(8))
            h.setOnClickListener { if (open) collapsed.add(g) else collapsed.remove(g); refreshSummary() }
            box.addView(h)
            if (!open) continue
            for (chunk in idx.chunked(3)) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                for (i in chunk) {
                    val st = items[i]; val v = vs[i]
                    val card = LinearLayout(this)
                    card.orientation = LinearLayout.VERTICAL
                    val gd = pill(Color.WHITE, 16); gd.setStroke(dp(1), Color.parseColor("#D5DDE9"))
                    card.background = gd
                    card.setPadding(dp(14), dp(10), dp(14), dp(10))
                    val t1 = TextView(this); t1.text = iconOf(st.title) + "  " + st.title; t1.textSize = 16f; t1.setTypeface(null, Typeface.BOLD); t1.setTextColor(Color.parseColor("#1D2733"))
                    val t2 = TextView(this); t2.text = "●  " + v.first; t2.textSize = 14f; t2.setTextColor(v.second)
                    card.addView(t1); card.addView(t2)
                    if (v.third.isNotEmpty()) { val t3 = TextView(this); t3.text = v.third; t3.textSize = 12f; t3.setTextColor(GRAY); card.addView(t3) }
                    if (PainelCfg.has(this, st.title)) {
                        val cb = android.widget.CheckBox(this)
                        cb.text = "Usar no painel"; cb.textSize = 13f
                        cb.isChecked = PainelCfg.enabled(this, st.title)
                        cb.setOnCheckedChangeListener { _, on -> dprefs.edit().putBoolean("use_" + st.title, on).apply() }
                        card.addView(cb)
                    }
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    lp.setMargins(dp(4), dp(4), dp(4), dp(4))
                    row.addView(card, lp)
                }
                for (k in chunk.size until 3) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                box.addView(row)
            }
        }
    }

    private fun shortReport(): String {
        val sb = StringBuilder("RESUMO DO DIAGNÓSTICO\n" + deviceInfo() + "\n")
        for (st in testable()) {
            val v = verdict(st)
            val mark = when (v.second) { GREEN -> "✔"; ORANGE -> "!"; RED -> "✖"; else -> "–" }
            sb.append(mark).append(" ").append(st.title).append(": ").append(v.first)
            if (v.third.isNotEmpty()) sb.append("  [").append(v.third).append("]")
            sb.append("\n")
        }
        if (adviceSet.isNotEmpty()) { sb.append("\nO QUE FAZER:\n"); for (a in adviceSet) sb.append("• ").append(a).append("\n") }
        return sb.toString()
    }

    @Suppress("MissingPermission")
    private fun obdTest() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            internalLaunch = true; requestPermissions(arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT), 77)
            add("Aceite a permissão de Bluetooth e toque em Teste OBD-II de novo")
            return
        }
        add("OBD-II: procurando adaptador pareado…")
        Thread {
            fun say(t: String) { handler.post { add(t) } }
            try {
                val ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
                if (ad == null || !ad.isEnabled) { say("OBD-II: Bluetooth desligado"); return@Thread }
                val dev = ad.bondedDevices.firstOrNull { d -> val n = (d.name ?: "").lowercase(Locale.US); n.contains("obd") || n.contains("elm") || n.contains("v-link") || n.contains("vlink") }
                if (dev == null) { say("OBD-II: nenhum adaptador pareado. Pareie o ELM327 (senha 1234 ou 0000) nos ajustes de Bluetooth e tente de novo."); return@Thread }
                val sock = dev.createRfcommSocketToServiceRecord(java.util.UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))
                ad.cancelDiscovery()
                sock.connect()
                val out = sock.outputStream; val inp = sock.inputStream
                fun cmd(c: String): String {
                    out.write((c + "\r").toByteArray()); out.flush()
                    val sb = StringBuilder(); val t0 = System.currentTimeMillis()
                    while (System.currentTimeMillis() - t0 < 3000) {
                        if (inp.available() > 0) { val ch = inp.read().toChar(); if (ch == '>') break; sb.append(ch) } else Thread.sleep(30)
                    }
                    return sb.toString().replace("\r", " ").replace("\n", " ").trim()
                }
                fun hex(r: String, pid: String, n: Int): List<Int>? {
                    val h = r.replace(" ", "").uppercase(Locale.US); val i = h.indexOf("41" + pid)
                    if (i < 0 || h.length < i + 4 + 2 * n) return null
                    return (0 until n).map { h.substring(i + 4 + it * 2, i + 6 + it * 2).toInt(16) }
                }
                say("OBD-II: conectado a " + dev.name)
                for (c in listOf("ATZ", "ATE0", "ATSP0")) say("  " + c + " → " + cmd(c))
                val rpm = cmd("010C"); say("  RPM: " + (hex(rpm, "0C", 2)?.let { ((it[0] * 256 + it[1]) / 4).toString() } ?: ("sem resposta (" + rpm + ")")))
                val tmp = cmd("0105"); say("  Temperatura da água: " + (hex(tmp, "05", 1)?.let { (it[0] - 40).toString() + " °C" } ?: ("sem resposta (" + tmp + ")")))
                val vel = cmd("010D"); say("  Velocidade: " + (hex(vel, "0D", 1)?.let { it[0].toString() + " km/h" } ?: ("sem resposta (" + vel + ")")))
                say("  Bateria: " + cmd("ATRV"))
                sock.close()
                say("OBD-II: terminado. Para a Hilux 2011 a ECU pode não responder; o relatório mostra o que veio.")
            } catch (e: Exception) { say("OBD-II: erro " + e.javaClass.simpleName + ": " + (e.message ?: "")) }
        }.start()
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

    private fun pill(col: Int, r: Int = 14): android.graphics.drawable.GradientDrawable {
        val g = android.graphics.drawable.GradientDrawable()
        g.setColor(col); g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun btn(t: String, primary: Boolean = false): Button {
        val b = Button(this)
        b.text = t
        b.isAllCaps = false
        b.textSize = 15f
        b.stateListAnimator = null
        b.setTextColor(if (primary) Color.WHITE else Color.parseColor("#2A3B52"))
        b.background = pill(if (primary) Color.parseColor("#2F6FC0") else Color.WHITE, 25).also { if (!primary) it.setStroke(dp(1), Color.parseColor("#D3DEEE")) }
        b.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        b.setPadding(dp(18), dp(6), dp(18), dp(6))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(50))
        lp.setMargins(dp(4), dp(4), dp(4), dp(4))
        b.layoutParams = lp
        return b
    }

    // ---------- passo a passo ----------
    private class Step(val title: String, val art: Int, val param: Int, val phases: List<Pair<String, String>>, val tip: String = "")

    private val steps: List<Step> by lazy { listOf(
        Step("Antes de começar", 18, 0, listOf("Estacione em local plano e seguro, com o freio de mão puxado. Deixe a multimídia carregada. Na primeira rodada o motor fica desligado (chave em ACC); depois troque para a rodada MOTOR e repita. Para cada passo: faça a ação, toque em Já fiz isso e depois desfaça." to ""), "Dica: o app lê cada instrução em voz alta. Toque em Voz para desligar."),
        Step("Gire a chave até ACC", 0, 0, listOf("Com o carro parado em local seguro, gire a chave até a posição ACC (primeiro estalo, motor desligado)." to "Chave: ACC"), "Se a multimídia já estiver ligada, está certo."),
        Step("Farol baixo", 1, 0, listOf("Gire a ponta da alavanca esquerda do volante para ligar o farol baixo." to "Farol baixo: LIGUEI", "Agora gire de volta e desligue o farol." to "Farol baixo: DESLIGUEI")),
        Step("Luz de posição", 1, 1, listOf("Gire a alavanca esquerda uma posição, só para as lanternas." to "Luz de posição/lanterna: LIGUEI", "Desligue de novo." to "Luz de posição/lanterna: DESLIGUEI")),
        Step("Farol alto", 1, 2, listOf("Com o farol baixo ligado, empurre a alavanca esquerda para a frente." to "Farol alto: LIGUEI", "Puxe de volta e desligue o farol." to "Farol alto: DESLIGUEI")),
        Step("Farol de milha", 1, 3, listOf("Ligue o farol de milha (botão ou giro da alavanca, conforme o seu carro)." to "Farol de milha: LIGUEI", "Desligue o farol de milha." to "Farol de milha: DESLIGUEI"), "Se o seu carro não tem, toque em Pular."),
        Step("Pisca esquerdo", 2, 0, listOf("Empurre a alavanca esquerda para baixo (esquerda) e deixe piscar uns 3 segundos." to "Pisca esquerdo: LIGUEI", "Volte a alavanca para o meio." to "Piscas: DESLIGUEI")),
        Step("Pisca direito", 2, 1, listOf("Empurre a alavanca para cima (direita) e deixe piscar uns 3 segundos." to "Pisca direito: LIGUEI", "Volte a alavanca para o meio." to "Piscas: DESLIGUEI")),
        Step("Pisca-alerta", 2, 2, listOf("Aperte o botão do triângulo vermelho no painel." to "Pisca-alerta: LIGUEI", "Aperte de novo para desligar." to "Piscas: DESLIGUEI")),
        Step("Pedal do freio", 3, 0, listOf("Pise e segure o pedal do freio." to "Freio: PISEI", "Solte o pedal." to "Freio: SOLTEI")),
        Step("Marcha ré", 4, 0, listOf("Com o pé no freio, engate a ré." to "Ré: ENGATEI", "Volte para o ponto morto (N) ou P." to "Ré: TIREI"), "Se a câmera de ré abrir, deixe aberta alguns segundos."),
        Step("Freio de mão", 5, 0, listOf("Puxe o freio de mão." to "Freio de mão: PUXEI", "Solte o freio de mão." to "Freio de mão: SOLTEI")),
        Step("Porta do motorista", 6, 0, listOf("Abra a porta do motorista." to "Porta: ABRI", "Feche a porta." to "Porta: FECHEI")),
        Step("Cinto de segurança", 7, 0, listOf("Desafivele o cinto do motorista." to "Cinto: DESAFIVELEI", "Afivele o cinto." to "Cinto: AFIVELEI")),
        Step("Ar-condicionado", 8, 0, listOf("Ligue o ar-condicionado (botão A/C)." to "Ar-condicionado: LIGUEI", "Desligue o A/C." to "Ar-condicionado: DESLIGUEI")),
        Step("Ventilador", 9, 0, listOf("Aumente a velocidade do ventilador um nível." to "Ventilador: AUMENTEI", "Diminua um nível." to "Ventilador: DIMINUÍ")),
        Step("Temperatura do ar", 8, 0, listOf("Aumente a temperatura um nível." to "Temperatura do ar: AUMENTEI", "Diminua um nível." to "Temperatura do ar: DIMINUÍ")),
        Step("Botões do volante", 10, 0, listOf("Aperte um botão do volante de cada vez (volume, atender, mídia) e deixe 2 segundos entre eles." to "Botão do volante: APERTEI (qual?)"), "Anote em voz alta qual botão apertou, o relatório mostra a hora."),
        Step("Limpador de para-brisa", 11, 0, listOf("Ligue o limpador." to "Limpador: LIGUEI", "Desligue o limpador." to "Limpador: DESLIGUEI")),
        Step("Buzina", 12, 0, listOf("Toque a buzina rapidamente." to "Buzina: APERTEI")),
        Step("Trava central", 13, 0, listOf("Trave as portas pelo botão da porta." to "Trava central: TRAVEI", "Destrave as portas." to "Trava central: DESTRAVEI")),
        Step("Bluetooth", 15, 0, listOf("Ligue o Bluetooth pelos ajustes rápidos da multimídia." to "Bluetooth: LIGUEI", "Desligue o Bluetooth." to "Bluetooth: DESLIGUEI")),
        Step("Wi-Fi", 16, 0, listOf("Ligue o Wi-Fi pelos ajustes rápidos." to "Wi-Fi: LIGUEI", "Desligue o Wi-Fi." to "Wi-Fi: DESLIGUEI")),
        Step("Microfone", 17, 0, listOf("Silencie o microfone pelo botão do painel, se houver." to "Microfone: SILENCIEI", "Ative o microfone de novo." to "Microfone: ATIVEI"), "Se não houver botão, toque em Pular."),
        Step("Volume da multimídia", 14, 0, listOf("Aumente o volume pelo botão da multimídia." to "Volume: AUMENTEI", "Diminua o volume." to "Volume: DIMINUÍ"))
    ) }

    private var wiz: LinearLayout? = null
    private lateinit var wizTitle: TextView
    private lateinit var wizText: TextView
    private lateinit var wizCount: TextView
    private lateinit var wizTip: TextView
    private lateinit var wizArt: StepArt
    private lateinit var wizPhoto: android.widget.ImageView
    private lateinit var wizMain: Button
    private lateinit var wizBar: android.widget.ProgressBar
    private var cur: List<Step> = emptyList()
    private var wi = 0
    private var wp = 0

    private fun photoFile(i: Int) = File(filesDir, "passo_" + i + ".jpg")

    private fun buildWizard(): LinearLayout {
        val w = LinearLayout(this)
        w.orientation = LinearLayout.VERTICAL
        w.setBackgroundColor(Color.parseColor("#F4F7FC"))
        w.setPadding(dp(28), dp(20), dp(28), dp(20))
        val top = LinearLayout(this)
        top.gravity = android.view.Gravity.CENTER_VERTICAL
        wizCount = TextView(this); wizCount.textSize = 15f; wizCount.setTextColor(Color.parseColor("#5C6B80"))
        top.addView(wizCount, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = btn("Sair do passo a passo")
        close.setOnClickListener { w.visibility = View.GONE; try { tts?.stop() } catch (e: Exception) { } }
        top.addView(close)
        w.addView(top)
        wizBar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        wizBar.max = cur.size
        w.addView(wizBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)))

        val mid = LinearLayout(this)
        mid.orientation = LinearLayout.HORIZONTAL
        mid.gravity = android.view.Gravity.CENTER_VERTICAL
        val artBox = FrameLayout(this)
        wizArt = StepArt(this)
        artBox.addView(wizArt, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        wizPhoto = android.widget.ImageView(this)
        wizPhoto.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        wizPhoto.visibility = View.GONE
        artBox.addView(wizPhoto, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val ap = LinearLayout.LayoutParams(dp(300), dp(300))
        ap.rightMargin = dp(28)
        mid.addView(artBox, ap)
        val txt = LinearLayout(this)
        txt.orientation = LinearLayout.VERTICAL
        wizTitle = TextView(this); wizTitle.textSize = 30f; wizTitle.setTextColor(Color.parseColor("#1D2733")); wizTitle.setTypeface(null, Typeface.BOLD)
        wizText = TextView(this); wizText.textSize = 22f; wizText.setTextColor(Color.parseColor("#2B3A4D")); wizText.setPadding(0, dp(12), 0, dp(10))
        wizTip = TextView(this); wizTip.textSize = 16f; wizTip.setTextColor(Color.parseColor("#5C6B80"))
        val rv = TextView(this); rv.textSize = 18f; rv.setTextColor(Color.parseColor("#2F6FC0")); rv.setPadding(0, dp(14), 0, 0)
        wizResult = rv
        txt.addView(wizTitle); txt.addView(wizText); txt.addView(wizTip); txt.addView(rv)
        mid.addView(txt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        w.addView(mid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bot = LinearLayout(this)
        bot.gravity = android.view.Gravity.CENTER_VERTICAL
        val back = btn("‹ Voltar")
        back.setOnClickListener { if (wp > 0) wp-- else if (wi > 0) { wi--; wp = 0 }; showStep() }
        val skip = btn("Pular")
        skip.setOnClickListener { wi++; wp = 0; showStep() }
        val photo = btn("Minha foto")
        photo.setOnClickListener {
            try {
                val i = Intent(Intent.ACTION_GET_CONTENT); i.type = "image/*"
                startActivityForResult(i, 77)
            } catch (e: Exception) { add("Sem galeria para escolher foto") }
        }
        val vb = btn("Voz: sim")
        vb.setOnClickListener { voiceOn = !voiceOn; vb.text = "Voz: " + (if (voiceOn) "sim" else "não"); if (!voiceOn) tts?.stop() else showStep() }
        bot.addView(back); bot.addView(skip); bot.addView(photo); bot.addView(vb)
        bot.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        wizMain = btn("Já fiz isso", true)
        wizMain.textSize = 20f
        wizMain.setPadding(dp(36), dp(8), dp(36), dp(8))
        wizMain.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(60))
        wizMain.setOnClickListener {
            if (wi >= cur.size) { exportReport(); return@setOnClickListener }
            val st = cur[wi]
            if (st.phases[wp].second.isNotEmpty()) {
                add("▶▶▶ AGORA: " + st.phases[wp].second)
                startWindow(st.phases[wp].second)
            }
            wp++
            if (wp >= st.phases.size) { wi++; wp = 0 }
            showStep()
        }
        bot.addView(wizMain)
        w.addView(bot)
        return w
    }

    private fun showStep() {
        wizBar.max = maxOf(1, cur.size)
        if (wi >= cur.size) {
            wizCount.text = "Terminou"
            wizBar.progress = cur.size
            wizArt.kind = 99; wizArt.invalidate(); wizPhoto.visibility = View.GONE
            wizTitle.text = "Diagnóstico completo"
            wizText.text = "Toque em Exportar para salvar o relatório e mandar para o Drive. Depois é só me enviar."
            wizTip.text = ""
            wizMain.text = "Exportar p/ Drive"
            return
        }
        val st = cur[wi]
        wizCount.text = "Passo " + (wi + 1) + " de " + cur.size + (if (st.phases.size > 1) "  ·  parte " + (wp + 1) + " de " + st.phases.size else "")
        wizBar.progress = wi
        wizArt.kind = st.art; wizArt.param = st.param; wizArt.invalidate()
        val f = photoFile(wi)
        if (f.exists()) {
            try {
                wizPhoto.setImageBitmap(android.graphics.BitmapFactory.decodeFile(f.absolutePath, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }))
                wizPhoto.visibility = View.VISIBLE
            } catch (e: Exception) { wizPhoto.visibility = View.GONE }
        } else wizPhoto.visibility = View.GONE
        wizTitle.text = st.title
        if (winId == 0) wizResult?.text = ""
        wizText.text = st.phases[wp].first
        wizTip.text = st.tip
        say(st.title + ". " + st.phases[wp].first)
        wizMain.text = if (st.phases.size > 1 && wp == 0) "Já fiz isso" else if (st.phases.size > 1) "Desfiz" else "Já fiz isso"
    }

    private fun openWizard(onlyFailed: Boolean = false) {
        if (!running) bStart.performClick()
        cur = if (onlyFailed) steps.filter { st -> st.phases.any { ph -> resMap[ph.second]?.get(round) == false } } else steps
        if (cur.isEmpty()) { add("Nenhum teste com ✖ nesta rodada para repetir"); return }
        wi = 0; wp = 0
        showStep()
        wiz?.visibility = View.VISIBLE
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 77 && res == RESULT_OK && data?.data != null && wi < cur.size) {
            try {
                val bm = android.graphics.BitmapFactory.decodeStream(contentResolver.openInputStream(data.data!!), null,
                    android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 })
                if (bm != null) {
                    photoFile(wi).outputStream().use { bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
                    showStep()
                }
            } catch (e: Exception) { add("erro na foto: " + e.message) }
        }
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
            try { internalLaunch = true; requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1) } catch (e: Exception) { }
        }
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#F4F7FC"))
        root.setPadding(dp(16), dp(10), dp(16), dp(8))
        root.addView(ToolsBar.make(this, 0))

        val title = TextView(this)
        title.text = "Diagnóstico do carro"
        title.setTextColor(Color.parseColor("#1D2733"))
        title.setTypeface(null, Typeface.BOLD)
        title.textSize = 24f
        root.addView(title)
        status = TextView(this)
        status.setTextColor(Color.parseColor("#5C6B80"))
        status.textSize = 13f
        status.text = "Toque em Passo a passo: o app mostra o que testar, com figura, e anota tudo sozinho."
        root.addView(status)

        val st0 = TextView(this)
        st0.textSize = 14f
        st0.setTextColor(Color.parseColor("#1D2733"))
        st0.background = pill(Color.WHITE, 14)
        st0.setPadding(dp(16), dp(8), dp(16), dp(8))
        statsTv = st0
        st0.text = "Sinais captados: 0     Testes com sinal: 0     Sem sinal: 0"
        root.addView(st0, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = dp(6); it.bottomMargin = dp(4) })
        bStart = btn("Iniciar")
        val bClear = btn("Limpar")
        val bSum = btn("Info do aparelho")
        val bShort = btn("Exportar resumo")
        val bRec = btn("Gravar sinais: não")
        val bObd = btn("Teste OBD-II")
        val bWiz = btn("▶ Passo a passo", true)
        val bFil = btn("Só mudanças: não")
        val bLive = btn("Ao vivo: não")
        val bRnd = btn("Rodada: ACC")
        val bSpd = btn("Teste de velocidade")
        val bCt = btn("Acesso à câmera")
        val bHis = btn("Histórico")
        val bCfg = btn("Exportar config")
        val bTrip = btn("Modo viagem: não")
        val bRep = btn("Repetir só os ✖")
        val bDark = btn("Tema: claro")
        val bSh = btn("Shizuku: ligar leitura do sistema")
        val bGps = btn("Testar GPS/velocidade")
        val bApps = btn("Apps de sistema")
        val bOpt = btn("Otimizar a multimídia", true)
        val bSave = btn("Salvar relatório")
        val bCopy = btn("Copiar")
        val bShare = btn("Compartilhar")
        val bExp = btn("Exportar p/ Drive", true)
        val bSens = btn("Sensores ao vivo")
        val bCam = btn("Câmeras (ré)")
        val bRaw = btn("Teclas cruas (10s)")
        // principais sempre visíveis; o resto fica em abas para não virar uma fileira de botões
        val prim = LinearLayout(this)
        prim.orientation = LinearLayout.HORIZONTAL
        val bTools = btn("Ferramentas ▾")
        prim.addView(bWiz); prim.addView(bTools)
        root.addView(prim)
        val toolsBox = LinearLayout(this)
        toolsBox.orientation = LinearLayout.VERTICAL
        toolsBox.visibility = View.GONE
        val tabRow = LinearLayout(this)
        tabRow.orientation = LinearLayout.HORIZONTAL
        val tabBtns = listOf("Testes", "Relatório", "Opções", "Marcar à mão").map { btn(it) }
        for (tb in tabBtns) tabRow.addView(tb)
        toolsBox.addView(tabRow)
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.HORIZONTAL
        val hsPanel = HorizontalScrollView(this)
        hsPanel.addView(panel)
        toolsBox.addView(hsPanel)
        root.addView(toolsBox)
        bTools.setOnClickListener {
            val on = toolsBox.visibility != View.VISIBLE
            toolsBox.visibility = if (on) View.VISIBLE else View.GONE
            bTools.text = if (on) "Ferramentas ▴" else "Ferramentas ▾"
        }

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
        left.visibility = View.GONE
        val groups: List<List<Button>> = listOf(
            listOf(bOpt, bStart, bSum, bSpd, bGps, bCt, bCam, bSens, bRaw, bObd, bRep),
            listOf(bExp, bShort, bSave, bCopy, bShare, bCfg, bHis, bClear),
            listOf(bFil, bLive, bRnd, bTrip, bRec, bDark, bSh, bApps),
            emptyList())
        fun pickTab(i: Int) {
            panel.removeAllViews()
            for (g in groups[i]) { (g.parent as? ViewGroup)?.removeView(g); panel.addView(g) }
            left.visibility = if (i == 3) View.VISIBLE else View.GONE
            for ((k, tb) in tabBtns.withIndex()) {
                tb.background = pill(if (k == i) Color.parseColor("#2F6FC0") else Color.parseColor("#E3E9F3"))
                tb.setTextColor(if (k == i) Color.WHITE else Color.parseColor("#1D2733"))
            }
        }
        for ((k, tb) in tabBtns.withIndex()) tb.setOnClickListener { pickTab(k) }
        pickTab(0)

        scroll = ScrollView(this)
        scroll.background = pill(Color.WHITE, 16)
        scroll.setPadding(dp(12), dp(10), dp(12), dp(10))
        log = TextView(this)
        log.setTextColor(Color.parseColor("#1D2733"))
        log.typeface = Typeface.MONOSPACE
        log.textSize = 12f
        scroll.addView(log)
        val sl = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        sl.leftMargin = dp(10)
        body.addView(scroll, sl)
        val modeRow = LinearLayout(this)
        modeRow.orientation = LinearLayout.HORIZONTAL
        val bModeSum = btn("Resumo")
        val bModeLog = btn("Registro técnico")
        modeRow.addView(bModeSum); modeRow.addView(bModeLog)
        val sBox = LinearLayout(this)
        sBox.orientation = LinearLayout.VERTICAL
        sumBox = sBox
        val sScroll = ScrollView(this)
        sScroll.addView(sBox)
        val slp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        slp.leftMargin = dp(10)
        body.addView(sScroll, slp)
        fun showMode(m: Int) {
            sScroll.visibility = if (m == 0) View.VISIBLE else View.GONE
            scroll.visibility = if (m == 1) View.VISIBLE else View.GONE
            bModeSum.background = pill(if (m == 0) Color.parseColor("#2F6FC0") else Color.parseColor("#E3E9F3"))
            bModeSum.setTextColor(if (m == 0) Color.WHITE else Color.parseColor("#1D2733"))
            bModeLog.background = pill(if (m == 1) Color.parseColor("#2F6FC0") else Color.parseColor("#E3E9F3"))
            bModeLog.setTextColor(if (m == 1) Color.WHITE else Color.parseColor("#1D2733"))
            if (m == 0) refreshSummary()
        }
        bModeSum.setOnClickListener { showMode(0) }
        bModeLog.setOnClickListener { showMode(1) }
        modeRow.visibility = View.GONE
        onTested = { t -> modeRow.visibility = if (t) View.VISIBLE else View.GONE }
        root.addView(modeRow)
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        statsTv?.visibility = View.GONE
        status.visibility = View.GONE
        showMode(0)
        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val wv = buildWizard()
        wv.visibility = View.GONE
        wiz = wv
        frame.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(frame)
        bWiz.setOnClickListener { openWizard() }
        bLive.setOnClickListener { liveMode = !liveMode; bLive.text = "Ao vivo: " + (if (liveMode) "sim" else "não"); if (liveMode && !running) bStart.performClick() }
        bRnd.setOnClickListener { round = if (round == "ACC") "MOTOR" else "ACC"; bRnd.text = "Rodada: " + round; add("Rodada trocada para " + (if (round == "ACC") "chave em ACC (motor desligado)" else "MOTOR LIGADO")) }
        bSpd.setOnClickListener { speedTest() }
        bCt.setOnClickListener { cameraTest() }
        bHis.setOnClickListener { showHistory() }
        bCfg.setOnClickListener { exportConfig() }
        bTrip.setOnClickListener { toggleTrip(bTrip) }
        bRep.setOnClickListener { openWizard(true) }
        fun themeDark(): Boolean {
            val th = dprefs.getString("theme", "auto") ?: "auto"
            val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            return th == "escuro"
        }
        bDark.setOnClickListener {
            val nx = if (dprefs.getString("theme", "claro") == "escuro") "claro" else "escuro"
            dprefs.edit().putString("theme", nx).apply()
            bDark.text = "Tema: " + nx
            applyDark(frame, themeDark())
        }
        bDark.text = "Tema: " + (if (dprefs.getString("theme", "claro") == "escuro") "escuro" else "claro")
        if (themeDark()) applyDark(frame, true)
        val lt = TextView(this)
        lt.textSize = 28f; lt.setTextColor(Color.WHITE); lt.setTypeface(null, Typeface.BOLD)
        lt.background = pill(Color.parseColor("#2F6FC0"), 24)
        lt.setPadding(dp(34), dp(14), dp(34), dp(14))
        lt.visibility = View.GONE
        liveTv = lt
        frame.addView(lt, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL).also { it.topMargin = dp(70) })
        bFil.setOnClickListener { onlyChanges = !onlyChanges; bFil.text = "Só mudanças: " + (if (onlyChanges) "sim" else "não"); refreshLog() }

        bStart.setOnClickListener {
            if (!running) {
                running = true; prev = null; bStart.text = "Parar"; handler.post(tick)
            } else {
                running = false; bStart.text = "Iniciar"; status.text = "Parado."
            }
        }
        bClear.setOnClickListener { lines.clear(); results.clear(); resMap.clear(); okCount = 0; noCount = 0; sigTotal = 0; refreshLog(); refreshSummary() }
        bSum.setOnClickListener { summary() }
        bSh.setOnClickListener {
            if (!ShellAccess.running()) add("Shizuku não está ligado. Abra o app Shizuku e inicie primeiro.")
            else if (!ShellAccess.granted()) { ShellAccess.ask(); add("Aceite a permissão que apareceu e toque aqui de novo.") }
            else { useLogcat = !useLogcat; add(if (useLogcat) "Leitura do sistema LIGADA" else "Leitura do sistema desligada") }
        }

        bGps.setOnClickListener { toggleGps() }
        bSens.setOnClickListener { toggleSensors() }
        bShort.setOnClickListener { shareFile("resumo-hilux-" + stamp() + ".txt", "text/plain", shortReport()) }
        bRec.setOnClickListener {
            recording = !recording
            bRec.text = "Gravar sinais: " + (if (recording) "sim" else "não")
            add(if (recording) "Gravando todos os sinais em: " + File(getExternalFilesDir(null), "gravacao-sinais.txt").absolutePath else "Gravação parada")
            if (recording && !running) bStart.performClick()
        }
        bObd.setOnClickListener { obdTest() }
        bCam.setOnClickListener { toggleCamera() }
        bRaw.setOnClickListener { rawInput() }
        bOpt.setOnClickListener { startActivity(Intent(this, OtimizarActivity::class.java)) }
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
        val oldB = dprefs.getString("build", null)
        if (oldB != null && oldB != Build.DISPLAY) add("ATENÇÃO: o sistema da multimídia mudou desde o último diagnóstico (" + oldB + " → " + Build.DISPLAY + "). Refaça os testes: os sinais aprendidos podem ter mudado.")
        dprefs.edit().putString("build", Build.DISPLAY).apply()
        val last = dprefs.getLong("last", 0L)
        if (last > 0 && System.currentTimeMillis() - last > 30L * 24 * 3600 * 1000) add("LEMBRETE: o último diagnóstico tem mais de 30 dias. Vale refazer os testes.")
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        try { tts?.shutdown() } catch (e: Exception) { }
        try { unregisterReceiver(rx) } catch (e: Exception) { }
        try { contentResolver.unregisterContentObserver(obs) } catch (e: Exception) { }
        try { if (sensing) (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(sl) } catch (e: Exception) { }
        try { camCb?.let { (getSystemService(Context.CAMERA_SERVICE) as CameraManager).unregisterAvailabilityCallback(it) } } catch (e: Exception) { }
        try { gps?.let { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(it) } } catch (e: Exception) { }
        super.onDestroy()
    }
}
