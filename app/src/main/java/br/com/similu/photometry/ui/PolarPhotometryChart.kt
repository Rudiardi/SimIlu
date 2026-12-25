package br.com.similu.photometry.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.similu.ies.Photometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.min

internal fun <T> polarSnapshotMatches(current: List<T>, snapshotCurves: List<T>): Boolean = current == snapshotCurves

data class PolarCurve(
    val name: String,
    val photometry: Photometry,
    val forwardPlane: Double,
    val reversePlane: Double,
    val color: Color,
    val dashed: Boolean = false,
    val normalizedCdPerKlm: Boolean = true
)

@Composable
fun PolarPhotometryChart(
    curves: List<PolarCurve>,
    modifier: Modifier = Modifier,
    title: String = "CURVA FOTOMÉTRICA POLAR"
) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val ringColor = MaterialTheme.colorScheme.outline
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val pointColor = MaterialTheme.colorScheme.primary
    val plotDataState = produceState<Triple<List<PolarCurve>, List<Pair<List<Double>, List<Double>>>, Double>?>(null, curves) {
        value = withContext(Dispatchers.Default) {
            val sampled = curves.map { curve ->
                val flux = curve.photometry.effectiveFluxLumens().coerceAtLeast(1.0)
                val factor = if (curve.normalizedCdPerKlm) 1000.0 / flux else 1.0
                val forward = (0..180).map { g -> curve.photometry.intensity(curve.forwardPlane, g.toDouble()) * factor }
                val reverse = (0..180).map { g -> curve.photometry.intensity(curve.reversePlane, g.toDouble()) * factor }
                forward to reverse
            }
            val peak = sampled.flatMap { it.first + it.second }.maxOrNull() ?: 0.0
            Triple(curves.toList(), sampled, max(1400.0, ceil(peak / 200.0) * 200.0))
        }
    }
    val snapshot = plotDataState.value
    val plotData = snapshot?.takeIf { polarSnapshotMatches(curves, it.first) }?.let { it.second to it.third }
    if (plotData == null) {
        Text("Calculando diagrama polar…", color = mutedColor, fontSize = 12.sp, modifier = modifier)
        return
    }
    val data = plotData
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = textColor, fontSize = 12.sp)
            Text(if (curves.all { it.normalizedCdPerKlm }) "Intensidade luminosa • cd/klm" else "Intensidade luminosa • cd", color = mutedColor, fontSize = 12.sp)
            Canvas(Modifier.fillMaxWidth().height(300.dp)) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = 22.dp.toPx()
                val radius = min(w / 2f - 36.dp.toPx(), h - 52.dp.toPx()).coerceAtLeast(1f)
                val scale = data.second
                val ringColor = Color(0xFFB8C1CC)
                val axisColor = Color(0xFF66717D)
                val native = drawContext.canvas.nativeCanvas
                val save = native.save()
                native.clipRect(0f, 0f, w, h)
                var ring = 200
                while (ring <= scale.toInt()) {
                    drawCircle(ringColor, radius * (ring / scale).toFloat(), androidx.compose.ui.geometry.Offset(cx, cy), style = Stroke(0.8.dp.toPx()))
                    ring += 200
                }
                for (angle in 0..180 step 15) {
                    val a = Math.toRadians(angle.toDouble())
                    val x = cx + radius * sin(a).toFloat()
                    val y = cy + radius * cos(a).toFloat()
                    drawLine(axisColor.copy(alpha = 0.65f), androidx.compose.ui.geometry.Offset(cx, cy), androidx.compose.ui.geometry.Offset(x, y), 0.75.dp.toPx())
                }
                drawCircle(pointColor, 2.dp.toPx(), androidx.compose.ui.geometry.Offset(cx, cy))
                curves.forEachIndexed { index, curve ->
                    fun drawCurve(values: List<Double>, left: Boolean) {
                        val path = Path()
                        values.forEachIndexed { gamma, cdKlm ->
                            val r = (cdKlm / scale).coerceIn(0.0, 1.0) * radius
                            val a = Math.toRadians(gamma.toDouble())
                            val sign = if (left) -1f else 1f
                            val x = cx + sign * (r * sin(a)).toFloat()
                            val y = cy + (r * cos(a)).toFloat()
                            if (gamma == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, curve.color, style = Stroke(2.2.dp.toPx(),
                            pathEffect = if (curve.dashed) PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())) else null))
                    }
                    drawCurve(data.first[index].first, false)
                    drawCurve(data.first[index].second, true)
                }
                val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = textColor.toArgb(); textSize = 12.dp.toPx(); textAlign = android.graphics.Paint.Align.CENTER
                }
                val ringPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(48,57,66); textSize = 9.dp.toPx(); textAlign = android.graphics.Paint.Align.LEFT
                }
                for (angle in 15..105 step 15) {
                    val a = Math.toRadians(angle.toDouble())
                    val lx = cx + (radius + 12.dp.toPx()) * sin(a).toFloat()
                    val ly = cy + (radius + 12.dp.toPx()) * cos(a).toFloat()
                    native.drawText("$angle°", lx, ly + 3.dp.toPx(), labelPaint)
                    native.drawText("$angle°", 2f * cx - lx, ly + 3.dp.toPx(), labelPaint)
                }
                native.drawText("0°", cx, cy + radius + 14.dp.toPx(), labelPaint)
                native.drawText("180°", cx, cy - radius - 3.dp.toPx(), labelPaint)
                var ringLabel = 200
                while (ringLabel <= scale.toInt()) {
                    val r = radius * (ringLabel / scale).toFloat()
                    native.drawText(ringLabel.toString() + (if (curves.all { it.normalizedCdPerKlm }) " cd/klm" else " cd"), cx + 4.dp.toPx(), cy - r + 10.dp.toPx(), ringPaint)
                    ringLabel += 200
                }
                native.restoreToCount(save)
            }
            curves.forEach { curve ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.width(22.dp).height(3.dp).background(curve.color))
                    Text(curve.name, color = textColor, fontSize = 12.sp)
                    if (curve.dashed) Text("tracejado", color = mutedColor, fontSize = 12.sp)
                }
            }
            Text("γ = 0° para baixo • 90° horizontal • 180° para cima • escala radial em passos de 200", color = mutedColor, fontSize = 12.sp)
        }
    }
}
