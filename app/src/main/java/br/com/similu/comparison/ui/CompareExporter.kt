package br.com.similu.comparison.ui

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import br.com.similu.navigation.CompareTabState
import br.com.similu.photometry.ComparisonAnalytics
import br.com.similu.photometry.MetricComparisonRow
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object CompareExporter {
    private fun rows(state: CompareTabState): List<MetricComparisonRow> {
        val result = requireNotNull(state.result)
        val iesA = requireNotNull(state.iesA)
        val iesB = requireNotNull(state.iesB)
        val a = ComparisonAnalytics.indicators(result.a, iesA, state.roadConfig, state.fluxA.replace(",", ".").toDoubleOrNull() ?: 1.0, state.powerA.replace(",", ".").toDoubleOrNull())
        val b = ComparisonAnalytics.indicators(result.b, iesB, state.roadConfig, state.fluxB.replace(",", ".").toDoubleOrNull() ?: 1.0, state.powerB.replace(",", ".").toDoubleOrNull())
        val roadA = ComparisonAnalytics.surfaceStats(result.a, state.roadConfig, false)
        val roadB = ComparisonAnalytics.surfaceStats(result.b, state.roadConfig, false)
        val walkA = ComparisonAnalytics.surfaceStats(result.a, state.roadConfig, true)
        val walkB = ComparisonAnalytics.surfaceStats(result.b, state.roadConfig, true)
        return listOf(
            MetricComparisonRow("Em pista (lx)", roadA?.average, roadB?.average, true),
            MetricComparisonRow("Emin pista (lx)", roadA?.minimum, roadB?.minimum, true),
            MetricComparisonRow("Emax pista (lx)", roadA?.maximum, roadB?.maximum, null),
            MetricComparisonRow("U0 pista", roadA?.u0, roadB?.u0, true),
            MetricComparisonRow("Ud pista", roadA?.ud, roadB?.ud, true),
            MetricComparisonRow("Emax/Em pista", roadA?.maxMean, roadB?.maxMean, null),
            MetricComparisonRow("Em calcada (lx)", walkA?.average, walkB?.average, true),
            MetricComparisonRow("Emin calcada (lx)", walkA?.minimum, walkB?.minimum, true),
            MetricComparisonRow("Emax calcada (lx)", walkA?.maximum, walkB?.maximum, null),
            MetricComparisonRow("U0 calcada", walkA?.u0, walkB?.u0, true),
            MetricComparisonRow("Ud calcada", walkA?.ud, walkB?.ud, true),
            MetricComparisonRow("Emax/Em calcada", walkA?.maxMean, walkB?.maxMean, null),
            MetricComparisonRow("Fluxo efetivo (lm)", a.effectiveFluxLm, b.effectiveFluxLm, null),
            MetricComparisonRow("Potencia (W)", a.inputPowerW, b.inputPowerW, false),
            MetricComparisonRow("Eficacia (lm/W)", a.efficacyLmW, b.efficacyLmW, true),
            MetricComparisonRow("ULOR (%)", a.ulorPercent, b.ulorPercent, false),
            MetricComparisonRow("DLOR (%)", a.dlorPercent, b.dlorPercent, null),
            MetricComparisonRow("Imax 70 graus (cd/klm)", a.i70CdKlM, b.i70CdKlM, false),
            MetricComparisonRow("Imax 80 graus (cd/klm)", a.i80CdKlM, b.i80CdKlM, false),
            MetricComparisonRow("Imax 90 graus (cd/klm)", a.i90CdKlM, b.i90CdKlM, false),
            MetricComparisonRow("Imax global (cd/klm)", a.iMaxCdKlM, b.iMaxCdKlM, false),
            MetricComparisonRow("Fator de utilizacao", a.utilizationFactor, b.utilizationFactor, true),
            MetricComparisonRow("Potencia especifica (W/m2)", a.wattsPerSquareMeter, b.wattsPerSquareMeter, false),
            MetricComparisonRow("Dp (W/(lx.m2))", a.dp, b.dp, false),
            MetricComparisonRow("Postes/km", a.polesPerKm, b.polesPerKm, null),
            MetricComparisonRow("Potencia (kW/km)", a.kwPerKm, b.kwPerKm, false),
            MetricComparisonRow("Fluxo (lm/km)", a.lumensPerKm, b.lumensPerKm, null)
        )
    }

    fun createCsv(context: Context, state: CompareTabState): File {
        val file = File(context.cacheDir, "similu-comparacao.csv")
        val rows = rows(state)
        file.writeText(buildString {
            appendLine("Metrica;A;B;Delta absoluto;Delta percentual")
            rows.forEach { row ->
                val values = listOf(row.label, row.valueA, row.valueB, row.deltaAbsolute, row.deltaPercent)
                appendLine(values.joinToString(";") { value ->
                    when (value) {
                        null -> ""
                        is Double -> String.format(Locale.US, "%.6f", value)
                        else -> value.toString()
                    }
                })
            }
            appendLine()
            appendLine("Geometria")
            appendLine("Largura pista (m);Vao (m);Altura (m);Braco (m);Avanco (m);Recuo (m);Calcada (m)")
            val c = state.roadConfig
            appendLine(listOf(c.roadWidth,c.spacing,c.mountingHeight,c.armLength,c.outreach,c.curbOffset,c.sidewalkWidth).joinToString(";"))
            appendLine("Observacao;Metricas da pista usam a grade de analise; calcada e estimativa adicional pela grade visual.")
        }, Charsets.UTF_8)
        return file
    }

    fun createPdf(context: Context, state: CompareTabState): File {
        val result = requireNotNull(state.result)
        val file = File(context.cacheDir, "similu-comparacao.pdf")
        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 10f }
        fun text(value: String, x: Float, y: Float, size: Float = 10f, bold: Boolean = false) {
            paint.textSize = size
            paint.typeface = if (bold) android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD) else android.graphics.Typeface.DEFAULT
            canvas.drawText(value, x, y, paint)
        }
        text("SIMILU • COMPARACAO DE LUMINARIAS", 28f, 34f, 17f, true)
        text("A: " + state.nameA + "    B: " + state.nameB, 28f, 54f, 10f, true)
        val c = state.roadConfig
        text("Geometria: pista " + c.roadWidth + " m • vao " + c.spacing + " m • altura " + c.mountingHeight + " m • calcada " + c.sidewalkWidth + " m", 28f, 72f, 9f)
        drawMap(canvas, result.a.visualGrid, result.a.visualNx, result.a.visualNy, 28f, 88f, 250f, 45f, paint)
        drawMap(canvas, result.b.visualGrid, result.b.visualNx, result.b.visualNy, 315f, 88f, 250f, 45f, paint)
        text("Mapa A", 28f, 146f, 8f, true); text("Mapa B", 315f, 146f, 8f, true)
        text("Calcada: estimativa adicional pela grade visual; nao substitui avaliacao normativa.", 28f, 160f, 7f)
        text("METRICAS", 28f, 178f, 11f, true)
        text("Metrica", 28f, 195f, 8f, true); text("A", 270f, 195f, 8f, true); text("B", 340f, 195f, 8f, true); text("Delta", 410f, 195f, 8f, true); text("Delta %", 490f, 195f, 8f, true)
        rows(state).forEachIndexed { index, row ->
            val y = 211f + index * 12f
            if (y < 540f) {
                text(row.label, 28f, y, 7.5f)
                text(row.valueA?.let { String.format(Locale.US, "%.2f", it) } ?: "—", 270f, y, 7.5f)
                text(row.valueB?.let { String.format(Locale.US, "%.2f", it) } ?: "—", 340f, y, 7.5f)
                text(row.deltaAbsolute?.let { String.format(Locale.US, "%+.2f", it) } ?: "—", 410f, y, 7.5f)
                text(row.deltaPercent?.let { String.format(Locale.US, "%+.1f%%", it) } ?: "—", 490f, y, 7.5f)
            }
        }
        text("CURVAS FOTOMETRICAS • cd/klm", 28f, 565f, 11f, true)
        drawCurves(canvas, state, 28f, 580f, 520f, 220f, paint)
        text("Gerado pelo SimIlu. Valores calculados conforme os arquivos IES e parametros informados.", 28f, 825f, 7f)
        document.finishPage(page)
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }

    private fun drawMap(canvas: Canvas, values: List<Double>, nx: Int, ny: Int, x: Float, y: Float, w: Float, h: Float, paint: Paint) {
        if (nx <= 0 || ny <= 0 || values.size < nx * ny) return
        val palette = intArrayOf(Color.BLACK, 0xFF7A00B8.toInt(), Color.BLUE, Color.CYAN, Color.GREEN, Color.YELLOW, 0xFFFF6B00.toInt(), Color.RED, Color.WHITE)
        val cw = w / nx; val ch = h / ny
        for (iy in 0 until ny) for (ix in 0 until nx) {
            val v = values[iy * nx + ix].coerceIn(0.0, 10.0)
            val t = (v / 10.0 * (palette.size - 1)).toFloat()
            val i = t.toInt().coerceIn(0, palette.lastIndex - 1)
            val f = t - i
            val color = interpolateColor(palette[i], palette[i + 1], f)
            paint.color = color
            canvas.drawRect(x + ix*cw, y + iy*ch, x + (ix+1)*cw + .3f, y + (iy+1)*ch + .3f, paint)
        }
        paint.color = Color.BLACK
    }

    private fun drawCurves(canvas: Canvas, state: CompareTabState, x: Float, y: Float, w: Float, h: Float, paint: Paint) {
        val a = state.iesA ?: return
        val b = state.iesB ?: return
        val scaleA = 1000.0 / a.effectiveFluxLumens().coerceAtLeast(1.0)
        val scaleB = 1000.0 / b.effectiveFluxLumens().coerceAtLeast(1.0)
        val samples = (0..180).map { g ->
            listOf((a.intensity(0.0,g.toDouble()) + a.intensity(180.0,g.toDouble())) * 0.5 * scaleA,
                (a.intensity(90.0,g.toDouble()) + a.intensity(270.0,g.toDouble())) * 0.5 * scaleA,
                (b.intensity(0.0,g.toDouble()) + b.intensity(180.0,g.toDouble())) * 0.5 * scaleB,
                (b.intensity(90.0,g.toDouble()) + b.intensity(270.0,g.toDouble())) * 0.5 * scaleB)
        }
        val peak = samples.flatten().maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val colors = intArrayOf(0xFFFF3B30.toInt(), 0xFFFFD60A.toInt(), 0xFF0A84FF.toInt(), 0xFF30D158.toInt())
        for (curve in 0..3) {
            paint.color = colors[curve]
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.8f
            paint.pathEffect = if (curve == 1 || curve == 3) android.graphics.DashPathEffect(floatArrayOf(6f,4f),0f) else null
            val path = Path()
            samples.forEachIndexed { index, values ->
                val px = x + w * index / 180f
                val py = y + h - h * (values[curve] / peak).toFloat()
                if (index == 0) path.moveTo(px,py) else path.lineTo(px,py)
            }
            canvas.drawPath(path,paint)
        }
        paint.pathEffect = null
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
    }

    private fun interpolateColor(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 255) * (1f-t) + ((b shr shift) and 255) * t).toInt()
        return Color.argb(ch(24), ch(16), ch(8), ch(0))
    }

    fun share(context: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar comparação SimIlu"))
    }
}
