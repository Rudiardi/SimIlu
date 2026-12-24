package br.com.similu.comparison.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import br.com.similu.photometry.RoadConfig
import kotlin.math.min

/** Renderização fora da UI thread; o Canvas da tela apenas apresenta o bitmap pronto. */
internal object MapBitmapRenderer {
    private val palette = intArrayOf(
        AndroidColor.BLACK, AndroidColor.rgb(122, 0, 184), AndroidColor.BLUE,
        AndroidColor.CYAN, AndroidColor.GREEN, AndroidColor.YELLOW,
        AndroidColor.rgb(255, 107, 0), AndroidColor.RED, AndroidColor.WHITE
    )
    private val logLevels = doubleArrayOf(0.0, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0)

    fun heatmap(
        values: List<Double>, nx: Int, ny: Int, config: RoadConfig,
        selectedIndex: Int?, logarithmic: Boolean, dashedContours: Boolean,
        width: Int = 768, height: Int = 768
    ): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.drawColor(AndroidColor.rgb(8, 13, 23))
        val area = area(width, height, config)
        drawPhotometric(canvas, values, nx, ny, area, selectedIndex, logarithmic)
        drawContours(canvas, values, nx, ny, area, dashedContours, logarithmic)
    }

    fun curtain(
        a: List<Double>, b: List<Double>, nx: Int, ny: Int, config: RoadConfig,
        selectedIndex: Int?, curtain: Float, logarithmic: Boolean,
        width: Int = 768, height: Int = 768
    ): Bitmap {
        val left = heatmap(a, nx, ny, config, selectedIndex, logarithmic, false, width, height)
        val right = heatmap(b, nx, ny, config, selectedIndex, logarithmic, true, width, height)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { output ->
            val canvas = Canvas(output)
            canvas.drawBitmap(left, 0f, 0f, null)
            val divider = (width * curtain.coerceIn(0.05f, 0.95f))
            val save = canvas.save()
            canvas.clipRect(divider, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(right, 0f, 0f, null)
            canvas.restoreToCount(save)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE
                strokeWidth = 3f
                style = Paint.Style.STROKE
            }
            canvas.drawLine(divider, 0f, divider, height.toFloat(), paint)
            left.recycle()
            right.recycle()
        }
    }

    fun difference(
        values: List<Double>, contourA: List<Double>, contourB: List<Double>,
        nx: Int, ny: Int, config: RoadConfig, limit: Double, ratio: Boolean,
        selectedIndex: Int?, logarithmic: Boolean,
        width: Int = 768, height: Int = 768
    ): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.drawColor(AndroidColor.rgb(8, 13, 23))
        if (nx < 2 || ny < 2 || values.size < nx * ny) return@also
        val area = area(width, height, config)
        val cw = area.width / nx
        val ch = area.height / ny
        val max = limit.coerceAtLeast(0.01)
        val blue = AndroidColor.rgb(23, 105, 210)
        val white = AndroidColor.WHITE
        val red = AndroidColor.rgb(214, 40, 40)
        values.take(nx * ny).forEachIndexed { index, value ->
            val normalized = if (ratio) ((value - 1.0) / max).coerceIn(-1.0, 1.0)
                else (value / max).coerceIn(-1.0, 1.0)
            val color = if (normalized < 0.0) blend(blue, white, (normalized + 1.0).toFloat())
                else blend(white, red, normalized.toFloat())
            val paint = Paint().apply { this.color = color; style = Paint.Style.FILL }
            canvas.drawRect(area.left + (index % nx) * cw, area.top + (index / nx) * ch,
                area.left + (index % nx + 1) * cw + 1f, area.top + (index / nx + 1) * ch + 1f, paint)
        }
        drawContours(canvas, contourA, nx, ny, area, false, logarithmic)
        drawContours(canvas, contourB, nx, ny, area, true, logarithmic)
        selectedIndex?.takeIf { it in 0 until nx * ny }?.let { index ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.BLACK; style = Paint.Style.STROKE; strokeWidth = 4f
            }
            canvas.drawCircle(area.left + ((index % nx) + .5f) * cw,
                area.top + ((index / nx) + .5f) * ch, 7f, paint)
        }
    }

    private data class Area(val left: Float, val top: Float, val width: Float, val height: Float)
    private fun area(width: Int, height: Int, config: RoadConfig): Area {
        val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
        val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
        val scale = min(width / worldW, height / worldL)
        val drawW = worldW * scale
        val drawH = worldL * scale
        return Area((width - drawW) / 2f, (height - drawH) / 2f, drawW, drawH)
    }

    private fun drawPhotometric(
        canvas: Canvas, values: List<Double>, nx: Int, ny: Int, area: Area,
        selectedIndex: Int?, logarithmic: Boolean
    ) {
        if (nx <= 1 || ny <= 1 || values.size < nx * ny) return
        val cw = area.width / nx
        val ch = area.height / ny
        val paint = Paint().apply { style = Paint.Style.FILL }
        for (y in 0 until ny) for (x in 0 until nx) {
            val v = values[y * nx + x].coerceAtLeast(0.0)
            paint.color = luxColor(v, logarithmic)
            canvas.drawRect(area.left + x * cw, area.top + y * ch,
                area.left + (x + 1) * cw + .5f, area.top + (y + 1) * ch + .5f, paint)
        }
        selectedIndex?.takeIf { it in 0 until nx * ny }?.let { index ->
            paint.color = AndroidColor.WHITE
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            canvas.drawCircle(area.left + ((index % nx) + .5f) * cw,
                area.top + ((index / nx) + .5f) * ch, 7f, paint)
        }
    }

    private fun luxColor(value: Double, logarithmic: Boolean): Int {
        val t = if (!logarithmic) (value.coerceAtMost(10.0) / 10.0 * (palette.size - 1))
        else {
            val segment = (0 until logLevels.lastIndex).firstOrNull { value <= logLevels[it + 1] } ?: (logLevels.lastIndex - 1)
            val fraction = ((value - logLevels[segment]) / (logLevels[segment + 1] - logLevels[segment])).coerceIn(0.0, 1.0)
            (segment + fraction) / (logLevels.size - 1) * (palette.size - 1)
        }
        val bounded = t.coerceIn(0.0, (palette.size - 1).toDouble())
        val i = bounded.toInt().coerceIn(0, palette.lastIndex - 1)
        return blend(palette[i], palette[i + 1], (bounded - i).toFloat())
    }

    private fun blend(a: Int, b: Int, fraction: Float): Int {
        val t = fraction.coerceIn(0f, 1f)
        fun channel(shift: Int) = ((a shr shift and 0xFF) * (1f - t) + (b shr shift and 0xFF) * t).toInt()
        return AndroidColor.argb(channel(24), channel(16), channel(8), channel(0))
    }

    private fun drawContours(
        canvas: Canvas, values: List<Double>, nx: Int, ny: Int, area: Area,
        dashed: Boolean, logarithmic: Boolean
    ) {
        if (nx < 2 || ny < 2 || values.size < nx * ny) return
        val cw = area.width / (nx - 1)
        val ch = area.height / (ny - 1)
        val thresholds = if (logarithmic) doubleArrayOf(.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0)
            else doubleArrayOf(1.0, 2.0, 3.0, 5.0, 7.0, 10.0)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            alpha = 190
            if (dashed) pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        }
        for (threshold in thresholds) for (y in 0 until ny - 1) for (x in 0 until nx - 1) {
            val v = doubleArrayOf(values[y * nx + x], values[y * nx + x + 1],
                values[(y + 1) * nx + x + 1], values[(y + 1) * nx + x])
            val px = floatArrayOf(area.left + x * cw, area.left + (x + 1) * cw,
                area.left + (x + 1) * cw, area.left + x * cw)
            val py = floatArrayOf(area.top + y * ch, area.top + y * ch,
                area.top + (y + 1) * ch, area.top + (y + 1) * ch)
            val ix = FloatArray(4)
            val iy = FloatArray(4)
            var count = 0
            for (edge in 0..3) {
                val next = (edge + 1) % 4
                if ((v[edge] < threshold && v[next] >= threshold) ||
                    (v[edge] >= threshold && v[next] < threshold)) {
                    val t = ((threshold - v[edge]) / (v[next] - v[edge])).toFloat()
                    ix[count] = px[edge] + (px[next] - px[edge]) * t
                    iy[count] = py[edge] + (py[next] - py[edge]) * t
                    count++
                }
            }
            if (count >= 2) {
                canvas.drawLine(ix[0], iy[0], ix[1], iy[1], paint)
                if (count == 4) canvas.drawLine(ix[2], iy[2], ix[3], iy[3], paint)
            }
        }
    }
}
