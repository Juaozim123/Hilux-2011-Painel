package com.nobreeng.painelhilux

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Ilustração desenhada em código para cada passo do diagnóstico. */
class StepArt(ctx: Context) : View(ctx) {
    var kind = 0
    var param = 0
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blue = Color.parseColor("#2F6FC0")
    private val soft = Color.parseColor("#DCE7F7")
    private val ink = Color.parseColor("#1D2733")
    private val orange = Color.parseColor("#E0A21E")

    private fun stroke(w: Float, col: Int = blue) {
        p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = col
        p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
    }
    private fun fill(col: Int) { p.style = Paint.Style.FILL; p.color = col }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val u = minOf(w, h) / 100f
        fill(Color.parseColor("#EEF3FB"))
        c.drawRoundRect(RectF(0f, 0f, w, h), 24f, 24f, p)
        c.save()
        c.translate((w - 100 * u) / 2f, (h - 100 * u) / 2f)
        c.scale(u, u)
        val sw = 4f
        when (kind) {
            0 -> { // chave
                stroke(sw); fill(soft); c.drawCircle(32f, 50f, 16f, p)
                stroke(sw); c.drawCircle(32f, 50f, 16f, p)
                c.drawLine(48f, 50f, 84f, 50f, p); c.drawLine(72f, 50f, 72f, 62f, p); c.drawLine(82f, 50f, 82f, 60f, p)
                fill(orange); c.drawCircle(32f, 50f, 5f, p)
            }
            1 -> { // farol (0 baixo,1 posição,2 alto,3 milha)
                fill(soft); stroke(sw)
                val path = Path(); path.moveTo(40f, 28f); path.cubicTo(18f, 28f, 18f, 72f, 40f, 72f); path.close()
                c.drawPath(path, p)
                val n = if (param == 2) 5 else if (param == 1) 2 else 3
                for (i in 0 until n) {
                    val y = 50f + (i - (n - 1) / 2f) * (if (param == 2) 9f else 11f)
                    val dy = if (param == 0) 10f else 0f
                    stroke(sw, if (param == 3) orange else blue)
                    c.drawLine(50f, y, 86f, y + dy, p)
                }
            }
            2 -> { // piscas (0 esq,1 dir,2 alerta)
                stroke(sw); fill(soft)
                if (param == 2) {
                    val t = Path(); t.moveTo(50f, 20f); t.lineTo(86f, 78f); t.lineTo(14f, 78f); t.close()
                    p.color = Color.parseColor("#C0392B"); p.style = Paint.Style.STROKE; p.strokeWidth = 6f; c.drawPath(t, p)
                    val t2 = Path(); t2.moveTo(50f, 38f); t2.lineTo(72f, 70f); t2.lineTo(28f, 70f); t2.close()
                    c.drawPath(t2, p)
                } else {
                    val dir = if (param == 0) -1f else 1f
                    fill(Color.parseColor("#4DA85B"))
                    val a = Path(); a.moveTo(50f + dir * 34f, 50f); a.lineTo(50f - dir * 6f, 22f); a.lineTo(50f - dir * 6f, 38f)
                    a.lineTo(50f - dir * 34f, 38f); a.lineTo(50f - dir * 34f, 62f); a.lineTo(50f - dir * 6f, 62f)
                    a.lineTo(50f - dir * 6f, 78f); a.close(); c.drawPath(a, p)
                }
            }
            3 -> { // pedal
                fill(soft); stroke(sw)
                c.drawRoundRect(RectF(34f, 22f, 66f, 78f), 8f, 8f, p)
                stroke(sw); c.drawRoundRect(RectF(34f, 22f, 66f, 78f), 8f, 8f, p)
                for (i in 0..3) c.drawLine(40f, 34f + i * 10f, 60f, 34f + i * 10f, p)
                stroke(sw, orange); c.drawLine(82f, 28f, 82f, 66f, p); c.drawLine(74f, 58f, 82f, 68f, p); c.drawLine(90f, 58f, 82f, 68f, p)
            }
            4 -> { // marcha ré
                stroke(sw); fill(soft); c.drawCircle(50f, 34f, 17f, p); stroke(sw); c.drawCircle(50f, 34f, 17f, p)
                c.drawLine(50f, 51f, 50f, 84f, p)
                fill(blue); p.textSize = 22f; p.textAlign = Paint.Align.CENTER; c.drawText("R", 50f, 42f, p)
            }
            5 -> { // freio de mão
                stroke(sw); fill(soft)
                c.drawRoundRect(RectF(18f, 70f, 82f, 84f), 6f, 6f, p); stroke(sw); c.drawRoundRect(RectF(18f, 70f, 82f, 84f), 6f, 6f, p)
                c.drawLine(36f, 72f, 62f, 24f, p)
                stroke(sw + 3f); c.drawLine(58f, 30f, 66f, 20f, p)
                stroke(sw, orange); c.drawArc(RectF(40f, 8f, 90f, 58f), 200f, 70f, false, p)
            }
            6 -> { // porta
                stroke(sw); fill(soft)
                c.drawRoundRect(RectF(14f, 34f, 86f, 70f), 10f, 10f, p); stroke(sw); c.drawRoundRect(RectF(14f, 34f, 86f, 70f), 10f, 10f, p)
                stroke(sw, orange); val d = Path(); d.moveTo(46f, 36f); d.lineTo(64f, 18f); d.lineTo(64f, 52f); d.lineTo(46f, 68f); d.close(); c.drawPath(d, p)
                stroke(sw); c.drawCircle(30f, 74f, 7f, p); c.drawCircle(70f, 74f, 7f, p)
            }
            7 -> { // cinto
                stroke(sw); fill(soft)
                c.drawRoundRect(RectF(26f, 56f, 74f, 84f), 8f, 8f, p); stroke(sw); c.drawRoundRect(RectF(26f, 56f, 74f, 84f), 8f, 8f, p)
                c.drawCircle(50f, 24f, 10f, p)
                stroke(sw + 2f, orange); c.drawLine(36f, 34f, 66f, 72f, p)
                stroke(sw); c.drawRect(RectF(60f, 66f, 72f, 76f), p)
            }
            8 -> { // ar-condicionado (floco)
                stroke(sw)
                for (a in 0 until 3) { c.save(); c.rotate(a * 60f, 50f, 50f); c.drawLine(50f, 14f, 50f, 86f, p); c.drawLine(50f, 24f, 42f, 16f, p); c.drawLine(50f, 24f, 58f, 16f, p); c.drawLine(50f, 76f, 42f, 84f, p); c.drawLine(50f, 76f, 58f, 84f, p); c.restore() }
            }
            9 -> { // ventilador
                stroke(sw); fill(soft)
                for (a in 0 until 3) { c.save(); c.rotate(a * 120f, 50f, 50f); c.drawOval(RectF(44f, 14f, 60f, 46f), p); stroke(sw); c.drawOval(RectF(44f, 14f, 60f, 46f), p); c.restore() }
                fill(blue); c.drawCircle(50f, 50f, 5f, p)
            }
            10 -> { // volante
                stroke(sw + 1f); c.drawCircle(50f, 50f, 34f, p)
                c.drawLine(18f, 50f, 40f, 54f, p); c.drawLine(82f, 50f, 60f, 54f, p); c.drawLine(50f, 58f, 50f, 84f, p)
                fill(orange); c.drawCircle(30f, 56f, 5f, p); c.drawCircle(70f, 56f, 5f, p)
                stroke(sw); fill(soft); c.drawCircle(50f, 52f, 9f, p); stroke(sw); c.drawCircle(50f, 52f, 9f, p)
            }
            11 -> { // limpador
                stroke(sw); c.drawArc(RectF(10f, 30f, 90f, 110f), 200f, 140f, false, p)
                stroke(sw + 2f, orange); c.drawLine(50f, 84f, 20f, 40f, p)
                stroke(sw); c.drawLine(50f, 84f, 80f, 40f, p)
            }
            12 -> { // buzina
                stroke(sw); fill(soft); c.drawCircle(40f, 50f, 20f, p); stroke(sw); c.drawCircle(40f, 50f, 20f, p)
                fill(blue); p.textSize = 26f; p.textAlign = Paint.Align.CENTER; c.drawText("!", 40f, 60f, p)
                stroke(sw, orange); c.drawArc(RectF(52f, 34f, 84f, 66f), -50f, 100f, false, p); c.drawArc(RectF(60f, 24f, 96f, 76f), -50f, 100f, false, p)
            }
            13 -> { // trava
                stroke(sw); fill(soft)
                c.drawRoundRect(RectF(28f, 46f, 72f, 84f), 8f, 8f, p); stroke(sw); c.drawRoundRect(RectF(28f, 46f, 72f, 84f), 8f, 8f, p)
                c.drawArc(RectF(34f, 18f, 66f, 72f), 180f, 180f, false, p)
                fill(orange); c.drawCircle(50f, 64f, 5f, p)
            }
            14 -> { // volume
                fill(soft); stroke(sw)
                val s = Path(); s.moveTo(20f, 40f); s.lineTo(34f, 40f); s.lineTo(52f, 24f); s.lineTo(52f, 76f); s.lineTo(34f, 60f); s.lineTo(20f, 60f); s.close()
                c.drawPath(s, p); stroke(sw); c.drawPath(s, p)
                stroke(sw, orange); c.drawArc(RectF(52f, 36f, 74f, 64f), -55f, 110f, false, p); c.drawArc(RectF(52f, 24f, 90f, 76f), -55f, 110f, false, p)
            }
            15 -> { // bluetooth
                stroke(sw + 1f)
                val b = Path(); b.moveTo(34f, 34f); b.lineTo(66f, 66f); b.lineTo(50f, 82f); b.lineTo(50f, 18f); b.lineTo(66f, 34f); b.lineTo(34f, 66f)
                c.drawPath(b, p)
            }
            16 -> { // wifi
                stroke(sw + 1f)
                c.drawArc(RectF(14f, 22f, 86f, 94f), 225f, 90f, false, p); c.drawArc(RectF(28f, 38f, 72f, 82f), 225f, 90f, false, p)
                c.drawArc(RectF(40f, 54f, 60f, 74f), 225f, 90f, false, p)
                fill(orange); c.drawCircle(50f, 76f, 4f, p)
            }
            17 -> { // microfone
                stroke(sw); fill(soft); c.drawRoundRect(RectF(38f, 14f, 62f, 56f), 12f, 12f, p); stroke(sw); c.drawRoundRect(RectF(38f, 14f, 62f, 56f), 12f, 12f, p)
                c.drawArc(RectF(28f, 34f, 72f, 72f), 0f, 180f, false, p); c.drawLine(50f, 72f, 50f, 86f, p); c.drawLine(38f, 86f, 62f, 86f, p)
            }
            18 -> { // carro (lateral)
                stroke(sw); fill(soft)
                val b = Path(); b.moveTo(10f, 64f); b.lineTo(10f, 50f); b.lineTo(28f, 46f); b.lineTo(38f, 30f); b.lineTo(66f, 30f); b.lineTo(78f, 46f); b.lineTo(92f, 50f); b.lineTo(92f, 64f); b.close()
                c.drawPath(b, p); stroke(sw); c.drawPath(b, p)
                fill(Color.WHITE); c.drawCircle(30f, 66f, 9f, p); c.drawCircle(72f, 66f, 9f, p)
                stroke(sw); c.drawCircle(30f, 66f, 9f, p); c.drawCircle(72f, 66f, 9f, p)
                stroke(sw, orange); c.drawLine(44f, 36f, 44f, 46f, p); c.drawLine(58f, 36f, 58f, 46f, p)
            }
            else -> { // ok
                stroke(sw + 2f, Color.parseColor("#4DA85B")); c.drawCircle(50f, 50f, 34f, p)
                c.drawLine(34f, 52f, 46f, 64f, p); c.drawLine(46f, 64f, 68f, 38f, p)
            }
        }
        c.restore()
    }
}
