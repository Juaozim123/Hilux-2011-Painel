package com.nobreeng.painelhilux

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.MotionEvent
import android.view.View

/** Fundo: montanhas e lago, desenhados uma vez (leve). */
class BackdropView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val sx = w / 1280f
        val sy = h / 720f

        val far = Path()
        far.moveTo(0f, 360f * sy)
        far.quadTo(180f * sx, 270f * sy, 400f * sx, 340f * sy)
        far.quadTo(600f * sx, 380f * sy, 800f * sx, 320f * sy)
        far.quadTo(1040f * sx, 260f * sy, w, 300f * sy)
        far.lineTo(w, h)
        far.lineTo(0f, h)
        far.close()
        p.color = Color.parseColor("#B5C1DB")
        c.drawPath(far, p)

        val mid = Path()
        mid.moveTo(0f, 420f * sy)
        mid.quadTo(250f * sx, 340f * sy, 520f * sx, 405f * sy)
        mid.quadTo(760f * sx, 450f * sy, 1000f * sx, 385f * sy)
        mid.quadTo(1140f * sx, 360f * sy, w, 395f * sy)
        mid.lineTo(w, h)
        mid.lineTo(0f, h)
        mid.close()
        p.color = Color.parseColor("#9FADCA")
        c.drawPath(mid, p)

        p.shader = LinearGradient(
            0f, 440f * sy, 0f, h,
            Color.parseColor("#CBD5E8"), Color.parseColor("#EAEEF7"),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 440f * sy, w, h, p)
        p.shader = null
    }
}

/** altura (fração de cima para baixo) onde o carro fica no mapa: mais abaixo mostra mais caminho à frente */
const val CAR_Y = 0.68f

/** Cartão do mapa: desenho simples. O toque abre o Google Maps. */
class MapCardView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var carBmp: Bitmap? = null
    var lightsOn = false
        set(v) { field = v; invalidate() }
    var overlay = false
    var gps = false
    var speed = 0f
    var bearing = 0f

    fun update(ok: Boolean, kmh: Float, brg: Float) {
        gps = ok; speed = kmh; bearing = brg
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val sx = width / 680f
        val sy = height / 340f
        if (!overlay) {
        c.drawColor(Color.parseColor("#E9EEF0"))

        p.style = Paint.Style.FILL
        p.color = Color.parseColor("#CFE6D0")
        c.drawRoundRect(40 * sx, 30 * sy, 160 * sx, 100 * sy, 10 * sx, 10 * sx, p)
        c.drawRoundRect(480 * sx, 200 * sy, 630 * sx, 290 * sy, 10 * sx, 10 * sx, p)
        p.color = Color.parseColor("#BCD7F0")
        c.drawRoundRect(330 * sx, 20 * sy, 420 * sx, 70 * sy, 10 * sx, 10 * sx, p)

        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.color = Color.WHITE
        p.strokeWidth = 14 * sx
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawLine(0f, 110 * sy, w, 110 * sy, p)
        c.drawLine(0f, 230 * sy, w, 230 * sy, p)
        c.drawLine(150 * sx, 0f, 150 * sx, h, p)
        c.drawLine(340 * sx, 0f, 340 * sx, h, p)
        c.drawLine(540 * sx, 0f, 540 * sx, h, p)
        p.strokeWidth = 7 * sx
        c.drawLine(0f, 170 * sy, w, 170 * sy, p)
        c.drawLine(240 * sx, 0f, 240 * sx, h, p)
        c.drawLine(440 * sx, 0f, 440 * sx, h, p)

        val route = Path()
        route.moveTo(20 * sx, 300 * sy)
        route.lineTo(20 * sx, 230 * sy)
        route.lineTo(340 * sx, 230 * sy)
        route.lineTo(340 * sx, 170 * sy)
        route.lineTo(440 * sx, 170 * sy)
        route.lineTo(440 * sx, 110 * sy)
        route.lineTo(540 * sx, 110 * sy)
        p.color = Color.parseColor("#2F6FC0")
        p.strokeWidth = 9 * sx
        p.strokeJoin = Paint.Join.ROUND
        c.drawPath(route, p)

        p.style = Paint.Style.FILL
        p.color = Color.parseColor("#332F6FC0")
        c.drawCircle(340 * sx, 170 * sy, 26 * sx, p)
        } else {
            c.save()
            c.translate(0f, height * (CAR_Y - 0.5f))
            p.style = Paint.Style.FILL
            p.color = Color.parseColor("#332F6FC0")
            c.drawCircle(340 * sx, 170 * sy, 26 * sx, p)
        }
        if (lightsOn) {
            val beam = Path()
            beam.moveTo(331 * sx, 146 * sy); beam.lineTo(312 * sx, 66 * sy)
            beam.quadTo(340 * sx, 52 * sy, 368 * sx, 66 * sy); beam.lineTo(349 * sx, 146 * sy); beam.close()
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 146 * sy, 0f, 56 * sy, Color.parseColor("#D9FFE680"), Color.parseColor("#00FFE680"), android.graphics.Shader.TileMode.CLAMP)
            c.drawPath(beam, p)
            p.shader = null
        }
        val car = carBmp ?: try {
            context.assets.open("car_top.webp").use { BitmapFactory.decodeStream(it) }.also { carBmp = it }
        } catch (e: Exception) { null }
        c.save()
        if (gps && speed > 3f) c.rotate(bearing, 340 * sx, 170 * sy)
        if (car != null) {
            val hh = 46 * sy
            val ww = hh * car.width / car.height
            val dst = RectF(340 * sx - ww / 2, 170 * sy - hh / 2, 340 * sx + ww / 2, 170 * sy + hh / 2)
            p.shader = null
            p.color = Color.WHITE
            p.alpha = 255
            c.drawBitmap(car, null, dst, p)
        } else {
            val arrow = Path()
            arrow.moveTo(340 * sx, 154 * sy)
            arrow.lineTo(353 * sx, 180 * sy)
            arrow.lineTo(340 * sx, 174 * sy)
            arrow.lineTo(327 * sx, 180 * sy)
            arrow.close()
            p.color = Color.parseColor("#2F6FC0")
            c.drawPath(arrow, p)
        }
        c.restore()
        if (overlay) c.restore()
        // velocidade / estado do GPS
        if (gps) return
        val label = "GPS sem sinal"
        p.style = Paint.Style.FILL
        p.textSize = 24 * sx
        val tw = p.measureText(label)
        p.color = Color.parseColor("#E6FFFFFF")
        c.drawRoundRect(14 * sx, 300 * sy - 8 * sx, 14 * sx + tw + 28 * sx, 300 * sy + 30 * sx, 18 * sx, 18 * sx, p)
        p.color = Color.parseColor(if (gps) "#1D2733" else "#7A0F14")
        c.drawText(label, 28 * sx, 300 * sy + 20 * sx, p)
    }
}

/** Ícone do botão lateral, desenhado em traço (0 = Wi-Fi, 1 = som, 2 = microfone). state: 0 normal, 1 ok, 2 ocupado, 3 desligado. */
class SideIcon(ctx: Context, private val kind: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var state = 0
        set(v) { field = v; invalidate() }

    override fun onDraw(c: Canvas) {
        val k = width / 92f
        val col = if (state == 3) Color.parseColor("#9AA7BB") else Color.parseColor("#2F6FC0")
        p.style = Paint.Style.STROKE
        p.strokeWidth = 4.6f * k
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = col
        when (kind) {
            0 -> {
                for (r in floatArrayOf(34f, 24f, 14f)) {
                    c.drawArc(RectF((46 - r) * k, (64 - r) * k, (46 + r) * k, (64 + r) * k), -135f, 90f, false, p)
                }
                p.style = Paint.Style.FILL
                c.drawCircle(46 * k, 64 * k, 4f * k, p)
            }
            1 -> {
                val body = Path()
                body.moveTo(22 * k, 38 * k); body.lineTo(32 * k, 38 * k); body.lineTo(46 * k, 26 * k)
                body.lineTo(46 * k, 66 * k); body.lineTo(32 * k, 54 * k); body.lineTo(22 * k, 54 * k); body.close()
                c.drawPath(body, p)
                for (r in floatArrayOf(14f, 24f)) {
                    c.drawArc(RectF((46 - r) * k, (46 - r) * k, (46 + r) * k, (46 + r) * k), -40f, 80f, false, p)
                }
            }
            else -> {
                c.drawRoundRect(RectF(38 * k, 18 * k, 54 * k, 52 * k), 8 * k, 8 * k, p)
                c.drawArc(RectF(28 * k, 34 * k, 64 * k, 70 * k), 0f, 180f, false, p)
                c.drawLine(46 * k, 70 * k, 46 * k, 78 * k, p)
                c.drawLine(38 * k, 78 * k, 54 * k, 78 * k, p)
                if (state == 3) {
                    p.color = Color.parseColor("#C0392B")
                    c.drawLine(26 * k, 22 * k, 66 * k, 74 * k, p)
                }
            }
        }
        if (state == 1 || state == 2) {
            p.style = Paint.Style.FILL
            p.color = Color.parseColor(if (state == 1) "#34A46E" else "#F0B429")
            c.drawCircle(80 * k, 12 * k, 6 * k, p)
        }
    }
}

/**
 * Hilux. Se houver imagens em assets/truck (frame_00.webp, frame_01.webp...),
 * gira ao arrastar o dedo e devagar sozinha. Sem imagens, mostra um desenho simples.
 * Só decodifica o quadro que está na tela (poucos MB de memória).
 */
class TruckView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cache = LruCache<Int, Bitmap>(6)
    private var names: List<String> = emptyList()
    private var angle = 20f
    private var lastX = 0f
    private var lastTouch = 0L
    private val dst = Rect()
    private val handler = Handler(Looper.getMainLooper())

    private val AUTO_GIRAR = false

    // ---- luzes (faróis, milha, lanternas) ----
    var lightsOn = false
        set(v) { field = v; invalidate(); onLightsChanged?.invoke(v) }
    var onLightsChanged: ((Boolean) -> Unit)? = null

    // alertas sobre o desenho: 0 farol apagado, 1 motor quente, 2 pneu baixo, 3 porta aberta
    private val alertOn = BooleanArray(4)
    private val alertNames = arrayOf("Farol", "Motor", "Pneu", "Porta")
    private val alertCols = intArrayOf(Color.parseColor("#E8A317"), Color.parseColor("#D93A3A"), Color.parseColor("#E8A317"), Color.parseColor("#D93A3A"))
    fun setAlert(i: Int, on: Boolean) { if (i in 0..3) { alertOn[i] = on; invalidate() } }
    fun anyAlert(): Boolean = alertOn.any { it }
    private var lamps: org.json.JSONArray? = null
    private var longPress = false
    private var downX = 0f
    private val longRun = Runnable { longPress = true; lightsOn = !lightsOn }

    private val tick = object : Runnable {
        override fun run() {
            if (AUTO_GIRAR && names.isNotEmpty() && System.currentTimeMillis() - lastTouch > 2500) {
                angle = (angle + 3f) % 360f
                invalidate()
            }
            if (anyAlert()) invalidate()
            handler.postDelayed(this, 120)
        }
    }

    init {
        try {
            val list = context.assets.list("truck")
            if (list != null) {
                names = list.filter { it.endsWith(".webp") || it.endsWith(".png") }.sorted()
            }
        } catch (e: Exception) {
            names = emptyList()
        }
        try {
            val s = context.assets.open("lamps.json").bufferedReader().use { it.readText() }
            lamps = org.json.JSONArray(s)
        } catch (e: Exception) {
            lamps = null
        }
    }

    fun hasFrames(): Boolean = names.isNotEmpty()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.post(tick)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (names.isEmpty()) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = e.x
                downX = e.x
                longPress = false
                handler.postDelayed(longRun, 800)
                lastTouch = System.currentTimeMillis()
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (Math.abs(e.x - downX) > 12f) handler.removeCallbacks(longRun)
                angle -= (e.x - lastX) * 0.5f
                angle = ((angle % 360f) + 360f) % 360f
                lastX = e.x
                lastTouch = System.currentTimeMillis()
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longRun)
                lastTouch = System.currentTimeMillis()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    private fun pt(a: org.json.JSONArray, k: Int): FloatArray {
        val p = a.getJSONArray(k)
        return floatArrayOf(p.getDouble(0).toFloat() * width, p.getDouble(1).toFloat() * height, p.getDouble(2).toFloat())
    }

    private fun drawBeams(c: Canvas, fr: org.json.JSONObject) {
        val h = fr.optJSONArray("h") ?: return
        val t = fr.optJSONArray("t") ?: return
        val hv = (h.getJSONArray(0).getDouble(2) + h.getJSONArray(1).getDouble(2)) / 2
        val tv = (t.getJSONArray(0).getDouble(2) + t.getJSONArray(1).getDouble(2)) / 2
        val fx = ((h.getJSONArray(0).getDouble(0) + h.getJSONArray(1).getDouble(0)) / 2 -
            (t.getJSONArray(0).getDouble(0) + t.getJSONArray(1).getDouble(0)) / 2).toFloat() * width
        val dirx = fx / (Math.abs(fx) + 40f)
        val k = width / 740f
        paint.style = Paint.Style.FILL
        for (n in 0 until h.length()) {
            val p = pt(h, n)
            val room = (if (dirx > 0) width - p[0] else p[0]) - 12f
            val len = Math.max(40f, Math.min(380f * k, room * 0.9f))
            val dx = dirx * len
            val dy = ((hv - tv).toFloat() * 45f + 16f) * k * (len / (380f * k))
            val path = Path()
            path.moveTo(p[0], p[1] - 7 * k)
            path.quadTo(p[0] + dx * .6f, p[1] + dy - 30 * k, p[0] + dx * .92f, p[1] + dy - 52 * k)
            path.lineTo(p[0] + dx * .92f, p[1] + dy + 52 * k)
            path.quadTo(p[0] + dx * .6f, p[1] + dy + 30 * k, p[0], p[1] + 7 * k)
            path.close()
            paint.shader = LinearGradient(p[0], p[1], p[0] + dx, p[1] + dy,
                intArrayOf(Color.argb(242, 255, 240, 170), Color.argb(128, 255, 238, 165), Color.argb(36, 255, 236, 160), Color.argb(0, 255, 236, 160)),
                floatArrayOf(0f, .45f, .8f, 1f), Shader.TileMode.CLAMP)
            paint.alpha = (255 * (0.25f + 0.75f * p[2])).toInt()
            c.drawPath(path, paint)
            paint.shader = null
            paint.alpha = 255
        }
        val f = fr.optJSONArray("f") ?: return
        for (n in 0 until f.length()) {
            val p = pt(f, n)
            val len = Math.max(30f, Math.min(200f * k, ((if (dirx > 0) width - p[0] else p[0]) - 12f) * 0.9f))
            val dx = dirx * len
            val dy = 22f * k * (len / (200f * k))
            val path = Path()
            path.moveTo(p[0], p[1] - 5 * k); path.lineTo(p[0] + dx * .92f, p[1] + dy - 38 * k)
            path.lineTo(p[0] + dx * .92f, p[1] + dy + 38 * k); path.lineTo(p[0], p[1] + 5 * k); path.close()
            paint.shader = LinearGradient(p[0], p[1], p[0] + dx, p[1] + dy,
                intArrayOf(Color.argb(204, 255, 250, 215), Color.argb(76, 255, 248, 200), Color.argb(0, 255, 248, 200)),
                floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
            paint.alpha = (255 * (0.25f + 0.75f * p[2])).toInt()
            c.drawPath(path, paint)
            paint.shader = null
            paint.alpha = 255
        }
    }

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, rgb: Int, a: Float) {
        if (a <= 0.02f) return
        paint.style = Paint.Style.FILL
        paint.shader = android.graphics.RadialGradient(x, y, r,
            Color.argb((255 * Math.min(1f, a)).toInt(), Color.red(rgb), Color.green(rgb), Color.blue(rgb)),
            Color.argb(0, Color.red(rgb), Color.green(rgb), Color.blue(rgb)), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, paint)
        paint.shader = null
    }

    private fun drawGlows(c: Canvas, fr: org.json.JSONObject) {
        val k = width / 740f
        fr.optJSONArray("h")?.let { a -> for (n in 0 until a.length()) { val p = pt(a, n); glow(c, p[0], p[1], 52 * k, Color.rgb(255, 248, 215), p[2]) } }
        fr.optJSONArray("f")?.let { a -> for (n in 0 until a.length()) { val p = pt(a, n); glow(c, p[0], p[1], 30 * k, Color.rgb(255, 252, 230), p[2]) } }
        fr.optJSONArray("t")?.let { a -> for (n in 0 until a.length()) { val p = pt(a, n); glow(c, p[0], p[1], 28 * k, Color.rgb(255, 40, 50), 0.85f * p[2]) } }
    }

    private fun drawAlerts(c: Canvas, fr: org.json.JSONObject?) {
        if (fr == null) return
        val h = fr.optJSONArray("h") ?: return
        val t = fr.optJSONArray("t") ?: return
        val hv = (h.getJSONArray(0).getDouble(2) + h.getJSONArray(1).getDouble(2)) / 2
        val hmx = ((h.getJSONArray(0).getDouble(0) + h.getJSONArray(1).getDouble(0)) / 2).toFloat() * width
        val hmy = ((h.getJSONArray(0).getDouble(1) + h.getJSONArray(1).getDouble(1)) / 2).toFloat() * height
        val tmx = ((t.getJSONArray(0).getDouble(0) + t.getJSONArray(1).getDouble(0)) / 2).toFloat() * width
        val tmy = ((t.getJSONArray(0).getDouble(1) + t.getJSONArray(1).getDouble(1)) / 2).toFloat() * height
        val k = width / 740f
        val ph = (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 260.0)).toFloat()
        fun at(f: Float, dy: Float) = floatArrayOf(hmx + (tmx - hmx) * f, hmy + (tmy - hmy) * f + dy * height)
        val pos = arrayOf(
            run { val l = pt(h, if (hv > 0.5) 0 else 1); floatArrayOf(l[0], l[1] - 40 * k) },
            at(0.2f, -0.12f),
            at(0.78f, 0.27f),
            at(1.0f, -0.1f)
        )
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        for (n in 0..3) {
            if (!alertOn[n]) continue
            val x = pos[n][0]
            val y = pos[n][1]
            paint.color = alertCols[n]
            paint.alpha = (255 * (0.35f + 0.65f * ph)).toInt()
            c.drawCircle(x, y, (25 + 4 * ph) * k, paint)
            paint.alpha = 255
            paint.color = Color.WHITE
            c.drawCircle(x, y, 21 * k, paint)
            paint.color = alertCols[n]
            paint.textSize = 28 * k
            paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
            c.drawText("!", x, y + 10 * k, paint)
            paint.textSize = 15 * k
            val tw = paint.measureText(alertNames[n])
            paint.color = Color.parseColor("#E61D2733")
            c.drawRoundRect(x - tw / 2 - 8 * k, y + 28 * k, x + tw / 2 + 8 * k, y + 50 * k, 10 * k, 10 * k, paint)
            paint.color = Color.WHITE
            c.drawText(alertNames[n], x, y + 44 * k, paint)
            paint.typeface = android.graphics.Typeface.DEFAULT
        }
        paint.textAlign = Paint.Align.LEFT
    }

    private fun frame(i: Int): Bitmap? {
        val cached = cache.get(i)
        if (cached != null) return cached
        return try {
            val bmp = context.assets.open("truck/" + names[i]).use { BitmapFactory.decodeStream(it) }
            if (bmp != null) cache.put(i, bmp)
            bmp
        } catch (e: Exception) {
            null
        }
    }

    override fun onDraw(c: Canvas) {
        if (names.isNotEmpty()) {
            var i = ((angle / 360f) * names.size).toInt()
            if (i < 0) i = 0
            if (i > names.size - 1) i = names.size - 1
            val bmp = frame(i)
            if (bmp != null) {
                dst.set(0, 0, width, height)
                val fr = if (lightsOn) lamps?.optJSONObject(i) else null
                if (fr != null) drawBeams(c, fr)
                c.drawBitmap(bmp, null, dst, paint)
                if (fr != null) drawGlows(c, fr)
                if (anyAlert()) drawAlerts(c, lamps?.optJSONObject(i))
                return
            }
        }
        drawPlaceholder(c)
    }

    private fun drawPlaceholder(c: Canvas) {
        val sc = minOf(width / 900f, height / 400f)
        c.save()
        c.translate((width - 900 * sc) / 2f, (height - 400 * sc) / 2f)
        c.scale(sc, sc)
        paint.style = Paint.Style.FILL

        paint.color = Color.parseColor("#33000000")
        c.drawOval(RectF(120f, 300f, 780f, 348f), paint)

        val body = Path()
        body.moveTo(150f, 285f)
        body.lineTo(150f, 210f)
        body.lineTo(360f, 210f)
        body.lineTo(365f, 195f)
        body.lineTo(385f, 120f)
        body.lineTo(520f, 118f)
        body.lineTo(610f, 200f)
        body.lineTo(730f, 215f)
        body.lineTo(760f, 245f)
        body.lineTo(760f, 285f)
        body.close()
        paint.color = Color.parseColor("#0A0A0C")
        c.drawPath(body, paint)

        val glass = Path()
        glass.moveTo(398f, 195f)
        glass.lineTo(405f, 135f)
        glass.lineTo(512f, 133f)
        glass.lineTo(585f, 195f)
        glass.close()
        paint.color = Color.parseColor("#2A3A4E")
        c.drawPath(glass, paint)

        for (x in floatArrayOf(255f, 645f)) {
            paint.color = Color.parseColor("#0C0C0D")
            c.drawCircle(x, 292f, 50f, paint)
            paint.color = Color.parseColor("#8D949C")
            c.drawCircle(x, 292f, 28f, paint)
            paint.color = Color.parseColor("#050506")
            c.drawCircle(x, 292f, 10f, paint)
        }
        paint.color = Color.parseColor("#DFF1FF")
        c.drawRect(748f, 222f, 762f, 240f, paint)
        paint.color = Color.parseColor("#C4161C")
        c.drawRect(148f, 232f, 156f, 256f, paint)
        c.restore()
    }
}

/** Ícones de linha da lista de categorias dos ajustes (estilo DuDu). */
class RailIcon(ctx: Context, var kind: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var tint: Int = Color.parseColor("#3B4658")
        set(v) { field = v; invalidate() }

    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.7f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = tint
        c.save()
        c.scale(width / 24f, height / 24f)
        val path = Path()
        when (kind) {
            0 -> { path.moveTo(15f, 5f); path.lineTo(8f, 12f); path.lineTo(15f, 19f); c.drawPath(path, p) }
            1 -> {
                // engrenagem: 8 dentes (raio 9.4 / vale 7) e furo central
                val n = 8
                for (i in 0 until n) {
                    val a0 = Math.PI * 2 * i / n
                    val st = Math.PI * 2 / n
                    val pts = doubleArrayOf(-0.17, -0.10, 0.10, 0.17)
                    val rs = floatArrayOf(7f, 9.4f, 9.4f, 7f)
                    for (j in 0 until 4) {
                        val a = a0 + st * (0.5 + pts[j] * 2.0 * 0.5 * 1.0 + 0.0)
                        val x = 12f + rs[j] * Math.cos(a).toFloat()
                        val y = 12f + rs[j] * Math.sin(a).toFloat()
                        if (i == 0 && j == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                }
                path.close()
                c.drawPath(path, p)
                c.drawCircle(12f, 12f, 3.2f, p)
            }
            2 -> {
                path.moveTo(3.5f, 11f); path.lineTo(12f, 4f); path.lineTo(20.5f, 11f)
                path.moveTo(6f, 9.5f); path.lineTo(6f, 19.5f); path.lineTo(18f, 19.5f); path.lineTo(18f, 9.5f)
                c.drawPath(path, p)
            }
            3 -> {
                path.moveTo(4f, 14f); path.lineTo(6f, 8.5f); path.lineTo(18f, 8.5f); path.lineTo(20f, 14f)
                path.moveTo(3.5f, 14f); path.lineTo(20.5f, 14f); path.lineTo(20.5f, 18f); path.lineTo(3.5f, 18f); path.close()
                c.drawPath(path, p)
                c.drawCircle(7.5f, 16f, 0.9f, p); c.drawCircle(16.5f, 16f, 0.9f, p)
            }
            4 -> {
                path.moveTo(4.5f, 9.5f); path.lineTo(8f, 9.5f); path.lineTo(12.5f, 5.5f); path.lineTo(12.5f, 18.5f)
                path.lineTo(8f, 14.5f); path.lineTo(4.5f, 14.5f); path.close()
                c.drawPath(path, p)
                val r = RectF(8f, 8f, 18f, 16f)
                c.drawArc(r, -50f, 100f, false, p)
            }
            5 -> {
                c.drawArc(RectF(2.5f, 5f, 21.5f, 24f), 225f, 90f, false, p)
                c.drawArc(RectF(6f, 8.5f, 18f, 20.5f), 225f, 90f, false, p)
                c.drawArc(RectF(9f, 12f, 15f, 18f), 225f, 90f, false, p)
                p.style = Paint.Style.FILL
                c.drawCircle(12f, 18.5f, 1.1f, p)
            }
            6 -> {
                c.drawRoundRect(RectF(4f, 6f, 20f, 18f), 3f, 3f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(8.5f, 12f, 1f, p); c.drawCircle(12f, 12f, 1f, p); c.drawCircle(15.5f, 12f, 1f, p)
            }
            8 -> { path.moveTo(5f, 9f); path.lineTo(12f, 16f); path.lineTo(19f, 9f); c.drawPath(path, p) }
            9 -> {
                path.moveTo(7f, 7.5f); path.lineTo(17f, 16.5f); path.lineTo(12f, 21f); path.lineTo(12f, 3f)
                path.lineTo(17f, 7.5f); path.lineTo(7f, 16.5f)
                c.drawPath(path, p)
            }
            10 -> {
                path.moveTo(4f, 11f); path.lineTo(12f, 4.5f); path.lineTo(20f, 11f)
                path.moveTo(6f, 9.5f); path.lineTo(6f, 20f); path.lineTo(18f, 20f); path.lineTo(18f, 9.5f)
                path.moveTo(10f, 20f); path.lineTo(10f, 15f); path.lineTo(14f, 15f); path.lineTo(14f, 20f)
                c.drawPath(path, p)
            }
            11 -> { path.moveTo(8f, 5.5f); path.lineTo(18.5f, 12f); path.lineTo(8f, 18.5f); path.close(); c.drawPath(path, p) }
            12 -> {
                c.drawCircle(8f, 8f, 2.6f, p); c.drawCircle(16f, 8f, 2.6f, p)
                c.drawCircle(8f, 16f, 2.6f, p); c.drawCircle(16f, 16f, 2.6f, p)
            }
            13 -> { c.drawLine(12f, 5f, 12f, 19f, p); c.drawLine(5f, 12f, 19f, 12f, p) }
            14 -> { c.drawLine(9f, 6f, 9f, 18f, p); c.drawLine(15f, 6f, 15f, 18f, p) }
            15 -> { path.moveTo(5f, 15f); path.lineTo(12f, 8f); path.lineTo(19f, 15f); c.drawPath(path, p) }
            16 -> {
                path.moveTo(5f, 10f); path.lineTo(5f, 14f); path.lineTo(8.5f, 14f); path.lineTo(13f, 18f)
                path.lineTo(13f, 6f); path.lineTo(8.5f, 10f); path.close()
                c.drawPath(path, p)
            }
            19 -> {
                val a1 = Path(); a1.addCircle(12f, 12f, 8f, Path.Direction.CW)
                val b1 = Path(); b1.addCircle(16.5f, 8.5f, 7f, Path.Direction.CW)
                a1.op(b1, Path.Op.DIFFERENCE)
                c.drawPath(a1, p)
            }
            else -> {
                c.drawCircle(12f, 12f, 8.5f, p)
                c.drawLine(12f, 11f, 12f, 16f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(12f, 8f, 1.1f, p)
            }
        }
        c.restore()
    }
}

/** Chave liga/desliga igual à do DuDu. */
class ToggleView(ctx: Context, var on: Boolean) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.FILL
        p.color = if (on) Color.parseColor("#5F86C4") else Color.parseColor("#E4E8EF")
        c.drawRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, p)
        p.color = Color.WHITE
        val r = h / 2 - h * 0.1f
        val cx = if (on) w - h / 2 else h / 2
        c.drawCircle(cx, h / 2, r, p)
    }
}

/** Ícones do mapa (rota, expandir, recolher, voz, abrir fora), desenhados centrados numa grade 24x24. */
class MapIcon(ctx: Context, var kind: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var tint: Int = Color.parseColor("#2A3544")
        set(v) { field = v; invalidate() }

    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = tint
        c.save(); c.scale(width / 24f, height / 24f)
        val q = Path()
        when (kind) {
            0 -> { // rota: ponto de saída, curva em S e ponto de chegada
                c.drawCircle(5.5f, 18.5f, 2f, p); c.drawCircle(18.5f, 5.5f, 2f, p)
                q.moveTo(7.5f, 18.5f); q.lineTo(15f, 18.5f)
                q.arcTo(RectF(11.5f, 11.5f, 18.5f, 18.5f), 90f, -180f)
                q.lineTo(9f, 11.5f)
                q.arcTo(RectF(5.5f, 4.5f, 12.5f, 11.5f), 90f, 180f)
                q.lineTo(14.5f, 4.5f)
                c.drawPath(q, p)
            }
            1 -> { q.moveTo(4f, 9f); q.lineTo(4f, 4f); q.lineTo(9f, 4f); q.moveTo(15f, 4f); q.lineTo(20f, 4f); q.lineTo(20f, 9f)
                q.moveTo(20f, 15f); q.lineTo(20f, 20f); q.lineTo(15f, 20f); q.moveTo(9f, 20f); q.lineTo(4f, 20f); q.lineTo(4f, 15f); c.drawPath(q, p) }
            2 -> { q.moveTo(4f, 9f); q.lineTo(9f, 9f); q.lineTo(9f, 4f); q.moveTo(15f, 4f); q.lineTo(15f, 9f); q.lineTo(20f, 9f)
                q.moveTo(20f, 15f); q.lineTo(15f, 15f); q.lineTo(15f, 20f); q.moveTo(9f, 20f); q.lineTo(9f, 15f); q.lineTo(4f, 15f); c.drawPath(q, p) }
            3 -> {
                q.moveTo(4f, 9.5f); q.lineTo(7.5f, 9.5f); q.lineTo(12f, 5.5f); q.lineTo(12f, 18.5f); q.lineTo(7.5f, 14.5f); q.lineTo(4f, 14.5f); q.close(); c.drawPath(q, p)
                c.drawArc(RectF(8.85f, 8f, 16.85f, 16f), -48.6f, 97.2f, false, p)
                c.drawArc(RectF(5.4f, 4.5f, 20.4f, 19.5f), -47.2f, 94.4f, false, p)
            }
            5 -> drawNote(c, p)
            6 -> drawRadio(c, p)
            4 -> { // abrir no app de mapas: seta saindo de uma caixa
                q.moveTo(14f, 4f); q.lineTo(20f, 4f); q.lineTo(20f, 10f); q.moveTo(20f, 4f); q.lineTo(11f, 13f)
                q.moveTo(10f, 6f); q.lineTo(5f, 6f); q.lineTo(5f, 19f); q.lineTo(18f, 19f); q.lineTo(18f, 14f); c.drawPath(q, p)
            }
        }
        c.restore()
    }
}


/** Quadradinho da música quando não há capa: degradê suave com uma nota musical no mesmo traço dos outros ícones. */
/** Nota musical na grade 24x24 (traço já configurado no Paint). */
fun drawNote(c: Canvas, p: Paint) {
    val q = Path(); q.moveTo(9.2f, 17.5f); q.lineTo(9.2f, 6.5f); q.lineTo(19.2f, 4.2f); q.lineTo(19.2f, 15.5f)
    c.drawPath(q, p); c.drawCircle(6.8f, 17.5f, 2.4f, p); c.drawCircle(16.8f, 15.5f, 2.4f, p)
    val w = p.strokeWidth; p.strokeWidth = w * 0.88f; c.drawLine(9.2f, 10.2f, 19.2f, 7.9f, p); p.strokeWidth = w
}

/** Rádio na grade 24x24: caixa, antena, mostrador e dois filetes. */
fun drawRadio(c: Canvas, p: Paint) {
    c.drawRoundRect(RectF(3f, 8.5f, 21f, 20f), 3.2f, 3.2f, p)
    val q = Path(); q.moveTo(7.5f, 8.5f); q.lineTo(17f, 4f)
    q.moveTo(6.8f, 12.8f); q.lineTo(11.2f, 12.8f); q.moveTo(6.8f, 16f); q.lineTo(11.2f, 16f)
    c.drawPath(q, p); c.drawCircle(16f, 14.4f, 1.9f, p)
}

/** Quadradinho do rádio no cartão de música: mesmo desenho da nota, em tom quente e discreto. */
class RadioArt : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val b = bounds
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), Color.parseColor("#FFF6E8"), Color.parseColor("#F7DFB8"), Shader.TileMode.CLAMP)
        c.drawRect(b, p); p.shader = null
        val sz = Math.min(b.width(), b.height()) * 0.5f
        c.save(); c.translate(b.exactCenterX() - sz / 2f, b.exactCenterY() - sz / 2f); c.scale(sz / 24f, sz / 24f)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.7f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = Color.parseColor("#D98314")
        drawRadio(c, p)
        c.restore()
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}

class NoteArt : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val b = bounds
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), Color.parseColor("#EAF0FA"), Color.parseColor("#C9D8EF"), Shader.TileMode.CLAMP)
        c.drawRect(b, p); p.shader = null
        val sz = Math.min(b.width(), b.height()) * 0.46f
        c.save(); c.translate(b.exactCenterX() - sz / 2f, b.exactCenterY() - sz / 2f); c.scale(sz / 24f, sz / 24f)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.7f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = Color.parseColor("#2F6FC0")
        drawNote(c, p)
        c.restore()
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}


/** Lupa com batimento na grade 24x24 (ícone do Diagnóstico). */
fun drawDiag(c: Canvas, p: Paint) {
    c.drawCircle(10f, 10f, 6.4f, p)
    c.drawLine(14.8f, 14.8f, 20.5f, 20.5f, p)
    val q = Path(); q.moveTo(6.2f, 10.2f); q.lineTo(8.5f, 10.2f); q.lineTo(9.7f, 7.4f); q.lineTo(11.3f, 12.8f); q.lineTo(12.5f, 10.2f); q.lineTo(14f, 10.2f)
    c.drawPath(q, p)
}


/** Três controles deslizantes na grade 24x24 (ícone do Otimizar). */
fun drawOtim(c: Canvas, p: Paint) {
    c.drawLine(4f, 7f, 20f, 7f, p); c.drawLine(4f, 12f, 20f, 12f, p); c.drawLine(4f, 17f, 20f, 17f, p)
    val f = p.style; p.style = Paint.Style.FILL
    c.drawCircle(9f, 7f, 2.2f, p); c.drawCircle(15f, 12f, 2.2f, p); c.drawCircle(8f, 17f, 2.2f, p)
    p.style = f
}


/** Medidor com ponteiro e chave na grade 24x24 (ícone das Ferramentas). */
private fun hubPath(a: FloatArray, close: Boolean): android.graphics.Path {
    val pa = android.graphics.Path(); pa.moveTo(a[0], a[1])
    var i = 2; while (i < a.size) { pa.lineTo(a[i], a[i + 1]); i += 2 }
    if (close) pa.close(); return pa
}

fun drawHub(c: Canvas, p: Paint) {
    // chave de boca + chave de fenda cruzadas, preenchidas (como os ícones do Google)
    val st = p.style; val sh0 = p.shader; val base = p.color
    p.style = Paint.Style.FILL
    p.shader = LinearGradient(0f, 2f, 24f, 22f, Color.argb(255, Math.min(255, Color.red(base) + 70), Math.min(255, Color.green(base) + 70), Math.min(255, Color.blue(base) + 60)), base, Shader.TileMode.CLAMP)
    val wr = hubPath(floatArrayOf(21.73f, 5.96f, 21.84f, 6.30f, 21.92f, 6.64f, 21.97f, 6.99f, 22.00f, 7.35f, 22.00f, 7.70f, 21.97f, 8.06f, 21.91f, 8.41f, 21.82f, 8.75f, 21.71f, 9.09f, 21.57f, 9.41f, 21.41f, 9.73f, 21.22f, 10.03f, 21.01f, 10.31f, 20.78f, 10.58f, 20.53f, 10.83f, 20.25f, 11.06f, 19.96f, 11.26f, 19.66f, 11.45f, 19.34f, 11.61f, 19.01f, 11.74f, 18.68f, 11.84f, 18.33f, 11.92f, 17.98f, 11.97f, 17.62f, 12.00f, 17.27f, 11.99f, 16.92f, 11.96f, 16.57f, 11.90f, 16.22f, 11.81f, 15.89f, 11.70f, 15.56f, 11.56f, 8.24f, 18.88f, 7.93f, 19.12f, 7.56f, 19.27f, 7.18f, 19.32f, 6.79f, 19.27f, 6.43f, 19.12f, 6.12f, 18.88f, 5.88f, 18.57f, 5.73f, 18.21f, 5.68f, 17.82f, 5.73f, 17.44f, 5.88f, 17.07f, 6.12f, 16.76f, 13.44f, 9.44f, 13.30f, 9.11f, 13.19f, 8.78f, 13.10f, 8.43f, 13.04f, 8.08f, 13.01f, 7.73f, 13.00f, 7.38f, 13.03f, 7.02f, 13.08f, 6.67f, 13.16f, 6.32f, 13.26f, 5.99f, 13.39f, 5.66f, 13.55f, 5.34f, 13.74f, 5.04f, 13.94f, 4.75f, 14.17f, 4.47f, 14.42f, 4.22f, 14.69f, 3.99f, 14.97f, 3.78f, 15.27f, 3.59f, 15.59f, 3.43f, 15.91f, 3.29f, 16.25f, 3.18f, 16.59f, 3.09f, 16.94f, 3.03f, 17.30f, 3.00f, 17.65f, 3.00f, 18.01f, 3.03f, 18.36f, 3.08f, 18.70f, 3.16f, 19.04f, 3.27f, 17.34f, 4.97f, 17.04f, 5.36f, 16.85f, 5.82f, 16.79f, 6.31f, 16.85f, 6.80f, 17.04f, 7.26f, 17.34f, 7.66f, 17.74f, 7.96f, 18.20f, 8.15f, 18.69f, 8.21f, 19.18f, 8.15f, 19.64f, 7.96f, 20.03f, 7.66f), true); wr.fillType = Path.FillType.EVEN_ODD
    wr.addCircle(7.18f, 17.82f, 0.65f, Path.Direction.CW)
    c.save()
    if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutPath(hubPath(floatArrayOf(10.92f, 8.80f, 20.82f, 18.70f, 18.70f, 20.82f, 8.80f, 10.92f), true))
    c.drawPath(wr, p)
    c.restore()
    c.drawPath(hubPath(floatArrayOf(4.48f, 3.92f, 4.70f, 3.73f, 4.94f, 3.59f, 5.20f, 3.48f, 5.47f, 3.41f, 5.76f, 3.39f, 6.04f, 3.41f, 6.31f, 3.48f, 6.57f, 3.59f, 6.81f, 3.73f, 7.03f, 3.92f, 9.15f, 6.04f, 9.33f, 6.25f, 9.48f, 6.49f, 9.59f, 6.76f, 9.65f, 7.03f, 9.68f, 7.31f, 9.65f, 7.59f, 9.59f, 7.87f, 9.48f, 8.13f, 9.33f, 8.37f, 9.15f, 8.58f, 8.58f, 9.15f, 8.37f, 9.33f, 8.13f, 9.48f, 7.87f, 9.59f, 7.59f, 9.65f, 7.31f, 9.68f, 7.03f, 9.65f, 6.76f, 9.59f, 6.49f, 9.48f, 6.25f, 9.33f, 6.04f, 9.15f, 3.92f, 7.03f, 3.73f, 6.81f, 3.59f, 6.57f, 3.48f, 6.31f, 3.41f, 6.04f, 3.39f, 5.76f, 3.41f, 5.47f, 3.48f, 5.20f, 3.59f, 4.94f, 3.73f, 4.70f, 3.92f, 4.48f), true), p)
    c.drawPath(hubPath(floatArrayOf(10.10f, 8.20f, 11.02f, 9.11f, 9.11f, 11.02f, 8.20f, 10.10f), true), p)
    c.drawPath(hubPath(floatArrayOf(10.60f, 9.54f, 19.16f, 18.09f, 19.35f, 18.43f, 19.35f, 18.82f, 19.16f, 19.16f, 18.82f, 19.35f, 18.43f, 19.35f, 18.09f, 19.16f, 9.54f, 10.60f), true), p)
    p.shader = sh0; p.style = st
}

/** Rádio preenchido para a barra de atalhos: corpo cheio, grade e alto-falante vazados. */
fun drawRadioFilled(c: Canvas, p: Paint) {
    val st = p.style; val sh0 = p.shader; val base = p.color
    p.style = Paint.Style.FILL
    p.shader = LinearGradient(0f, 3f, 0f, 22f, Color.argb(255, Math.min(255, Color.red(base) + 60), Math.min(255, Color.green(base) + 60), Math.min(255, Color.blue(base) + 50)), base, Shader.TileMode.CLAMP)
    val b = Path(); b.fillType = Path.FillType.EVEN_ODD
    b.addRoundRect(RectF(2f, 8f, 22f, 21.4f), 3.6f, 3.6f, Path.Direction.CW)
    b.addRoundRect(RectF(5f, 11.9f, 11.8f, 13.7f), 0.9f, 0.9f, Path.Direction.CW)
    b.addRoundRect(RectF(5f, 15.5f, 11.8f, 17.3f), 0.9f, 0.9f, Path.Direction.CW)
    b.addCircle(16.6f, 14.8f, 3.5f, Path.Direction.CW)
    c.drawPath(b, p)
    c.drawCircle(16.6f, 14.8f, 1.7f, p)
    p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f; p.strokeCap = Paint.Cap.ROUND
    c.drawLine(15.4f, 7.6f, 20.2f, 2.6f, p)
    p.shader = sh0; p.style = st
}


/** Z-Link para a barra de atalhos: carro de frente (estilo Material) com ondas de conexão no topo. */
fun drawZlink(c: Canvas, p: Paint) {
    val st = p.style; val sh0 = p.shader; val base = p.color; val sw = p.strokeWidth; val cap = p.strokeCap
    p.style = Paint.Style.FILL
    p.shader = LinearGradient(0f, 2f, 0f, 22f, Color.argb(255, Math.min(255, Color.red(base) + 60), Math.min(255, Color.green(base) + 60), Math.min(255, Color.blue(base) + 50)), base, Shader.TileMode.CLAMP)
    val car = Path(); car.fillType = Path.FillType.EVEN_ODD
    val parts = arrayOf(floatArrayOf(17.81f, 8.41f, 17.81f, 8.41f, 17.75f, 8.26f, 17.68f, 8.13f, 17.59f, 8.01f, 17.48f, 7.90f, 17.36f, 7.80f, 17.23f, 7.72f, 17.09f, 7.65f, 16.94f, 7.60f, 16.78f, 7.57f, 16.62f, 7.56f, 7.38f, 7.56f, 7.22f, 7.57f, 7.06f, 7.60f, 6.91f, 7.65f, 6.77f, 7.72f, 6.64f, 7.80f, 6.52f, 7.90f, 6.42f, 8.01f, 6.33f, 8.13f, 6.25f, 8.26f, 6.19f, 8.41f, 4.44f, 13.44f, 4.44f, 20.16f, 4.45f, 20.30f, 4.48f, 20.42f, 4.53f, 20.55f, 4.60f, 20.66f, 4.69f, 20.75f, 4.78f, 20.84f, 4.89f, 20.91f, 5.02f, 20.96f, 5.14f, 20.99f, 5.28f, 21.00f, 6.12f, 21.00f, 6.26f, 20.99f, 6.38f, 20.96f, 6.51f, 20.91f, 6.62f, 20.84f, 6.71f, 20.75f, 6.80f, 20.66f, 6.87f, 20.55f, 6.92f, 20.42f, 6.95f, 20.30f, 6.96f, 20.16f, 6.96f, 19.32f, 17.04f, 19.32f, 17.04f, 20.16f, 17.05f, 20.30f, 17.08f, 20.42f, 17.13f, 20.55f, 17.20f, 20.66f, 17.29f, 20.75f, 17.38f, 20.84f, 17.49f, 20.91f, 17.62f, 20.96f, 17.74f, 20.99f, 17.88f, 21.00f, 18.72f, 21.00f, 18.86f, 20.99f, 18.98f, 20.96f, 19.11f, 20.91f, 19.22f, 20.84f, 19.31f, 20.75f, 19.40f, 20.66f, 19.47f, 20.55f, 19.52f, 20.42f, 19.55f, 20.30f, 19.56f, 20.16f, 19.56f, 13.44f, 17.81f, 8.41f, 17.81f, 8.41f),
        floatArrayOf(7.38f, 16.80f, 7.38f, 16.80f, 7.18f, 16.78f, 6.98f, 16.74f, 6.80f, 16.66f, 6.64f, 16.56f, 6.49f, 16.43f, 6.36f, 16.28f, 6.26f, 16.12f, 6.18f, 15.94f, 6.14f, 15.74f, 6.12f, 15.54f, 6.14f, 15.34f, 6.18f, 15.14f, 6.26f, 14.96f, 6.36f, 14.80f, 6.49f, 14.65f, 6.64f, 14.52f, 6.80f, 14.42f, 6.98f, 14.34f, 7.18f, 14.30f, 7.38f, 14.28f, 7.58f, 14.30f, 7.78f, 14.34f, 7.96f, 14.42f, 8.12f, 14.52f, 8.27f, 14.65f, 8.40f, 14.80f, 8.50f, 14.96f, 8.58f, 15.14f, 8.62f, 15.34f, 8.64f, 15.54f, 8.62f, 15.74f, 8.58f, 15.94f, 8.50f, 16.12f, 8.40f, 16.28f, 8.27f, 16.43f, 8.12f, 16.56f, 7.96f, 16.66f, 7.78f, 16.74f, 7.58f, 16.78f, 7.38f, 16.80f, 7.38f, 16.80f),
        floatArrayOf(16.62f, 16.80f, 16.62f, 16.80f, 16.42f, 16.78f, 16.22f, 16.74f, 16.04f, 16.66f, 15.88f, 16.56f, 15.73f, 16.43f, 15.60f, 16.28f, 15.50f, 16.12f, 15.42f, 15.94f, 15.38f, 15.74f, 15.36f, 15.54f, 15.38f, 15.34f, 15.42f, 15.14f, 15.50f, 14.96f, 15.60f, 14.80f, 15.73f, 14.65f, 15.88f, 14.52f, 16.04f, 14.42f, 16.22f, 14.34f, 16.42f, 14.30f, 16.62f, 14.28f, 16.82f, 14.30f, 17.02f, 14.34f, 17.20f, 14.42f, 17.36f, 14.52f, 17.51f, 14.65f, 17.64f, 14.80f, 17.74f, 14.96f, 17.82f, 15.14f, 17.86f, 15.34f, 17.88f, 15.54f, 17.86f, 15.74f, 17.82f, 15.94f, 17.74f, 16.12f, 17.64f, 16.28f, 17.51f, 16.43f, 17.36f, 16.56f, 17.20f, 16.66f, 17.02f, 16.74f, 16.82f, 16.78f, 16.62f, 16.80f, 16.62f, 16.80f),
        floatArrayOf(6.12f, 12.60f, 6.12f, 12.60f, 7.38f, 8.82f, 16.62f, 8.82f, 17.88f, 12.60f, 6.12f, 12.60f, 6.12f, 12.60f))
    for (a in parts) car.addPath(hubPath(a, true))
    c.drawPath(car, p)
    p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f; p.strokeCap = Paint.Cap.ROUND
    c.drawArc(RectF(12f - 2.3f, 6.4f - 2.3f, 12f + 2.3f, 6.4f + 2.3f), -140f, 100f, false, p)
    c.drawArc(RectF(12f - 4.2f, 6.4f - 4.2f, 12f + 4.2f, 6.4f + 4.2f), -140f, 100f, false, p)
    p.shader = sh0; p.style = st; p.strokeWidth = sw; p.strokeCap = cap
}
