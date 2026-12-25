package br.com.similu.photometry.ui

import br.com.similu.ui.theme.SimIluSeriesA
import br.com.similu.ui.theme.SimIluSeriesB

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import android.graphics.Paint as NativePaint
import br.com.similu.comparison.ui.ChartAnnotations
import br.com.similu.comparison.ui.drawAxisTicks
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.similu.ies.Photometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

private val A0 = SimIluSeriesA
private val A90 = SimIluSeriesA
private val B0 = SimIluSeriesB
private val B90 = SimIluSeriesB

private data class Trace(val name: String, val color: Color, val c: Double, val dashed: Boolean, val visible: Boolean)

@Composable
fun AdvancedPhotometricCurves(a: Photometry, b: Photometry, mountingHeight: Double, modifier: Modifier = Modifier) {
    val panel = MaterialTheme.colorScheme.surface
    val textColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val accentColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline
    var a0 by remember { mutableStateOf(true) }
    var a90 by remember { mutableStateOf(true) }
    var b0 by remember { mutableStateOf(true) }
    var b90 by remember { mutableStateOf(true) }
    var normalized by remember { mutableStateOf(true) }
    var smooth by remember { mutableStateOf(true) }
    var reference by remember { mutableStateOf(true) }
    var beam by remember { mutableStateOf(true) }
    var aa by remember { mutableStateOf(true) }
    var sourceMode by remember { mutableIntStateOf(0) }
    var cPlane by remember { mutableFloatStateOf(0f) }
    var gammaPlane by remember { mutableFloatStateOf(45f) }
    var cursorGamma by remember { mutableFloatStateOf(45f) }
    var cursorSide by remember { mutableIntStateOf(1) }
    var options by remember { mutableStateOf(false) }
    var isoProjection by remember { mutableIntStateOf(0) }
    var isoOverlay by remember { mutableStateOf(false) }

    val traces = listOf(
        Trace("A C0–C180", A0, 0.0, false, a0 && sourceMode != 2),
        Trace("A C90–C270", A90, 90.0, true, a90 && sourceMode != 2),
        Trace("B C0–C180", B0, 0.0, false, b0 && sourceMode != 1),
        Trace("B C90–C270", B90, 90.0, true, b90 && sourceMode != 1)
    )
    val photometries = listOf(a, a, b, b)
    val curves by produceState<List<Pair<List<Pair<Double, Double>>, List<Pair<Double, Double>>>>?>(null, a, b, normalized, smooth) {
        value = withContext(Dispatchers.Default) {
            traces.mapIndexed { index, trace ->
                val p = photometries[index]
                val factor = if (normalized && p.effectiveFluxLumens() > 0.0) 1000.0 / p.effectiveFluxLumens() else 1.0
                val step = if (smooth) 0.5 else 1.0
                val right = (0..(180.0 / step).toInt()).map { n ->
                    val gamma = n * step
                    p.intensity(trace.c, gamma) * factor to gamma
                }
                val left = (0..(180.0 / step).toInt()).map { n ->
                    val gamma = n * step
                    p.intensity((trace.c + 180.0) % 360.0, gamma) * factor to gamma
                }
                right to left
            }
        }
    }
    val iso by produceState<List<List<Triple<Double, Double, Double>>>?>(null, a, b, normalized, mountingHeight) {
        value = withContext(Dispatchers.Default) {
            listOf(a, b).map { p ->
                val factor = if (normalized && p.effectiveFluxLumens() > 0.0) 1000.0 / p.effectiveFluxLumens() else 1.0
                buildList {
                    for (gamma in 0..80 step 2) for (c in 0 until 360 step 5) {
                        val reach = mountingHeight.coerceAtLeast(0.1) * tan(Math.toRadians(gamma.toDouble()))
                        val rad = Math.toRadians(c.toDouble())
                        add(Triple(reach * cos(rad), reach * sin(rad), p.intensity(c.toDouble(), gamma.toDouble()) * factor))
                    }
                }
            }
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("DIAGRAMA POLAR", color = textColor, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { options = true }) { Text("Opções", color = accentColor, fontSize = 12.sp) }
                    DropdownMenu(expanded = options, onDismissRequest = { options = false }) {
                        DropdownMenuItem(text = { Text(if (smooth) "Desativar suavização" else "Suavizar (0,5°)") }, onClick = { smooth = !smooth })
                        DropdownMenuItem(text = { Text(if (aa) "Desativar antialiasing" else "Ativar antialiasing") }, onClick = { aa = !aa })
                        DropdownMenuItem(text = { Text(if (normalized) "Valores absolutos (cd)" else "Valores relativos (cd/klm)") }, onClick = { normalized = !normalized })
                        DropdownMenuItem(text = { Text(if (reference) "Ocultar referências 50%/10%" else "Mostrar referências 50%/10%") }, onClick = { reference = !reference })
                        DropdownMenuItem(text = { Text(if (beam) "Ocultar linha do cursor/feixe" else "Mostrar linha do cursor/feixe") }, onClick = { beam = !beam })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Ambos", "Só A", "Só B").forEachIndexed { i, label ->
                        FilterChip(selected = sourceMode == i, onClick = { sourceMode = i }, label = { Text(label, fontSize = 12.sp) })
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ToggleTrace("A C0–180", a0, A0) { a0 = !a0 }
                    ToggleTrace("A C90–270", a90, A90) { a90 = !a90 }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ToggleTrace("B C0–180", b0, B0) { b0 = !b0 }
                    ToggleTrace("B C90–270", b90, B90) { b90 = !b90 }
                }
                if (curves != null) {
                    PolarPlot(curves!!, traces, normalized, reference, beam, aa, cursorGamma, cursorSide) { g, side ->
                        cursorGamma = g; cursorSide = side
                    }
                    Text("γ = " + cursorGamma.roundToInt() + "° • " + if (cursorSide > 0) "C0/C90" else "C180/C270",
                        color = mutedColor, fontSize = 12.sp)
                    traces.forEachIndexed { index, trace ->
                        if (trace.visible) {
                            val c = if (index % 2 == 0) { if (cursorSide > 0) 0.0 else 180.0 } else { if (cursorSide > 0) 90.0 else 270.0 }
                            val p = photometries[index]
                            val factor = if (normalized && p.effectiveFluxLumens() > 0.0) 1000.0 / p.effectiveFluxLumens() else 1.0
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.width(14.dp).height(3.dp).background(trace.color))
                                Text(trace.name + ": " + (p.intensity(c, cursorGamma.toDouble()) * factor).roundToInt() +
                                    if (normalized) " cd/klm" else " cd", color = textColor, fontSize = 12.sp)
                            }
                        }
                    }
                } else Text("Calculando curvas…", color = mutedColor, fontSize = 12.sp)
                Text("γ 0° nadir (baixo) • 90° horizontal • 180° zênite • escala radial 1–2–5",
                    color = mutedColor, fontSize = 12.sp)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("PLANOS C E DISTRIBUIÇÃO HORIZONTAL", color = textColor, fontSize = 12.sp)
                Text("Plano adicional C = " + cPlane.roundToInt() + "°", color = Color(0xFF42D9D0), fontSize = 12.sp)
                Slider(value = cPlane, onValueChange = { cPlane = (it / 5f).roundToInt() * 5f }, valueRange = 0f..360f, steps = 71)
                Text("Ângulo γ fixo = " + gammaPlane.roundToInt() + "°", color = textColor, fontSize = 12.sp)
                Slider(value = gammaPlane, onValueChange = { gammaPlane = it.roundToInt().toFloat() }, valueRange = 0f..180f, steps = 179)
                Text("I × γ • plano C selecionado", color = textColor, fontSize = 12.sp)
                CartesianPlot(listOf(a, b).map { p -> (0..180).map { g -> g.toDouble() to p.intensity(cPlane.toDouble(), g.toDouble()) * scale(p, normalized) } },
                    listOf(A0, B0), normalized)
                Text("I × C • γ selecionado", color = textColor, fontSize = 12.sp)
                CartesianPlot(listOf(a, b).map { p -> (0..360 step 5).map { c -> c.toDouble() to p.intensity(c.toDouble(), gammaPlane.toDouble()) * scale(p, normalized) } },
                    listOf(A0, B0), normalized)
            }
        }

        if (iso != null) {
            Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("DIAGRAMA DE ISOCANDELA", color = textColor, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = isoProjection == 0, onClick = { isoProjection = 0 }, label = { Text("Projeção no solo", fontSize = 12.sp) })
                        FilterChip(selected = isoProjection == 1, onClick = { isoProjection = 1 }, label = { Text("C × γ", fontSize = 12.sp) })
                        FilterChip(selected = !isoOverlay, onClick = { isoOverlay = false }, label = { Text("Lado a lado", fontSize = 12.sp) })
                        FilterChip(selected = isoOverlay, onClick = { isoOverlay = true }, label = { Text("Sobreposto", fontSize = 12.sp) })
                    }
                    IsocandelaMap(iso!!, mountingHeight, isoProjection, isoOverlay, normalized)
                    Text("γ ≤ 80° • h = " + String.format("%.1f", mountingHeight) + " m • escala " +
                        if (normalized) "cd/klm" else "cd", color = mutedColor, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ToggleTrace(label: String, checked: Boolean, color: Color, onClick: () -> Unit) {
    FilterChip(selected = checked, onClick = onClick, label = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(7.dp).background(color, RoundedCornerShape(5.dp)))
            Text(label, fontSize = 12.sp, maxLines = 1)
        }
    })
}

@Composable
private fun PolarPlot(
    data: List<Pair<List<Pair<Double, Double>>, List<Pair<Double, Double>>>>, traces: List<Trace>, normalized: Boolean,
    references: Boolean, beam: Boolean, antialias: Boolean, cursor: Float, side: Int,
    onCursor: (Float, Int) -> Unit
) {
    val outlineColor = MaterialTheme.colorScheme.outline
    val textColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    val peak = data.flatMap { it.first + it.second }.maxOfOrNull { it.first }?.coerceAtLeast(1.0) ?: 1.0
    val step = niceStep(peak)
    Canvas(Modifier.fillMaxWidth().height(300.dp).pointerInput(Unit) {
        detectTapGestures { p ->
            val dx = p.x - size.width / 2f; val dy = p.y - size.height / 2f
            onCursor(Math.toDegrees(atan2(abs(dx).toDouble(), dy.toDouble())).toFloat().coerceIn(0f, 180f), if (dx >= 0f) 1 else -1)
        }
    }.pointerInput(Unit) {
        detectDragGestures { change, _ ->
            val dx = change.position.x - size.width / 2f; val dy = change.position.y - size.height / 2f
            onCursor(Math.toDegrees(atan2(abs(dx).toDouble(), dy.toDouble())).toFloat().coerceIn(0f, 180f), if (dx >= 0f) 1 else -1)
        }
    }) {
        val cx = size.width / 2f; val cy = size.height / 2f
        val radius = min(size.width * .43f, size.height * .39f)
        val ringColor = outlineColor
        val native = drawContext.canvas.nativeCanvas
        val labelPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            color = textColor.toArgb(); textSize = 12.sp.toPx(); textAlign = NativePaint.Align.CENTER
        }
        var ring = step
        while (ring <= peak * 1.0001) {
            val r = radius * (ring / peak).toFloat()
            drawCircle(ringColor.copy(alpha = .5f), r, Offset(cx, cy), style = Stroke(.8.dp.toPx()))
            native.drawText(String.format(java.util.Locale("pt","BR"), "%.0f %s", ring, if (normalized) "cd/klm" else "cd"),
                cx + 4.dp.toPx(), cy - r + 9.dp.toPx(), labelPaint)
            ring += step
        }
        for (angle in 0..180 step 15) {
            val rad = Math.toRadians(angle.toDouble())
            val x = cx + radius * sin(rad).toFloat()
            val y = cy + radius * cos(rad).toFloat()
            drawLine(ringColor.copy(alpha = .5f), Offset(cx, cy), Offset(x, y), .7.dp.toPx())
            drawLine(ringColor.copy(alpha = .5f), Offset(cx, cy), Offset(2 * cx - (x - cx), y), .7.dp.toPx())
            if (angle % 30 == 0) {
                native.drawText("$angle°", x, y - 3.dp.toPx(), labelPaint)
                native.drawText("$angle°", 2 * cx - x, y - 3.dp.toPx(), labelPaint)
            }
        }
        data.forEachIndexed { index, series ->
            if (traces[index].visible) {
                listOf(1f to series.first, -1f to series.second).forEach { (sideSign, samples) ->
                    val path = Path()
                    samples.forEachIndexed { sample, pair ->
                        val rad = Math.toRadians(pair.second)
                        val r = (pair.first / peak).coerceIn(0.0, 1.0) * radius
                        val point = Offset((cx + sideSign * r * sin(rad).toFloat()).toFloat(), (cy + r * cos(rad).toFloat()).toFloat())
                        if (sample == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                    }
                    drawPath(path, traces[index].color, style = Stroke(2.dp.toPx(),
                        pathEffect = if (traces[index].dashed) PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())) else null))
                }
            }
        }
        if (references) for (f in listOf(.5f, .1f)) {
            drawCircle(Color.White.copy(alpha = .55f), radius * f, Offset(cx, cy),
                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))))
        }
        if (beam) {
            val rad = Math.toRadians(cursor.toDouble())
            val x = cx + radius * sin(rad).toFloat() * if (side > 0) 1 else -1
            val y = cy + radius * cos(rad).toFloat()
            drawLine(Color.White, Offset(cx, cy), Offset(x, y), 1.1.dp.toPx())
            drawCircle(Color.White, 3.dp.toPx(), Offset(x, y))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("C180 / C270", color = mutedColor, fontSize = 12.sp)
        Text("C0 / C90", color = mutedColor, fontSize = 12.sp)
    }
    Text("Imax " + peak.roundToInt() + (if (normalized) " cd/klm" else " cd") + " • passo radial " + step.roundToInt(),
        color = mutedColor, fontSize = 12.sp)
}

@Composable
private fun CartesianPlot(series: List<List<Pair<Double, Double>>>, colors: List<Color>, normalized: Boolean) {
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    val peak = series.flatten().maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1.0
    Canvas(Modifier.fillMaxWidth().height(155.dp)) {
        val left = 42.dp.toPx(); val right = size.width - 8.dp.toPx()
        val top = 8.dp.toPx(); val bottom = size.height - 34.dp.toPx()
        drawAxisTicks(left, top, right-left, bottom-top, listOf("0°","45°","90°","135°","180°"),
            (0..4).map { ChartAnnotations.formatPtBr(peak * it / 4.0) },
            "ângulo γ (°)", if (normalized) "intensidade (cd/klm)" else "intensidade (cd)")
        series.forEachIndexed { index, points ->
            val path = Path()
            points.forEachIndexed { i, point ->
                val x = left + (right - left) * i / (points.size - 1).coerceAtLeast(1)
                val y = bottom - (bottom - top) * (point.second / peak).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, colors[index], style = Stroke(2.dp.toPx()))
        }
    }
    Text("Imax " + peak.roundToInt() + (if (normalized) " cd/klm" else " cd") + " • A vermelho • B azul",
        color = mutedColor, fontSize = 12.sp)
}

@Composable
private fun IsocandelaMap(data: List<List<Triple<Double, Double, Double>>>, height: Double, mode: Int, overlay: Boolean, normalized: Boolean) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    val maxValue = data.flatten().maxOfOrNull { it.third }?.coerceAtLeast(1.0) ?: 1.0
    var selected by remember { mutableStateOf<Triple<Double, Double, Double>?>(null) }
    Canvas(Modifier.fillMaxWidth().height(260.dp).pointerInput(data, mode) {
        detectTapGestures { tap ->
            val left = 42.dp.toPx(); val top = 8.dp.toPx()
            val plotWidth = size.width - left - 8.dp.toPx()
            val plotHeight = size.height - top - 34.dp.toPx()
            selected = data.flatten().minByOrNull { point ->
                val pos = mapIsoPoint(point, left, top, plotWidth, plotHeight, height, mode)
                hypot((pos.x - tap.x).toDouble(), (pos.y - tap.y).toDouble())
            }
        }
    }) {
        val left = 42.dp.toPx(); val top = 8.dp.toPx()
        val plotWidth = size.width - left - 8.dp.toPx()
        val plotHeight = size.height - top - 34.dp.toPx()
        val extent = height.coerceAtLeast(.1) * tan(Math.toRadians(80.0))
        drawAxisTicks(left, top, plotWidth, plotHeight,
            (0..4).map { i -> ChartAnnotations.formatPtBr(if (mode == 0) -extent + 2.0 * extent * i / 4.0 else 360.0 * i / 4.0) },
            (0..4).map { i -> ChartAnnotations.formatPtBr(if (mode == 0) -extent + 2.0 * extent * i / 4.0 else 80.0 * i / 4.0) },
            if (mode == 0) "x transversal (m)" else "ângulo C (°)",
            if (mode == 0) "y longitudinal (m)" else "ângulo γ (°)")
        data.forEachIndexed { index, points ->
            if (!overlay || index == 0) points.forEach { point ->
                val pos = mapIsoPoint(point, left, top, plotWidth, plotHeight, height, mode)
                drawCircle(heat(point.third / maxValue), if (overlay) 2.dp.toPx() else 2.4.dp.toPx(), pos)
            }
            // Isolinhas de 10% em 10% do valor máximo, desenhadas como marcas tracejadas.
            for (level in 1..9) {
                val threshold = maxValue * level / 10.0
                points.forEachIndexed { i, point ->
                    if (point.third >= threshold && i % 3 == 0) {
                        val pos = mapIsoPoint(point, left, top, plotWidth, plotHeight, height, mode)
                        drawCircle(Color.White.copy(alpha = .55f), 1.2.dp.toPx(), pos)
                    }
                }
            }
        }
        selected?.let {
            val pos = mapIsoPoint(it, left, top, plotWidth, plotHeight, height, mode)
            drawCircle(Color.White, 6.dp.toPx(), pos, style = Stroke(1.5.dp.toPx()))
        }
    }
    selected?.let {
        Text("x=" + String.format("%.1f", it.first) + " m • y=" + String.format("%.1f", it.second) +
            " m • I=" + it.third.roundToInt() + (if (normalized) " cd/klm" else " cd"),
            color = textColor, fontSize = 12.sp)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(if (mode == 0) "−" + (height * tan(Math.toRadians(80.0))).roundToInt() + " m" else "C0°", color = mutedColor, fontSize = 12.sp)
        Text(if (mode == 0) "Origem" else "γ 0–80°", color = mutedColor, fontSize = 12.sp)
        Text(if (mode == 0) "+" + (height * tan(Math.toRadians(80.0))).roundToInt() + " m" else "C360°", color = mutedColor, fontSize = 12.sp)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        (0..5).forEach { i -> Box(Modifier.weight(1f).height(7.dp).background(heat(i / 5.0))) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("0 " + (if (normalized) "cd/klm" else "cd"), color = mutedColor, fontSize = 12.sp)
        Text("Imax " + maxValue.roundToInt() + (if (normalized) " cd/klm" else " cd"), color = mutedColor, fontSize = 12.sp)
    }
}

private fun mapIsoPoint(p: Triple<Double, Double, Double>, left: Float, top: Float, width: Float, heightPx: Float, mount: Double, mode: Int): Offset {
    return if (mode == 0) {
        val extent = mount.coerceAtLeast(.1) * tan(Math.toRadians(80.0))
        Offset(left + width * (.5 + p.first / (2 * extent)).toFloat(), top + heightPx * (.5 - p.second / (2 * extent)).toFloat())
    } else {
        val c = ((Math.toDegrees(atan2(p.second, p.first)) + 360.0) % 360.0)
        val gamma = Math.toDegrees(atan(hypot(p.first, p.second) / mount.coerceAtLeast(.1)))
        Offset(left + width * (c / 360.0).toFloat(), top + heightPx * (1.0 - gamma / 80.0).toFloat())
    }
}

private fun scale(p: Photometry, normalized: Boolean): Double =
    if (normalized && p.effectiveFluxLumens() > 0.0) 1000.0 / p.effectiveFluxLumens() else 1.0

private fun niceStep(maxValue: Double): Double {
    val raw = maxValue / 5.0
    val power = 10.0.pow(floor(log10(raw.coerceAtLeast(1e-9))))
    val ratio = raw / power
    return (when { ratio <= 1.0 -> 1.0; ratio <= 2.0 -> 2.0; ratio <= 5.0 -> 5.0; else -> 10.0 }) * power
}

private fun heat(value: Double): Color {
    val colors = listOf(Color(0xFF123B9A), Color(0xFF00B7E8), Color(0xFF00B85A), Color(0xFFFFE600), Color(0xFFFF8C00), Color(0xFFE02020))
    val x = value.coerceIn(0.0, 1.0) * (colors.size - 1)
    val i = floor(x).toInt().coerceIn(0, colors.lastIndex - 1)
    return androidx.compose.ui.graphics.lerp(colors[i], colors[i + 1], (x - i).toFloat())
}
