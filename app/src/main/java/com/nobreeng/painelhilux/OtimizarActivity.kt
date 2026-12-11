package com.nobreeng.painelhilux

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*

/**
 * Otimizar: lista os apps da multimídia, mostra quanta memória cada um usa e desativa (reversível)
 * os que não fazem falta, usando o Shizuku. Nada é apagado: "Desfazer" reativa tudo.
 */
class OtimizarActivity : Activity() {
    private class Item(val label: String, val pkg: String, val icon: android.graphics.drawable.Drawable?, val system: Boolean, var enabled: Boolean, var mb: Int, val tier: Int) {
        var checked = false
    }
    // tier 0 protegido, 1 sugerido (seguro), 2 cuidado (sistema desconhecido), 3 app seu
    private val ui = Handler(Looper.getMainLooper())
    private val all = ArrayList<Item>()
    private var view = ArrayList<Item>()
    private var filter = 0
    private lateinit var list: ListView
    private lateinit var info: TextView
    private lateinit var adapter: BaseAdapter
    private val prefs by lazy { getSharedPreferences("otimizar", MODE_PRIVATE) }

    private val protectedPfx = listOf("android", "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.server", "com.android.providers", "com.android.bluetooth",
        "com.android.inputmethod", "com.android.webview", "com.google.android.webview", "com.android.packageinstaller", "com.google.android.packageinstaller", "com.android.permissioncontroller",
        "com.google.android.permissioncontroller", "com.android.shell", "com.android.location", "com.android.wifi", "com.android.networkstack", "com.google.android.networkstack", "com.android.captiveportal",
        "com.android.nfc", "com.android.certinstaller", "com.android.keychain", "com.android.externalstorage", "com.android.mtp", "com.android.documentsui", "com.android.vending",
        "com.google.android.gms", "com.google.android.gsf", "com.google.android.ext", "com.google.android.permission", "com.android.cellbroadcast", "com.android.carrierconfig", "com.android.se",
        "com.android.proxyhandler", "com.android.localtransport", "com.android.backupconfirm", "com.android.statementservice", "com.android.internal", "com.android.theme", "rikka.shizuku", "moe.shizuku",
        "com.mediatek", "com.qualcomm", "com.unisoc", "com.spreadtrum", "com.sprd", "com.android.bluetoothmidiservice", "com.android.apps.tag", "com.google.android.apps.maps",
        "com.android.stk", "com.android.emergency", "com.google.android.inputmethod", "com.android.gallery3d.nothing")
    private val safePfx = listOf("com.android.email", "com.android.calendar", "com.android.gallery3d", "com.android.music", "com.android.soundrecorder", "com.android.calculator2",
        "com.android.browser", "com.android.dreams", "com.android.egg", "com.android.printspooler", "com.android.bips", "com.android.wallpaper", "com.android.wallpaperbackup",
        "com.android.traceur", "com.android.dynsystem", "com.android.hotwordenrollment", "com.android.bookmarkprovider", "com.android.protips", "com.android.managedprovisioning",
        "com.android.simappdialog", "com.android.sharedstoragebackup", "com.android.deskclock", "com.android.quicksearchbox", "com.android.musicfx.nothing",
        "com.google.android.youtube", "com.google.android.music", "com.google.android.videos", "com.google.android.gm", "com.google.android.talk", "com.google.android.googlequicksearchbox",
        "com.google.android.feedback", "com.google.android.partnersetup", "com.google.android.syncadapters", "com.google.android.apps.photos", "com.google.android.apps.docs",
        "com.google.android.apps.tachyon", "com.google.android.apps.magazines", "com.google.android.play.games", "com.google.android.calendar", "com.google.android.contacts.nothing")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun pill(c: Int, r: Int = 14) = GradientDrawable().also { it.setColor(c); it.cornerRadius = dp(r).toFloat() }
    private fun btn(t: String, primary: Boolean = false, f: () -> Unit): Button {
        val b = Button(this); b.text = t; b.isAllCaps = false; b.textSize = 15f; b.stateListAnimator = null
        b.setTextColor(if (primary) Color.WHITE else Color.parseColor("#2A3B52"))
        b.background = pill(if (primary) Color.parseColor("#2F6FC0") else Color.WHITE, 25).also { if (!primary) it.setStroke(dp(1), Color.parseColor("#D3DEEE")) }
        b.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        b.setPadding(dp(18), dp(6), dp(18), dp(6))
        b.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(50)).also { it.setMargins(dp(4), dp(4), dp(4), dp(4)) }
        b.setOnClickListener { f() }
        return b
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#F4F7FC"))
        root.setPadding(dp(16), dp(10), dp(16), dp(8))
        root.addView(ToolsBar.make(this, 1))
        val t = TextView(this); t.text = "Otimizar a multimídia"; t.textSize = 24f; t.setTypeface(null, Typeface.BOLD); t.setTextColor(Color.parseColor("#1D2733"))
        root.addView(t)
        info = TextView(this); info.textSize = 14f; info.setTextColor(Color.parseColor("#5C6B80")); info.setPadding(0, dp(2), 0, dp(6))
        root.addView(info)
        val row = LinearLayout(this)
        row.addView(btn("Otimizar agora", true) { if (sh()) cleanNow() else autoNow() })
        row.addView(btn("Desativar marcados") { confirmDisable() })
        row.addView(btn("Desfazer tudo") { undoAll() })
        row.addView(btn("Limpar cache e memória") { cleanNow() })
        row.addView(btn("Ajuda manual") { manualGuide() })
        row.addView(btn("Modo essencial", true) { essential() })
        row.addView(btn("Otimização profunda") { deep() })
        row.addView(btn("Memória automática: " + (if (prefs.getBoolean("memguard", false)) "sim" else "não")) { }.also { bb ->
            bb.setOnClickListener {
                val n = !prefs.getBoolean("memguard", false)
                getSharedPreferences("painel", MODE_PRIVATE).edit().putBoolean("memguard", n).apply()
                prefs.edit().putBoolean("memguard", n).apply()
                bb.text = "Memória automática: " + (if (n) "sim" else "não")
                Toast.makeText(this, if (n) "Quando a memória livre cair, o painel fecha o que está escondido" else "Desligado", Toast.LENGTH_LONG).show()
            }
        })
        row.addView(btn("Animações rápidas") { toggleAnim() })
        val hs = HorizontalScrollView(this); hs.addView(row); root.addView(hs)
        val fr = LinearLayout(this)
        val names = listOf("Sugeridos", "Mais pesados", "Seus apps", "Desativados", "Todos")
        for ((i, n) in names.withIndex()) fr.addView(btn(n) { filter = i; applyFilter(); markFilter() }.also { filBtns.add(it) })
        val hs2 = HorizontalScrollView(this); hs2.addView(fr); root.addView(hs2); markFilter()
        list = ListView(this)
        list.divider = null
        adapter = object : BaseAdapter() {
            override fun getCount() = view.size
            override fun getItem(p: Int) = view[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val it = view[p]
                val r = LinearLayout(this@OtimizarActivity)
                r.gravity = android.view.Gravity.CENTER_VERTICAL
                r.background = pill(Color.WHITE, 14)
                r.setPadding(dp(12), dp(8), dp(12), dp(8))
                r.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(68))
                val cb = CheckBox(this@OtimizarActivity)
                cb.isChecked = it.checked
                cb.isEnabled = it.tier != 0 && it.enabled
                cb.setOnCheckedChangeListener { _, v -> it.checked = v; updInfo() }
                r.addView(cb)
                val ic = ImageView(this@OtimizarActivity); ic.setImageDrawable(it.icon)
                r.addView(ic, LinearLayout.LayoutParams(dp(40), dp(40)).also { l -> l.setMargins(dp(4), 0, dp(12), 0) })
                val col = LinearLayout(this@OtimizarActivity); col.orientation = LinearLayout.VERTICAL
                val a = TextView(this@OtimizarActivity); a.text = it.label; a.textSize = 17f; a.setTypeface(null, Typeface.BOLD); a.setTextColor(Color.parseColor("#1D2733")); a.setSingleLine()
                val b2 = TextView(this@OtimizarActivity); b2.text = it.pkg; b2.textSize = 12f; b2.setTextColor(Color.parseColor("#8A97AA")); b2.setSingleLine()
                col.addView(a); col.addView(b2)
                r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val tag = TextView(this@OtimizarActivity); tag.textSize = 14f; tag.gravity = android.view.Gravity.END
                val (txt, c) = when {
                    !it.enabled -> "desativado" to "#8A97AA"
                    it.tier == 0 -> "protegido" to "#1F9D55"
                    it.tier == 1 -> "seguro desativar" to "#2F6FC0"
                    it.tier == 2 -> "cuidado" to "#E08A1E"
                    else -> "seu app" to "#5C6B80"
                }
                tag.text = txt + (if (it.mb > 0) "\n" + it.mb + " MB" else ""); tag.setTextColor(Color.parseColor(c))
                r.addView(tag)
                val w = FrameLayout(this@OtimizarActivity); w.addView(r)
                if (it.tier != 0) r.setOnClickListener { _ ->
                    try { startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + it.pkg))) } catch (e: Exception) { }
                }
                w.setPadding(0, dp(3), 0, dp(3))
                w.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76))
                return w
            }
        }
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        if (!sh() && ShellAccess.running()) ShellAccess.ask()
        load()
        if (!sh()) autoInit()
    }

    private fun sh() = ShellAccess.granted()
    private val walk = ArrayDeque<String>()
    private var walkAct = false

    /** Sem Shizuku: liga a memória automática e faz uma limpeza assim que a tela abre. */
    private fun autoInit() {
        val p = getSharedPreferences("painel", MODE_PRIVATE)
        if (!prefs.getBoolean("autoinit", false)) { p.edit().putBoolean("memguard", true).apply(); prefs.edit().putBoolean("memguard", true).putBoolean("autoinit", true).apply() }
        autoNow(false)
    }

    /** Fecha tudo que roda escondido e mostra a memória antes e depois. Funciona sem Shizuku. */
    private fun autoNow(toast: Boolean = true) {
        val before = Limpeza.memInfo().first
        info.text = "Limpando…"
        Thread {
            val n = Limpeza.killBackground(this)
            Thread.sleep(1800)
            val after = Limpeza.memInfo().first
            ui.post {
                if (toast) Toast.makeText(this, "Pronto: $n apps conferidos. Livre: $before → $after MB", Toast.LENGTH_LONG).show()
                lastAuto = "última limpeza: $before → $after MB livres"
                updInfo()
            }
        }.start()
    }
    private var lastAuto = ""

    /** Sem Shizuku: abre a tela de cada app da fila, um depois do outro; você só toca em Desativar e volta. */
    private fun startWalk(pk: List<String>) {
        walk.clear(); walk.addAll(pk); walkAct = true; nextWalk()
    }
    private fun nextWalk() {
        val p = walk.removeFirstOrNull()
        if (p == null) { walkAct = false; Toast.makeText(this, "Fila terminada", Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, "Toque em Desativar e volte (faltam " + walk.size + ")", Toast.LENGTH_SHORT).show()
        try { startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$p"))) } catch (e: Exception) { nextWalk() }
    }

    override fun onResume() { super.onResume(); if (all.isNotEmpty()) load(); if (walkAct && walk.isNotEmpty()) ui.postDelayed({ nextWalk() }, 500) else walkAct = false }

    private fun starts(p: String, l: List<String>) = l.any { p == it || p.startsWith("$it.") || p.startsWith(it) }

    private fun load() {
        Thread {
            val pm = packageManager
            val mem = HashMap<String, Int>()
            if (ShellAccess.granted()) {
                // memória por processo (KB) somada por app
                ShellAccess.run("ps -A -o RSS,NAME").lines().drop(1).forEach { ln ->
                    val p = ln.trim().split(Regex("\\s+"))
                    if (p.size >= 2) { val kb = p[0].toIntOrNull() ?: return@forEach; val n = p[1].substringBefore(":"); mem[n] = (mem[n] ?: 0) + kb }
                }
            }
            val items = ArrayList<Item>()
            for (ai in pm.getInstalledApplications(0)) {
                if (ai.packageName == packageName) continue
                val sys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val pkg = ai.packageName
                val low = pkg.lowercase()
                val tier = when {
                    starts(pkg, protectedPfx) || low.contains("launcher") || low.contains("systemui") -> 0
                    starts(pkg, safePfx) -> 1
                    sys -> 2
                    else -> 3
                }
                val label = try { pm.getApplicationLabel(ai).toString() } catch (e: Exception) { pkg }
                items.add(Item(label, pkg, try { pm.getApplicationIcon(ai) } catch (e: Exception) { null }, sys, ai.enabled, (mem[pkg] ?: 0) / 1024, tier))
            }
            ui.post {
                all.clear(); all.addAll(items)
                for (i in all) if (i.tier == 1 && i.enabled) i.checked = true
                applyFilter()
            }
        }.start()
    }

    private val filBtns = ArrayList<Button>()
    private fun markFilter() {
        for ((i, b) in filBtns.withIndex()) {
            val on = i == filter
            b.setTextColor(if (on) Color.parseColor("#2F6FC0") else Color.parseColor("#2A3B52"))
            b.background = pill(if (on) Color.parseColor("#E4EEFB") else Color.WHITE, 25).also { it.setStroke(dp(if (on) 2 else 1), if (on) Color.parseColor("#2F6FC0") else Color.parseColor("#D3DEEE")) }
        }
    }

    private fun applyFilter() {
        view = ArrayList(when (filter) {
            0 -> all.filter { it.tier == 1 && it.enabled }
            1 -> if (sh()) all.filter { it.mb > 0 && it.enabled }.sortedByDescending { it.mb } else all.filter { it.enabled && it.tier != 0 }.sortedBy { it.label.lowercase() }
            2 -> all.filter { it.tier == 3 }
            3 -> all.filter { !it.enabled }
            else -> all
        }.let { if (filter == 1) it else it.sortedWith(compareByDescending<Item> { x -> x.mb }.thenBy { x -> x.label.lowercase() }) })
        adapter.notifyDataSetChanged()
        updInfo()
    }

    private fun ram(): String {
        return try {
            val m = java.io.File("/proc/meminfo").readLines().associate { it.substringBefore(":") to (it.substringAfter(":").trim().split(" ")[0].toLongOrNull() ?: 0L) }
            val tot = (m["MemTotal"] ?: 0) / 1024; val av = (m["MemAvailable"] ?: 0) / 1024
            "Memória livre: $av de $tot MB (" + (if (tot > 0) av * 100 / tot else 0) + "%)"
        } catch (e: Exception) { "" }
    }

    private fun updInfo() {
        val sel = all.filter { it.checked && it.enabled && it.tier != 0 }
        val off = all.count { !it.enabled }
        info.text = if (sh()) ram() + " · ${all.size} apps · ${sel.size} marcados (${sel.sumOf { it.mb }} MB em uso) · $off desativados. Nada é apagado: Desfazer tudo reativa."
        else ram() + " · modo automático (sem Shizuku) · memória automática " + (if (getSharedPreferences("painel", MODE_PRIVATE).getBoolean("memguard", false)) "ligada" else "desligada") + (if (lastAuto.isNotEmpty()) " · $lastAuto" else "")
    }

    private fun need(): Boolean {
        return true
    }

    private fun confirmDisable() {
        val sel = all.filter { it.checked && it.enabled && it.tier != 0 }
        if (sel.isEmpty()) { Toast.makeText(this, "Nada marcado", Toast.LENGTH_SHORT).show(); return }
        if (!sh()) {
            AlertDialog.Builder(this).setTitle("Desativar " + sel.size + " apps?")
                .setMessage("Sem Shizuku o Android pede um toque por app. Vou abrir a tela de cada um em fila: toque em Desativar (ou Forçar parada) e volte. Nada é apagado.")
                .setPositiveButton("Começar") { _, _ -> startWalk(sel.map { it.pkg }) }.setNegativeButton("Cancelar", null).show()
            return
        }
        val risky = sel.count { it.tier == 2 }
        AlertDialog.Builder(this).setTitle("Desativar " + sel.size + " apps?")
            .setMessage("Eles somem do menu e param de rodar. Dá para reativar a qualquer momento em Desfazer tudo." + (if (risky > 0) "\n\nAtenção: $risky são do sistema e desconhecidos. Se algo da multimídia deixar de funcionar, toque em Desfazer tudo." else ""))
            .setPositiveButton("Desativar") { _, _ -> disable(sel) }.setNegativeButton("Cancelar", null).show()
    }

    private fun disable(sel: List<Item>) {
        info.text = "Desativando…"
        Thread {
            val done = ArrayList<String>()
            for (i in sel) {
                ShellAccess.run("am force-stop " + i.pkg)
                val o = ShellAccess.run("pm disable-user --user 0 " + i.pkg)
                if (o.contains("disabled")) done.add(i.pkg)
            }
            val old = prefs.getStringSet("off", emptySet())!!.toMutableSet()
            old.addAll(done)
            prefs.edit().putStringSet("off", old).apply()
            ui.post { Toast.makeText(this, done.size.toString() + " de " + sel.size + " desativados", Toast.LENGTH_LONG).show(); load() }
        }.start()
    }

    private fun undoAll() {
        if (!sh()) {
            val dis = all.filter { !it.enabled }.map { it.pkg }
            if (dis.isEmpty()) { Toast.makeText(this, "Nada para reativar", Toast.LENGTH_SHORT).show(); return }
            AlertDialog.Builder(this).setTitle("Reativar " + dis.size + " apps?").setMessage("Vou abrir a tela de cada um: toque em Ativar e volte.")
                .setPositiveButton("Começar") { _, _ -> startWalk(dis) }.setNegativeButton("Cancelar", null).show()
            return
        }
        val set = prefs.getStringSet("off", emptySet())!!.toSet()
        val dis = all.filter { !it.enabled }.map { it.pkg }.toSet()
        val todo = (set + dis).toList()
        if (todo.isEmpty() && !prefs.getBoolean("essential", false) && prefs.getStringSet("u_bg", emptySet())!!.isEmpty()) { Toast.makeText(this, "Nada para reativar", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle("Reativar " + todo.size + " apps?").setPositiveButton("Reativar") { _, _ ->
            Thread {
                for (p in todo) ShellAccess.run("pm enable " + p)
                for (p in prefs.getStringSet("u_bg", emptySet())!!) { ShellAccess.run("cmd appops set $p RUN_IN_BACKGROUND allow"); ShellAccess.run("cmd appops set $p RUN_ANY_IN_BACKGROUND allow") }
                if (prefs.getBoolean("essential", false)) {
                    val op = prefs.getString("u_proc", "") ?: ""
                    if (op.isEmpty() || op == "null") { ShellAccess.run("device_config delete activity_manager max_cached_processes"); ShellAccess.run("settings delete global activity_manager_constants") }
                    else ShellAccess.run("device_config put activity_manager max_cached_processes " + op)
                    ShellAccess.run("settings put global wifi_scan_always_enabled 1"); ShellAccess.run("settings put global ble_scan_always_enabled 1")
                    for (k in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")) ShellAccess.run("settings put global $k 1.0")
                    getSharedPreferences("painel", MODE_PRIVATE).edit().putBoolean("memguard", false).apply()
                }
                prefs.edit().remove("off").remove("u_bg").remove("essential").putBoolean("fastanim", false).apply()
                ui.post { Toast.makeText(this, "Reativados", Toast.LENGTH_SHORT).show(); load() }
            }.start()
        }.setNegativeButton("Cancelar", null).show()
    }

    private fun cleanNow() {
        if (!sh()) { autoNow(); return }
        info.text = "Limpando…"
        Thread {
            ShellAccess.run("pm trim-caches 999G")
            ShellAccess.run("am kill-all")
            ui.post { Toast.makeText(this, "Cache e apps em segundo plano limpos", Toast.LENGTH_LONG).show(); load() }
        }.start()
    }

    private val keep = listOf("maps", "waze", "deezer", "radio", "fm", "bluetooth", "canbus", "can", "mcu", "car", "vehicle", "carro", "camera", "360", "avm", "dsp", "equal", "inputmethod", "keyboard", "dialer", "phone", "settings", "launcher", "shizuku", "painel", "hilux")
    private fun isKeep(i: Item): Boolean { val s = (i.pkg + " " + i.label).lowercase(); return i.tier == 0 || keep.any { s.contains(it) } }

    /** Modo essencial: só GPS, Deezer, rádio, avisos do carro e o menu ficam à vontade. O resto não roda escondido. */
    /** Caminho sem Shizuku: tudo feito pelas telas do próprio Android. */
    private fun manualGuide() {
        val dev = try { android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 } catch (e: Exception) { false }
        val msg = "Sem o Shizuku o painel não consegue desativar apps sozinho, mas o Android permite fazer o essencial à mão:\n\n" +
            "1. Toque em qualquer app da lista: abre a tela dele. Use Desativar (apps de fábrica), Forçar parada, Armazenamento → Limpar cache e, se existir, Bateria → Restringir (não deixa rodar escondido).\n\n" +
            "2. Opções do desenvolvedor" + (if (dev) " (já estão ligadas)" else " (toque 7 vezes em Número da versão, em Sobre)") + ":\n" +
            "• Limite de processos em segundo plano → no máximo 2 ou 3 processos\n" +
            "• Escala de animação da janela, de transição e de duração → 0,5x\n" +
            "• Serviços em execução → pare o que não for do carro, do GPS, do Deezer ou do rádio\n\n" +
            "3. Configurações → Apps → Todos: desative as sugestões marcadas em azul na lista."
        AlertDialog.Builder(this).setTitle("Otimizar sem Shizuku").setMessage(msg)
            .setPositiveButton("Opções do desenvolvedor") { _, _ ->
                try { startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                catch (e: Exception) { try { startActivity(android.content.Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)) } catch (e2: Exception) { Toast.makeText(this, "Abra Configurações → Sobre", Toast.LENGTH_LONG).show() } }
            }
            .setNeutralButton("Lista de apps") { _, _ -> try { startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)) } catch (e: Exception) { } }
            .setNegativeButton("Fechar", null).show()
    }

    private fun essential() {
        if (!sh()) {
            val off = all.filter { it.tier == 1 && it.enabled && !isKeep(it) }
            AlertDialog.Builder(this).setTitle("Modo essencial (sem Shizuku)")
                .setMessage("Ficam livres: GPS, Deezer, rádio, avisos do carro, Bluetooth, câmeras e o menu.\n\n• Fecho agora tudo que roda escondido e deixo a memória automática ligada (limpa sozinha quando a RAM baixar).\n• " + off.size + " apps de fábrica sugeridos: abro a tela de cada um para você tocar em Desativar.\n\nO limite de processos e as animações dependem de Shizuku ou do ADB; veja Ajuda manual.")
                .setPositiveButton("Aplicar") { _, _ ->
                    getSharedPreferences("painel", MODE_PRIVATE).edit().putBoolean("memguard", true).apply(); prefs.edit().putBoolean("memguard", true).apply()
                    autoNow()
                    if (off.isNotEmpty()) startWalk(off.map { it.pkg })
                }.setNegativeButton("Cancelar", null).show()
            return
        }
        val off = all.filter { it.tier == 1 && it.enabled && !isKeep(it) }
        val bg = all.filter { it.tier == 3 && it.enabled && !isKeep(it) }
        val unk = all.count { it.tier == 2 && it.enabled && !isKeep(it) }
        val msg = "Ficam livres: GPS (Maps/Waze), Deezer, rádio, avisos do carro, Bluetooth, câmeras, Ajustes e o menu do painel.\n\n" +
            "• " + off.size + " apps de fábrica serão desativados (somem do menu).\n" +
            "• " + bg.size + " apps seus continuam instalados e abrem normalmente, mas não rodam escondidos.\n" +
            "• Limite de 4 processos em segundo plano, animações mais rápidas e buscas de rede escondidas desligadas.\n" +
            (if (unk > 0) "\n$unk apps de sistema desconhecidos não foram mexidos (reveja na lista, filtro Todos)." else "") +
            "\n\nTudo volta com Desfazer tudo."
        AlertDialog.Builder(this).setTitle("Modo essencial").setMessage(msg)
            .setPositiveButton("Aplicar") { _, _ ->
                info.text = "Aplicando…"
                Thread {
                    val oldProc = ShellAccess.run("device_config get activity_manager max_cached_processes").trim()
                    for (i in off) { ShellAccess.run("am force-stop " + i.pkg); ShellAccess.run("pm disable-user --user 0 " + i.pkg) }
                    val offSet = prefs.getStringSet("off", emptySet())!!.toMutableSet(); offSet.addAll(off.map { it.pkg }); prefs.edit().putStringSet("off", offSet).apply()
                    for (i in bg) {
                        ShellAccess.run("cmd appops set " + i.pkg + " RUN_IN_BACKGROUND ignore"); ShellAccess.run("cmd appops set " + i.pkg + " RUN_ANY_IN_BACKGROUND ignore")
                        ShellAccess.run("am force-stop " + i.pkg)
                    }
                    val bgSet = prefs.getStringSet("u_bg", emptySet())!!.toMutableSet(); bgSet.addAll(bg.map { it.pkg })
                    val e = prefs.edit(); e.putStringSet("u_bg", bgSet); e.putString("u_proc", oldProc); e.apply()
                    ShellAccess.run("device_config put activity_manager max_cached_processes 4")
                    ShellAccess.run("settings put global activity_manager_constants max_cached_processes=4")
                    ShellAccess.run("settings put global wifi_scan_always_enabled 0"); ShellAccess.run("settings put global ble_scan_always_enabled 0")
                    for (k in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")) ShellAccess.run("settings put global $k 0.5")
                    prefs.edit().putBoolean("fastanim", true).putBoolean("essential", true).apply()
                    getSharedPreferences("painel", MODE_PRIVATE).edit().putBoolean("memguard", true).apply()
                    ShellAccess.run("pm trim-caches 999G"); ShellAccess.run("am kill-all")
                    Thread.sleep(2500)
                    ui.post { Toast.makeText(this, "Modo essencial ligado. " + ram(), Toast.LENGTH_LONG).show(); load() }
                }.start()
            }.setNegativeButton("Cancelar", null).show()
    }

    private class Tw(val name: String, val note: String, var on: Boolean, val apply: () -> Unit, val undo: () -> Unit)

    private fun g(k: String) = ShellAccess.run("settings get global $k").trim()

    private fun deep() {
        if (!sh()) {
            AlertDialog.Builder(this).setTitle("Otimização profunda")
                .setMessage("Os ajustes profundos (limite de processos, buscas de rede, compilar apps) mudam o sistema e exigem Shizuku ou ADB. Sem eles faço o que o Android permite: fechar o que roda escondido e manter a memória automática ligada.")
                .setPositiveButton("Fazer agora") { _, _ ->
                    getSharedPreferences("painel", MODE_PRIVATE).edit().putBoolean("memguard", true).apply(); prefs.edit().putBoolean("memguard", true).apply(); autoNow()
                }.setNegativeButton("Cancelar", null).show()
            return
        }
        val oldProc = ShellAccess.run("device_config get activity_manager max_cached_processes").trim()
        val oldWifi = g("wifi_scan_always_enabled"); val oldBle = g("ble_scan_always_enabled"); val oldNet = g("network_recommendations_enabled")
        val bgApps = all.filter { it.tier == 3 && it.enabled && listOf("music", "spotify", "deezer", "radio", "maps", "waze", "shizuku", "carplay", "claude", "youtube", "navig", "gps", "carlink", "auto").none { w -> it.pkg.contains(w, true) || it.label.contains(w, true) } }
        val tws = listOf(
            Tw("Limitar processos guardados em segundo plano (máx. 6)", "Menos apps parados ocupando RAM. O mais eficaz para fluidez.", true, {
                ShellAccess.run("device_config put activity_manager max_cached_processes 6")
                ShellAccess.run("settings put global activity_manager_constants max_cached_processes=6")
                prefs.edit().putString("u_proc", oldProc).apply()
            }, {
                if (oldProc.isEmpty() || oldProc == "null") { ShellAccess.run("device_config delete activity_manager max_cached_processes"); ShellAccess.run("settings delete global activity_manager_constants") }
                else ShellAccess.run("device_config put activity_manager max_cached_processes " + oldProc)
            }),
            Tw("Parar buscas de Wi-Fi e Bluetooth escondidas", "Economiza CPU e memória.", true, {
                ShellAccess.run("settings put global wifi_scan_always_enabled 0"); ShellAccess.run("settings put global ble_scan_always_enabled 0")
                prefs.edit().putString("u_wifi", oldWifi).putString("u_ble", oldBle).apply()
            }, {
                ShellAccess.run("settings put global wifi_scan_always_enabled " + (prefs.getString("u_wifi", "1")?.takeIf { it != "null" && it.isNotEmpty() } ?: "1"))
                ShellAccess.run("settings put global ble_scan_always_enabled " + (prefs.getString("u_ble", "1")?.takeIf { it != "null" && it.isNotEmpty() } ?: "1"))
            }),
            Tw("Desligar recomendações de rede e relatórios de erro", "Menos serviços acordando sozinhos.", true, {
                ShellAccess.run("settings put global network_recommendations_enabled 0"); ShellAccess.run("settings put global send_action_app_error 0")
                prefs.edit().putString("u_net", oldNet).apply()
            }, {
                ShellAccess.run("settings put global network_recommendations_enabled " + (prefs.getString("u_net", "1")?.takeIf { it != "null" && it.isNotEmpty() } ?: "1"))
                ShellAccess.run("settings put global send_action_app_error 1")
            }),
            Tw("Compilar os apps para abrirem mais rápido", "Demora alguns minutos em segundo plano. Não precisa desfazer.", true, {
                Thread { ShellAccess.run("cmd package compile -m speed-profile -a") }.start()
            }, { }),
            Tw("Impedir " + bgApps.size + " apps seus de rodarem escondidos", "Só os que não tocam música nem navegam. Pode atrasar notificações desses apps.", false, {
                val ps = bgApps.map { it.pkg }
                for (p in ps) { ShellAccess.run("cmd appops set $p RUN_IN_BACKGROUND ignore"); ShellAccess.run("cmd appops set $p RUN_ANY_IN_BACKGROUND ignore") }
                prefs.edit().putStringSet("u_bg", ps.toSet()).apply()
            }, {
                for (p in prefs.getStringSet("u_bg", emptySet())!!) { ShellAccess.run("cmd appops set $p RUN_IN_BACKGROUND allow"); ShellAccess.run("cmd appops set $p RUN_ANY_IN_BACKGROUND allow") }
            })
        )
        val names = tws.map { it.name + "\n" + it.note }.toTypedArray()
        val checked = tws.map { it.on }.toBooleanArray()
        AlertDialog.Builder(this).setTitle("Otimização profunda")
            .setMultiChoiceItems(names, checked) { _, i, v -> tws[i].on = v }
            .setPositiveButton("Aplicar") { _, _ ->
                info.text = "Aplicando…"
                Thread {
                    val before = ram()
                    val done = ArrayList<Int>()
                    for ((i, t) in tws.withIndex()) if (t.on) { t.apply(); done.add(i) }
                    ShellAccess.run("pm trim-caches 999G"); ShellAccess.run("am kill-all")
                    prefs.edit().putStringSet("deep_on", done.map { it.toString() }.toSet()).apply()
                    Thread.sleep(2500)
                    ui.post { Toast.makeText(this, "Pronto. Antes: " + before + "\nAgora: " + ram(), Toast.LENGTH_LONG).show(); load() }
                }.start()
            }
            .setNeutralButton("Desfazer ajustes") { _, _ ->
                Thread {
                    for (t in tws) t.undo()
                    prefs.edit().remove("deep_on").apply()
                    ui.post { Toast.makeText(this, "Ajustes profundos desfeitos", Toast.LENGTH_LONG).show() }
                }.start()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun toggleAnim() {
        if (!sh()) {
            val fast = prefs.getBoolean("fastanim", false)
            val v = if (fast) 1.0f else 0.5f
            val ok = try { for (k in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")) android.provider.Settings.Global.putFloat(contentResolver, k, v); true } catch (e: Exception) { false }
            if (ok) { prefs.edit().putBoolean("fastanim", !fast).apply(); Toast.makeText(this, if (fast) "Animações normais" else "Animações 2x mais rápidas", Toast.LENGTH_SHORT).show() }
            else { Toast.makeText(this, "O Android bloqueia isso sem ADB. Abrindo Opções do desenvolvedor: ponha as 3 escalas em 0,5x", Toast.LENGTH_LONG).show(); manualGuide() }
            return
        }
        val fast = prefs.getBoolean("fastanim", false)
        val v = if (fast) "1.0" else "0.5"
        Thread {
            for (k in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")) ShellAccess.run("settings put global $k $v")
            prefs.edit().putBoolean("fastanim", !fast).apply()
            ui.post { Toast.makeText(this, if (fast) "Animações normais" else "Animações 2x mais rápidas", Toast.LENGTH_SHORT).show() }
        }.start()
    }
}
