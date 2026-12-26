package br.com.similu.comparison.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import br.com.similu.photometry.LightingEngine
import br.com.similu.photometry.PolePlacement
import br.com.similu.photometry.RoadConfig
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Croqui transversal vetorial para o relatório PDF.
 *
 * A geometria usa uma única escala em X e Y (pixels por metro). A posição dos
 * conjuntos poste/luminária é obtida diretamente de LightingEngine.luminaireLayout.
 */
internal object RoadSectionSketch {
    private val ink = 0xFF3F454D.toInt()
    private val edge = 0xFF69717B.toInt()
    private val concrete = 0xFFE4E6E8.toInt()
    private val asphalt = 0xFFD5D7D9.toInt()
    private val soil = 0xFFF1F1EF.toInt()
    private val shadow = 0x33707880

    fun draw(canvas: Canvas, paint: Paint, config: RoadConfig, bounds: RectF) {
        val g = config
        val road = g.roadWidth.coerceAtLeast(0.1)
        val sidewalk = g.sidewalkWidth.coerceAtLeast(0.0)
        val median = if (g.trafficDirections == 2) g.medianWidth.coerceAtLeast(0.0) else 0.0
        val curb = g.curbOffset.coerceAtLeast(0.0)
        val total = road + 2.0 * (sidewalk + curb) + median
        val poleHeight = max(g.poleHeight, g.mountingHeight).coerceAtLeast(0.5)
        val reach = (g.armLength + g.outreach).coerceAtLeast(0.0)
        val verticalExtent = poleHeight + 1.4
        val scale = min(
            (bounds.width() - 150f) / total.coerceAtLeast(1.0).toFloat(),
            (bounds.height() - 175f) / verticalExtent.toFloat()
        ).coerceAtLeast(8f)
        val center = bounds.centerX()
        val groundY = bounds.top + 80f + poleHeight.toFloat() * scale
        fun px(m: Double) = center + (m * scale).toFloat()
        fun py(m: Double) = groundY - (m * scale).toFloat()
        fun fmt(v: Double) = String.format(Locale("pt", "BR"), "%.2f m", v)

        val roadL = -road / 2.0
        val roadR = road / 2.0
        val medianL = -median / 2.0
        val medianR = median / 2.0
        val leftOuter = roadL - sidewalk - curb
        val rightOuter = roadR + sidewalk + curb

        val oldColor = paint.color
        val oldStyle = paint.style
        val oldWidth = paint.strokeWidth
        val oldText = paint.textSize
        val oldCap = paint.strokeCap
        val oldJoin = paint.strokeJoin
        canvas.save()
        canvas.clipRect(bounds)

        // Solo e hachura de corte.
        paint.color = soil
        paint.style = Paint.Style.FILL
        canvas.drawRect(px(leftOuter - 0.8), groundY + 2f, px(rightOuter + 0.8), bounds.bottom - 66f, paint)
        paint.color = edge
        paint.strokeWidth = 0.75f
        paint.style = Paint.Style.STROKE
        var hx = px(leftOuter - 0.55)
        val hatchBottom = min(bounds.bottom - 69f, groundY + 28f)
        while (hx < px(rightOuter + 0.55)) {
            canvas.drawLine(hx, groundY + 5f, hx - 12f, hatchBottom, paint)
            hx += 13f
        }

        // Pavimento, calçadas, meio-fio e sarjeta.
        paint.style = Paint.Style.FILL
        paint.color = concrete
        canvas.drawRect(px(leftOuter), py(0.0), px(roadL), groundY + 2f, paint)
        canvas.drawRect(px(roadR), py(0.0), px(rightOuter), groundY + 2f, paint)
        if (median > 0.0) {
            canvas.drawRect(px(medianL), py(0.18), px(medianR), groundY + 2f, paint)
        }
        paint.color = asphalt
        val pavement = Path().apply {
            moveTo(px(roadL), groundY - 3f)
            lineTo(px(0.0), groundY - 7f)
            lineTo(px(roadR), groundY - 3f)
            lineTo(px(roadR), groundY + 1f)
            lineTo(px(roadL), groundY + 1f)
            close()
        }
        canvas.drawPath(pavement, paint)
        paint.color = concrete
        // Lajes com juntas discretas.
        canvas.drawLine(px(leftOuter), groundY - 7f, px(roadL), groundY - 7f, paint)
        canvas.drawLine(px(roadR), groundY - 7f, px(rightOuter), groundY - 7f, paint)
        paint.color = edge
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.15f
        canvas.drawLine(px(leftOuter), groundY - 7f, px(leftOuter), groundY + 1f, paint)
        canvas.drawLine(px(rightOuter), groundY - 7f, px(rightOuter), groundY + 1f, paint)
        canvas.drawLine(px(roadL), groundY - 3f, px(roadL), groundY + 2f, paint)
        canvas.drawLine(px(roadR), groundY - 3f, px(roadR), groundY + 2f, paint)
        // Sarjetas triangulares junto ao meio-fio.
        val gutter = min(0.22, curb.coerceAtLeast(0.12))
        canvas.drawLine(px(roadL - gutter), groundY - 2f, px(roadL), groundY - 7f, paint)
        canvas.drawLine(px(roadR), groundY - 7f, px(roadR + gutter), groundY - 2f, paint)
        if (median > 0.0) {
            canvas.drawLine(px(medianL), groundY - 4f, px(medianR), groundY - 4f, paint)
        }

        // Dispositivos de iluminação: mesmas coordenadas transversais do motor.
        val layout = LightingEngine.luminaireLayout(g, firstIndex = 0, lastIndex = 1)
        val armSpan = (g.armLength + g.outreach).coerceAtLeast(0.0)
        val poles = layout.map { lum ->
            (lum.x - lum.toward * armSpan) to lum.toward
        }.distinctBy { (x, _) -> (x * 10000.0).toInt() }
        poles.forEach { (polePosition, toward) ->
            val poleX = px(polePosition)
            val footY = groundY - 7f
            val poleTopY = py(g.poleHeight.coerceAtLeast(0.5))
            val halfBase = max(2.5f, scale * 0.075f)
            val halfTop = max(1.1f, halfBase * 0.42f)
            // Sombra lateral e corpo cônico.
            paint.style = Paint.Style.FILL
            paint.color = shadow
            canvas.drawPath(Path().apply {
                moveTo(poleX + halfBase, footY)
                lineTo(poleX + halfTop + 2.8f, poleTopY)
                lineTo(poleX + halfTop + 5.5f, poleTopY)
                lineTo(poleX + halfBase + 5.5f, footY)
                close()
            }, paint)
            paint.color = 0xFFBFC3C7.toInt()
            canvas.drawPath(Path().apply {
                moveTo(poleX - halfBase, footY)
                lineTo(poleX - halfTop, poleTopY)
                lineTo(poleX + halfTop, poleTopY)
                lineTo(poleX + halfBase, footY)
                close()
            }, paint)
            paint.color = ink
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.9f
            canvas.drawPath(Path().apply {
                moveTo(poleX - halfBase, footY)
                lineTo(poleX - halfTop, poleTopY)
                lineTo(poleX + halfTop, poleTopY)
                lineTo(poleX + halfBase, footY)
            }, paint)
            // Braço com subida e curva suave na extremidade.
            val armStartX = poleX
            val armEndX = px(polePosition + toward * armSpan)
            val armY = py(g.mountingHeight)
            val rise = (g.armRise * scale).toFloat()
            val endY = armY - rise
            val dir = if (toward >= 0.0) 1f else -1f
            val armPath = Path().apply {
                moveTo(armStartX, armY + 2f)
                cubicTo(
                    armStartX + dir * scale * 0.20f, armY - rise * 0.15f,
                    armEndX - dir * scale * 0.24f, endY,
                    armEndX, endY
                )
                cubicTo(armEndX + dir * scale * 0.13f, endY, armEndX + dir * scale * 0.16f, endY - scale * 0.08f, armEndX + dir * scale * 0.16f, endY - scale * 0.13f)
            }
            paint.color = 0xFF9EA4AA.toInt()
            paint.strokeWidth = max(2.0f, scale * 0.055f)
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(armPath, paint)
            paint.color = ink
            paint.strokeWidth = 0.8f
            canvas.drawPath(armPath, paint)
            // Duas abraçadeiras ao redor do fuste.
            for (fraction in listOf(0.12f, 0.19f)) {
                val yy = footY + (poleTopY - footY) * fraction
                val half = halfBase + (halfTop - halfBase) * fraction
                paint.color = 0xFF858B91.toInt()
                paint.strokeWidth = 2.2f
                canvas.drawLine(poleX - half - 1f, yy, poleX + half + 1f, yy, paint)
                paint.color = ink
                paint.strokeWidth = 0.65f
                canvas.drawLine(poleX - half - 1f, yy - 1f, poleX + half + 1f, yy - 1f, paint)
            }
            // Luminária viária tipo pétala com refrator inferior arredondado.
            val headX = armEndX + dir * scale * 0.12f
            val headY = endY - scale * 0.12f
            val headLength = max(18f, scale * 0.95f)
            val headHeight = max(7f, scale * 0.27f)
            val head = Path().apply {
                moveTo(headX - dir * headLength * 0.56f, headY)
                cubicTo(headX - dir * headLength * 0.22f, headY - headHeight * 0.75f, headX + dir * headLength * 0.35f, headY - headHeight * 0.62f, headX + dir * headLength * 0.57f, headY - headHeight * 0.12f)
                cubicTo(headX + dir * headLength * 0.40f, headY + headHeight * 0.18f, headX - dir * headLength * 0.18f, headY + headHeight * 0.23f, headX - dir * headLength * 0.56f, headY)
                close()
            }
            paint.style = Paint.Style.FILL
            paint.color = 0xFFD7DADD.toInt()
            canvas.drawPath(head, paint)
            paint.color = ink
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.85f
            canvas.drawPath(head, paint)
            paint.color = 0xFF9DA4AA.toInt()
            canvas.drawRoundRect(
                RectF(headX - dir * headLength * 0.38f, headY + headHeight * 0.08f, headX + dir * headLength * 0.38f, headY + headHeight * 0.43f),
                headHeight * 0.20f, headHeight * 0.20f, paint.apply { style = Paint.Style.FILL }
            )
            paint.color = edge
            paint.style = Paint.Style.STROKE
            canvas.drawLine(poleX, poleTopY - 2f, poleX, poleTopY + 2f, paint)
        }

        // Cotas verticais e horizontais: cotas curtas não disputam a mesma linha.
        val dimY = min(bounds.bottom - 72f, groundY + 48f)
        fun dimension(x1: Float, x2: Float, yy: Float, label: String) {
            paint.color = edge
            paint.strokeWidth = 0.75f
            paint.style = Paint.Style.STROKE
            canvas.drawLine(x1, yy, x2, yy, paint)
            canvas.drawLine(x1, yy - 4f, x1, yy + 4f, paint)
            canvas.drawLine(x2, yy - 4f, x2, yy + 4f, paint)
            paint.style = Paint.Style.FILL
            paint.color = ink
            paint.textSize = 8f
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(label, (x1 + x2) / 2f, yy - 4f, paint)
        }
        dimension(px(roadL), px(roadR), dimY, fmt(road))
        if (sidewalk > 0.0) {
            dimension(px(leftOuter), px(roadL), dimY + 17f, fmt(sidewalk))
            dimension(px(roadR), px(rightOuter), dimY + 17f, fmt(sidewalk))
        }
        if (median > 0.0) dimension(px(medianL), px(medianR), dimY + 34f, "Canteiro " + fmt(median))

        // Cota da altura de montagem ao lado do poste mais próximo do limite.
        val firstPole = poles.firstOrNull()
        if (firstPole != null) {
            val poleX = px(firstPole.first)
            val top = py(g.mountingHeight)
            val dimX = if (poleX < center) poleX - 26f else poleX + 26f
            paint.color = edge
            paint.strokeWidth = 0.8f
            paint.style = Paint.Style.STROKE
            canvas.drawLine(dimX, top, dimX, groundY - 7f, paint)
            canvas.drawLine(dimX - 4f, top, dimX + 4f, top, paint)
            canvas.drawLine(dimX - 4f, groundY - 7f, dimX + 4f, groundY - 7f, paint)
            paint.style = Paint.Style.FILL
            paint.color = ink
            paint.textSize = 8f
            paint.textAlign = if (dimX < center) Paint.Align.RIGHT else Paint.Align.LEFT
            canvas.drawText("H " + fmt(g.mountingHeight), dimX + if (dimX < center) -4f else 4f, (top + groundY) / 2f, paint)
        }

        // Legendas posicionadas na faixa inferior reservada.
        paint.color = ink
        paint.textSize = 8f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("CALÇADA", (px(leftOuter) + px(roadL)) / 2f, groundY - 15f, paint)
        canvas.drawText("PISTA", center, groundY - 17f, paint)
        canvas.drawText("CALÇADA", (px(roadR) + px(rightOuter)) / 2f, groundY - 15f, paint)
        canvas.restore()
        paint.color = oldColor
        paint.style = oldStyle
        paint.strokeWidth = oldWidth
        paint.textSize = oldText
        paint.strokeCap = oldCap
        paint.strokeJoin = oldJoin
        paint.textAlign = Paint.Align.LEFT
    }

    fun footer(config: RoadConfig): String {
        val arrangement = when (config.arrangement.name) {
            "UNILATERAL" -> "Unilateral"
            "OPPOSITE" -> "Oposto"
            else -> "Alternado"
        }
        val placement = when (config.polePlacement) {
            PolePlacement.LATERAL -> "lateral"
            PolePlacement.CENTRAL -> "central"
            PolePlacement.BOTH -> "lateral e central"
        }
        val reach = config.armLength + config.outreach
        return "$arrangement • posteamento $placement • vão ${String.format(Locale("pt", "BR"), "%.2f m", config.spacing)} • alcance ${String.format(Locale("pt", "BR"), "%.2f m", reach)}"
    }
}
