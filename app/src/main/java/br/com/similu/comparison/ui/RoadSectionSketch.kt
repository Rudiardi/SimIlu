package br.com.similu.comparison.ui

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import br.com.similu.photometry.Arrangement
import br.com.similu.photometry.PolePlacement
import br.com.similu.photometry.RoadConfig
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Corte transversal esquemático da via para o relatório PDF.
 * As posições seguem [br.com.similu.photometry.LightingEngine.luminaireLayout].
 */
internal object RoadSectionSketch {
    private const val OUTLINE = 0xFF3A3D42.toInt()
    private const val POLE = 0xFFE6E7E9.toInt()
    private const val SHADE = 0xFFC9CBCF.toInt()
    private const val ASPHALT = 0xFFADB0B5.toInt()
    private const val CONCRETE = 0xFFE9EAEC.toInt()
    private const val HATCH = 0xFFD3D5D9.toInt()
    private const val DIMENSION = 0xFF6B7078.toInt()

    fun draw(c: Canvas, g: RoadConfig, x: Float, y: Float, w: Float, h: Float) {
        val road = g.roadWidth.coerceAtLeast(0.1).toFloat()
        val walk = g.sidewalkWidth.coerceAtLeast(0.0).toFloat()
        val offset = g.curbOffset.toFloat()
        val median = if (g.trafficDirections >= 2) g.medianWidth.coerceAtLeast(0.0).toFloat() else 0f
        val mounting = g.mountingHeight.coerceAtLeast(1.0).toFloat()
        val poleHeight = g.poleHeight.coerceAtLeast(1.0).toFloat()
        val reach = (g.armLength + g.outreach).toFloat().coerceAtLeast(0f)

        val poleX = road / 2f + walk + offset
        val half = max(road / 2f + walk, poleX) + 0.9f
        val top = max(mounting, poleHeight) + 0.4f
        // Escala única nos dois eixos; reserva espaço para as cotas.
        val s = min((w - 90f) / (2f * half), (h - 75f) / top)
        val cx = x + w / 2f + 12f
        val ground = y + h - 62f
        fun px(m: Float) = cx + m * s
        fun py(m: Float) = ground - m * s

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun shape(path: Path, fill: Int, stroke: Int = OUTLINE, width: Float = 0.8f) {
            paint.pathEffect = null
            paint.style = Paint.Style.FILL; paint.color = fill; c.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = stroke; paint.strokeWidth = width
            c.drawPath(path, paint)
        }
        fun polygon(vararg points: Float) = Path().apply {
            moveTo(points[0], points[1])
            for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
            close()
        }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float, dashed: Boolean = false) {
            paint.style = Paint.Style.STROKE; paint.color = color; paint.strokeWidth = width
            paint.pathEffect = if (dashed) DashPathEffect(floatArrayOf(3f, 3f), 0f) else null
            c.drawLine(x1, y1, x2, y2, paint)
            paint.pathEffect = null
        }
        fun label(text: String, tx: Float, ty: Float, align: Paint.Align = Paint.Align.CENTER) {
            paint.style = Paint.Style.FILL; paint.color = OUTLINE; paint.textSize = 7.5f; paint.textAlign = align
            c.drawText(text, tx, ty, paint)
            paint.textAlign = Paint.Align.LEFT
        }
        fun meters(v: Double) = String.format(Locale("pt", "BR"), "%.2f m", v)

        // Calçadas, meio-fio com sarjeta e terreno.
        val curbDrop = 9f
        val crown = 6f
        for (side in intArrayOf(-1, 1)) {
            val curb = px(side * road / 2f)
            val outer = px(side * half)
            for (i in 1..14) {
                val a = curb + (outer - curb) * i / 15f
                line(a, ground + 9f, a - 5f, ground + 14f, HATCH, 0.6f)
            }
            shape(polygon(curb, ground, outer, ground, outer, ground + 4f, curb, ground + 4f), CONCRETE)
            val gutter = curb - side * 16f
            shape(polygon(curb, ground - 1f, curb - side * 4f, ground - 1f, curb - side * 6f, ground + curbDrop - 2f,
                gutter, ground + curbDrop, gutter, ground + curbDrop + 5f, curb, ground + curbDrop + 5f), CONCRETE)
        }
        // Pista abaulada (uma por sentido quando há canteiro).
        fun carriageway(from: Float, to: Float, y1: Float, y2: Float) {
            val mid = (from + to) / 2f
            val yMid = (y1 + y2) / 2f - crown
            shape(polygon(from, y1, mid, yMid, to, y2, to, y2 + 5f, mid, yMid + 5f, from, y1 + 5f), ASPHALT)
        }
        val leftEdge = px(-road / 2f) + 16f
        val rightEdge = px(road / 2f) - 16f
        val low = ground + curbDrop
        if (median > 0.01f) {
            carriageway(leftEdge, px(-median / 2f), low, low - 2f)
            carriageway(px(median / 2f), rightEdge, low - 2f, low)
            shape(polygon(px(-median / 2f), ground - 1f, px(median / 2f), ground - 1f,
                px(median / 2f), low + 4f, px(-median / 2f), low + 4f), CONCRETE)
        } else carriageway(leftEdge, rightEdge, low, low)

        // Poste cônico.
        fun pole(at: Float) {
            val bx = px(at)
            val yTop = py(poleHeight)
            shape(polygon(bx - 6.5f, ground, bx - 3f, yTop, bx + 3f, yTop, bx + 6.5f, ground), POLE)
            paint.style = Paint.Style.FILL; paint.color = SHADE
            c.drawPath(polygon(bx + 1.5f, ground - 1f, bx + 0.8f, yTop + 1f, bx + 2.4f, yTop + 1f, bx + 5.6f, ground - 1f), paint)
        }
        // Braço com abraçadeiras e luminária tipo pétala.
        fun arm(from: Float, toward: Float) {
            val bx = px(from)
            val end = px(from + toward * reach)
            val yEnd = py(mounting)
            val rise = min(max(g.armRise.toFloat(), reach * 0.4f), mounting * 0.3f)
            val yStart = min(ground - 20f, py(min(mounting - rise, poleHeight - 0.3f)))
            val bend = end - toward * min(16f, reach * s * 0.25f)
            val tube = Path().apply {
                moveTo(bx + toward * 4f, yStart)
                lineTo(bend - toward * 7f, yEnd + 5f)
                quadTo(bend, yEnd, bend + toward * 7f, yEnd)
                lineTo(end, yEnd)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = OUTLINE; paint.strokeWidth = 4.6f; c.drawPath(tube, paint)
            paint.color = SHADE; paint.strokeWidth = 3f; c.drawPath(tube, paint)
            paint.strokeCap = Paint.Cap.BUTT
            for (dy in floatArrayOf(-8f, 8f)) {
                shape(polygon(bx - 6.5f, yStart + dy - 1.8f, bx + 6.5f, yStart + dy - 1.8f,
                    bx + 6.5f, yStart + dy + 1.8f, bx - 6.5f, yStart + dy + 1.8f), SHADE)
            }
            fun dx(v: Float) = end + toward * v
            val bowl = Path().apply {
                moveTo(dx(9f), yEnd + 2f); quadTo(dx(16f), yEnd + 9f, dx(23f), yEnd + 1f); close()
            }
            shape(bowl, 0xFFFFFFFF.toInt())
            val head = Path().apply {
                moveTo(dx(-2f), yEnd - 3f)
                lineTo(dx(17f), yEnd - 6f)
                quadTo(dx(26f), yEnd - 4f, dx(25f), yEnd)
                lineTo(dx(1f), yEnd + 3f)
                close()
            }
            shape(head, POLE)
        }

        val opposite = g.arrangement == Arrangement.OPPOSITE
        val alternating = g.arrangement == Arrangement.ALTERNATING
        if (g.polePlacement != PolePlacement.CENTRAL) {
            pole(-poleX); arm(-poleX, 1f)
            if (opposite || alternating) { pole(poleX); arm(poleX, -1f) }
        }
        if (g.polePlacement != PolePlacement.LATERAL && median >= 0.8f) {
            pole(0f); arm(0f, 1f)
            if (opposite || alternating) arm(0f, -1f)
        }

        // Cotas.
        val heightX = px(-half) - 14f
        line(heightX, py(0f), heightX, py(mounting), DIMENSION, 0.6f)
        for (v in floatArrayOf(0f, mounting)) line(heightX - 4f, py(v), heightX + 4f, py(v), DIMENSION, 0.6f)
        line(heightX + 4f, py(mounting), px(-half) + 14f, py(mounting), DIMENSION, 0.4f, dashed = true)
        c.save(); c.rotate(-90f, heightX - 5f, py(mounting / 2f))
        label("Montagem " + meters(g.mountingHeight), heightX - 5f, py(mounting / 2f))
        c.restore()

        fun horizontal(from: Float, to: Float, at: Float, text: String) {
            line(from, at, to, at, DIMENSION, 0.6f)
            line(from, at - 4f, from, at + 4f, DIMENSION, 0.6f)
            line(to, at - 4f, to, at + 4f, DIMENSION, 0.6f)
            label(text, (from + to) / 2f, at + 10f)
        }
        val row = ground + 30f
        horizontal(px(-road / 2f), px(road / 2f), row, "Pista " + meters(g.roadWidth))
        if (walk > 0.01f) {
            horizontal(px(-road / 2f - walk), px(-road / 2f), row, meters(g.sidewalkWidth))
            horizontal(px(road / 2f), px(road / 2f + walk), row, meters(g.sidewalkWidth))
        }

        val layout = when (g.arrangement) {
            Arrangement.UNILATERAL -> "unilateral"
            Arrangement.OPPOSITE -> "bilateral oposta"
            Arrangement.ALTERNATING -> "bilateral alternada"
        }
        label("Disposição $layout  •  vão " + meters(g.spacing) + "  •  alcance horizontal " +
            meters(g.armLength + g.outreach), x + w / 2f, y + h - 6f)
    }
}
