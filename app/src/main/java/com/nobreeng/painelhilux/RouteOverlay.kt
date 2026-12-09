package com.nobreeng.painelhilux

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Point
import android.graphics.Shader
import android.location.Location
import android.os.SystemClock
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Rota no estilo da prévia: brilho + contorno + linha em degradê azul + pontinhos brancos correndo
 * na direção do destino, desenho que "entra" em 0,7 s, pino vermelho no destino, e o trecho já
 * percorrido some conforme o carro anda.
 */
class RouteOverlay(
    private val pts: List<DoubleArray>,
    private val segs: List<Seg>,
    private val me: () -> Location?,
    private val dp: Float
) : Overlay() {
    companion object { @Volatile var paused = false }
    private val t0 = SystemClock.uptimeMillis()
    private var idx = 0
    private var cLat = pts[0][0]
    private var cLon = pts[0][1]
    private var lastLat = 0.0
    private var lastLon = 0.0
    private var lastFull = 0L
    /** distância (m) do carro até a rota; passa de ~70 quando ele sai do caminho */
    @Volatile var offM = 0.0

    private fun p(w: Float, col: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = w * dp; color = col
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val glow = p(18f, Color.argb(60, 59, 130, 240))
    private val casing = p(12f, Color.argb(90, 31, 86, 163))
    private val main = p(9f, Color.parseColor("#2F6FC0"))
    private val traf = p(9f, Color.RED)
    private val flow = p(3f, Color.argb(190, 255, 255, 255))
    private val pinFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5484D") }
    private val pinLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f * dp }
    private val pinDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val path = Path()
    private val part = Path()
    private val pt = Point()

    private var rl = 0f; private var rt = 0f; private var rr = 0f; private var rb = 0f
    private var has = false; private var ox = 0f; private var oy = 0f
    private val cl = FloatArray(4)

    /** Liang-Barsky: recorta o segmento na janela; devolve false se ficou todo de fora. */
    private fun clip(ax: Float, ay: Float, bx: Float, by: Float): Boolean {
        var t0 = 0f; var t1 = 1f
        val dx = bx - ax; val dy = by - ay
        val pp = floatArrayOf(-dx, dx, -dy, dy)
        val qq = floatArrayOf(ax - rl, rr - ax, ay - rt, rb - ay)
        for (n in 0..3) {
            if (pp[n] == 0f) { if (qq[n] < 0f) return false }
            else {
                val t = qq[n] / pp[n]
                if (pp[n] < 0f) { if (t > t1) return false; if (t > t0) t0 = t }
                else { if (t < t0) return false; if (t < t1) t1 = t }
            }
        }
        cl[0] = ax + t0 * dx; cl[1] = ay + t0 * dy; cl[2] = ax + t1 * dx; cl[3] = ay + t1 * dy
        return true
    }

    private fun feed(p: Path, ax: Float, ay: Float, bx: Float, by: Float) {
        if (!clip(ax, ay, bx, by)) { has = false; return }
        if (!has || Math.abs(cl[0] - ox) > 0.5f || Math.abs(cl[1] - oy) > 0.5f) p.moveTo(cl[0], cl[1])
        p.lineTo(cl[2], cl[3]); ox = cl[2]; oy = cl[3]; has = true
    }

    private fun d2(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val kx = 111320.0 * cos(Math.toRadians(aLat))
        val dx = (aLon - bLon) * kx
        val dy = (aLat - bLat) * 110540.0
        return dx * dx + dy * dy
    }

    // acha o ponto da rota mais perto do carro
    private fun locate(l: Location) {
        if (l.latitude == lastLat && l.longitude == lastLon) return
        lastLat = l.latitude; lastLon = l.longitude
        val now = SystemClock.uptimeMillis()
        var from = max(0, idx - 3)
        var to = min(pts.size - 2, idx + 60)
        var best = -1
        var bd = Double.MAX_VALUE
        fun scan(a: Int, b: Int) {
            for (i in a..b) {
                val d = d2(l.latitude, l.longitude, pts[i][0], pts[i][1])
                if (d < bd) { bd = d; best = i }
            }
        }
        if (to >= from) scan(from, to)
        if ((best < 0 || bd > 80.0 * 80.0) && now - lastFull > 1500) { lastFull = now; scan(0, pts.size - 2) }
        if (best < 0) return
        // projeta o carro no trecho best -> best+1
        val a = pts[best]; val b = pts.getOrElse(best + 1) { a }
        val kx = 111320.0 * cos(Math.toRadians(a[0]))
        val vx = (b[1] - a[1]) * kx; val vy = (b[0] - a[0]) * 110540.0
        val wx = (l.longitude - a[1]) * kx; val wy = (l.latitude - a[0]) * 110540.0
        val len2 = vx * vx + vy * vy
        val t = if (len2 < 1e-6) 0.0 else ((wx * vx + wy * vy) / len2).coerceIn(0.0, 1.0)
        idx = best
        cLat = a[0] + (b[0] - a[0]) * t
        cLon = a[1] + (b[1] - a[1]) * t
        offM = Math.sqrt(d2(l.latitude, l.longitude, cLat, cLon))
    }

    override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
        if (shadow || pts.size < 2) return
        me()?.let { locate(it) }
        val pr = mv.projection
        val now = SystemClock.uptimeMillis()
        val step = max(1, (pts.size - idx) / 900)

        // Janela de desenho: a tela inteira (com folga para qualquer rotação). Cada trecho da rota é recortado
        // nela de verdade; caminhos gigantes passam do limite de textura da GPU e simplesmente não aparecem.
        val half = Math.hypot(mv.width.toDouble(), mv.height.toDouble()).toFloat() / 2f + 120f
        val cx = mv.width / 2f; val cy = mv.height / 2f
        rl = cx - half; rt = cy - half; rr = cx + half; rb = cy + half

        path.reset()
        pr.toPixels(GeoPoint(cLat, cLon), pt)
        val x0 = pt.x.toFloat(); val y0 = pt.y.toFloat()
        var ex = x0; var ey = y0
        var x1 = x0; var y1 = y0
        has = false
        var i = idx + 1
        while (i < pts.size) {
            pr.toPixels(GeoPoint(pts[i][0], pts[i][1]), pt)
            val px = pt.x.toFloat(); val py = pt.y.toFloat()
            feed(path, ex, ey, px, py)
            ex = px; ey = py; x1 = px; y1 = py
            i += step
        }
        val last = pts[pts.size - 1]
        pr.toPixels(GeoPoint(last[0], last[1]), pt)
        feed(path, ex, ey, pt.x.toFloat(), pt.y.toFloat())
        x1 = pt.x.toFloat(); y1 = pt.y.toFloat()
        val endVisible = x1 in rl..rr && y1 in rt..rb
        if (path.isEmpty) { if (!paused) mv.postInvalidateDelayed(90); return }
        val gx0 = x0.coerceIn(rl, rr); val gy0 = y0.coerceIn(rt, rb)
        val gx1 = x1.coerceIn(rl, rr); val gy1 = y1.coerceIn(rt, rb)

        val k = ((now - t0) / 700f).coerceIn(0f, 1f)
        val prog = 1f - (1f - k) * (1f - k)
        var shown = path
        if (k < 1f) {
            val pm = PathMeasure(path, false)
            part.reset()
            pm.getSegment(0f, pm.length * prog, part, true)
            shown = part
        }
        c.drawPath(shown, glow)
        c.drawPath(shown, casing)
        main.shader = LinearGradient(gx0, gy0, gx1, if (gy0 == gy1) gy1 + 0.01f else gy1, Color.parseColor("#2F6FC0"), Color.parseColor("#5AA0F5"), Shader.TileMode.CLAMP)
        c.drawPath(shown, main)

        if (k >= 1f) {
            // trânsito (só com chave TomTom): trechos coloridos por cima, só à frente do carro
            for (sg in segs) {
                if (sg.to <= idx) continue
                traf.color = when (sg.level) { 3 -> Color.parseColor("#D93A3A"); 2 -> Color.parseColor("#F07B1C"); else -> Color.parseColor("#E8A317") }
                part.reset()
                has = false
                var qx = 0f; var qy = 0f; var first = true
                for (j in max(sg.from, idx + 1)..min(sg.to, pts.size - 1)) {
                    pr.toPixels(GeoPoint(pts[j][0], pts[j][1]), pt)
                    val px = pt.x.toFloat(); val py = pt.y.toFloat()
                    if (!first) feed(part, qx, qy, px, py)
                    qx = px; qy = py; first = false
                }
                if (!part.isEmpty) c.drawPath(part, traf)
            }
            // pontinhos correndo para o destino
            val period = 22f * dp + 0.1f
            flow.pathEffect = DashPathEffect(floatArrayOf(0.1f, 22f * dp), period - ((now % 1100L) / 1100f) * period)
            c.drawPath(path, flow)
        }

        // pino do destino (só se o destino está perto o bastante para aparecer)
        if (k >= 1f && endVisible) {
            val r = 9f * dp
            val px = x1; val py = y1 - 20f * dp
            val pin = Path()
            pin.moveTo(px - r * 0.8f, py + r * 0.6f)
            pin.lineTo(x1, y1)
            pin.lineTo(px + r * 0.8f, py + r * 0.6f)
            pin.close()
            c.drawPath(pin, pinFill)
            c.drawCircle(px, py, r, pinFill)
            c.drawCircle(px, py, r, pinLine)
            c.drawCircle(px, py, r * 0.36f, pinDot)
        }
        if (!paused) mv.postInvalidateDelayed(90)
    }
}
