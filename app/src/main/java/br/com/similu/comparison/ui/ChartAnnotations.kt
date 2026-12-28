package br.com.similu.comparison.ui

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

internal object ChartAnnotations {
    fun formatPtBr(value: Double): String =
        DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale("pt", "BR"))).format(value)

    fun niceTicks(maxValue: Double, divisions: Int = 4): List<Double> {
        if (!maxValue.isFinite() || maxValue <= 0.0) return listOf(0.0, 1.0)
        val raw = maxValue / divisions.coerceAtLeast(1)
        val power = 10.0.pow(floor(log10(raw)))
        val ratio = raw / power
        val step = (when { ratio <= 1.0 -> 1.0; ratio <= 2.0 -> 2.0; ratio <= 5.0 -> 5.0; else -> 10.0 }) * power
        return (0..kotlin.math.ceil(maxValue / step).toInt()).map { it * step }
    }

    fun drawAxes(canvas: Canvas, paint: Paint, left: Float, top: Float, width: Float, height: Float,
        xLabels: List<String>, yLabels: List<String>, xUnit: String, yUnit: String, textSize: Float = 10f) {
        if (width <= 0f || height <= 0f) return
        val color = paint.color; val style = paint.style; val size = paint.textSize; val align = paint.textAlign
        paint.style = Paint.Style.STROKE; paint.strokeWidth = .7f; paint.color = 0x556B7890
        for (i in 0..4) { val y = top + height - height * i / 4f; canvas.drawLine(left, y, left + width, y, paint) }
        paint.style = Paint.Style.FILL; paint.color = 0xFFB9C4D5.toInt(); paint.textSize = textSize; paint.textAlign = Paint.Align.RIGHT
        yLabels.forEachIndexed { i, label -> canvas.drawText(label, left - 5f, top + height - height * i / (yLabels.size - 1).coerceAtLeast(1) + textSize * .35f, paint) }
        paint.textAlign = Paint.Align.CENTER
        fun originKey(label: String?): String? = label?.trim()?.removeSuffix("°")?.trim()
        val sameOriginLabel = originKey(xLabels.firstOrNull()) == originKey(yLabels.firstOrNull())
        xLabels.forEachIndexed { i, label ->
            if (!(i == 0 && sameOriginLabel)) {
                canvas.drawText(label, left + width * i / (xLabels.size - 1).coerceAtLeast(1), top + height + textSize + 3f, paint)
            }
        }
        canvas.drawText(xUnit, left + width / 2f, top + height + textSize * 2.2f, paint)
        paint.textAlign = Paint.Align.LEFT; canvas.drawText(yUnit, left, top - 3f, paint)
        paint.color = color; paint.style = style; paint.textSize = size; paint.textAlign = align
    }

    fun drawColorLegend(
        canvas: Canvas, paint: Paint, x: Float, y: Float, width: Float,
        colors: IntArray, labels: List<String>, unit: String, textSize: Float = 8f
    ) = drawLegend(canvas, paint, x, y, width, colors, labels, unit, textSize)

    fun drawLegend(
        canvas: Canvas, paint: Paint, x: Float, y: Float, width: Float,
        colors: IntArray, labels: List<String>, unit: String, textSize: Float = 8f
    ) {
        if (colors.isEmpty()) return
        val oldColor = paint.color; val oldSize = paint.textSize; val oldAlign = paint.textAlign
        val segment = width / colors.size
        colors.forEachIndexed { i, c -> paint.color = c; canvas.drawRect(x + i * segment, y, x + (i + 1) * segment, y + 7f, paint) }
        paint.color = 0xFFB9C4D5.toInt(); paint.textSize = textSize; paint.textAlign = Paint.Align.CENTER
        labels.forEachIndexed { i, label -> canvas.drawText(label, x + width * i / (labels.size - 1).coerceAtLeast(1), y + 18f, paint) }
        paint.textAlign = Paint.Align.RIGHT; canvas.drawText(unit, x + width, y + 29f, paint)
        paint.color = oldColor; paint.textSize = oldSize; paint.textAlign = oldAlign
    }
}

internal fun DrawScope.drawAxisTicks(left: Float, top: Float, width: Float, height: Float,
    xLabels: List<String>, yLabels: List<String>, xUnit: String, yUnit: String) {
    val px = 12.sp.toPx()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = px }
    ChartAnnotations.drawAxes(drawContext.canvas.nativeCanvas, paint, left, top, width, height, xLabels, yLabels, xUnit, yUnit, px)
}

internal fun DrawScope.drawValueLabel(text: String, x: Float, y: Float, color: Int? = null, textSizeSp: Float = 9f) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = textSizeSp.sp.toPx(); if (color != null) this.color = color }
    drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
}

/** Legenda de séries para gráficos Compose; usa o mesmo Canvas nativo dos PNGs e PDFs. */
internal fun DrawScope.drawColorLegend(x: Float, y: Float, width: Float, colors: List<Color>, labels: List<String>, unit: String) {
    if (colors.isEmpty() || labels.isEmpty() || width <= 0f) return
    val segment = width / colors.size
    colors.forEachIndexed { index, color ->
        drawRect(color, Offset(x + index * segment, y), Size(segment, 6.dp.toPx()))
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12.sp.toPx(); textAlign = Paint.Align.CENTER; color = 0xFFB9C4D5.toInt() }
    labels.forEachIndexed { index, label ->
        drawContext.canvas.nativeCanvas.drawText(label, x + segment * (index + .5f), y + 17.dp.toPx(), paint)
    }
    paint.textAlign = Paint.Align.RIGHT
    drawContext.canvas.nativeCanvas.drawText(unit, x + width, y + 28.dp.toPx(), paint)
}

internal fun areMapGridsCompatible(sizeA: Int, nxA: Int, nyA: Int, sizeB: Int, nxB: Int, nyB: Int) =
    nxA > 0 && nyA > 0 && nxA == nxB && nyA == nyB && sizeA == nxA * nyA && sizeB == nxB * nyB
