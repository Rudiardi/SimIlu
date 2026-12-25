package br.com.similu.photometry.ui

import br.com.similu.ui.theme.SimIluSeriesA
import br.com.similu.ui.theme.SimIluSeriesB

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import android.graphics.Paint as NativePaint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.similu.ies.Photometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

/** Resultado imutável da projeção em perspectiva, também usado pelos testes unitários. */
data class SolidProjectedPoint(val x: Float, val y: Float, val depth: Float)

object PhotometricSolidProjection {
    /**
     * Projeta um ponto 3D em coordenadas de tela. yaw/pitch em graus; distance é a
     * distância focal/câmera positiva; scale define o tamanho do objeto em pixels.
     * Função pura: não acessa Canvas, estado Compose ou dispositivo.
     */
    fun buildVertices(photometry: Photometry): List<SolidPhotometricVertex> {
        val output = ArrayList<SolidPhotometricVertex>(36 * 37)
        for (gamma in 0..180 step 5) {
            val gr = Math.toRadians(gamma.toDouble())
            for (c in 0 until 360 step 10) {
                val cr = Math.toRadians(c.toDouble())
                val intensity = photometry.intensity(c.toDouble(), gamma.toDouble()).coerceAtLeast(0.0)
                output += SolidPhotometricVertex(
                    intensity * sin(gr) * cos(cr),
                    -intensity * cos(gr),
                    intensity * sin(gr) * sin(cr),
                    intensity
                )
            }
        }
        return output
    }

    fun project(
        x: Double, y: Double, z: Double,
        yawDeg: Double, pitchDeg: Double,
        distance: Double, centerX: Double, centerY: Double, scale: Double
    ): SolidProjectedPoint {
        val yaw = Math.toRadians(yawDeg)
        val pitch = Math.toRadians(pitchDeg)
        val x1 = x * cos(yaw) - z * sin(yaw)
        val z1 = x * sin(yaw) + z * cos(yaw)
        val y2 = y * cos(pitch) - z1 * sin(pitch)
        val z2 = y * sin(pitch) + z1 * cos(pitch)
        val camera = distance.coerceAtLeast(0.1)
        val perspective = camera / (camera + z2 * 0.28).coerceAtLeast(camera * 0.18)
        return SolidProjectedPoint(
            (centerX + x1 * scale * perspective).toFloat(),
            (centerY - y2 * scale * perspective).toFloat(),
            z2.toFloat()
        )
    }
}

data class SolidPhotometricVertex(val x: Double, val y: Double, val z: Double, val intensity: Double)
private data class SolidTriangle(val points: List<SolidProjectedPoint>, val depth: Float, val intensity: Double)

private enum class SolidMode { WIREFRAME, SHADED, OVERLAY, SIDE_BY_SIDE }

@Composable
fun PhotometricSolid3D(a: Photometry, b: Photometry, modifier: Modifier = Modifier) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val textColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val accentColor = MaterialTheme.colorScheme.primary
    val backgroundColor = MaterialTheme.colorScheme.background
    val outlineColor = MaterialTheme.colorScheme.outline

    var yaw by remember { mutableFloatStateOf(35f) }
    var pitch by remember { mutableFloatStateOf(28f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var mode by remember { mutableStateOf(SolidMode.SHADED) }
    var commonScale by remember { mutableStateOf(true) }

    val mesh by produceState<Pair<List<SolidPhotometricVertex>, List<SolidPhotometricVertex>>?>(null, a, b) {
        value = withContext(Dispatchers.Default) {
            PhotometricSolidProjection.buildVertices(a) to PhotometricSolidProjection.buildVertices(b)
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = surfaceColor), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("SÓLIDO FOTOMÉTRICO • I(C, γ)", color = textColor, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SolidModeChip("Aramado", mode == SolidMode.WIREFRAME) { mode = SolidMode.WIREFRAME }
                    SolidModeChip("Superfície", mode == SolidMode.SHADED) { mode = SolidMode.SHADED }
                    SolidModeChip("Sobrepor", mode == SolidMode.OVERLAY) { mode = SolidMode.OVERLAY }
                    SolidModeChip("Separar", mode == SolidMode.SIDE_BY_SIDE) { mode = SolidMode.SIDE_BY_SIDE }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Escala comum A/B", color = mutedColor, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Switch(checked = commonScale, onCheckedChange = { commonScale = it })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { yaw = 35f; pitch = 28f; zoom = 1f }) { Text("Reiniciar", fontSize = 12.sp) }
                    OutlinedButton(onClick = { yaw = 0f; pitch = 88f }) { Text("Planta", fontSize = 12.sp) }
                    OutlinedButton(onClick = { yaw = 0f; pitch = 0f }) { Text("Frente", fontSize = 12.sp) }
                    OutlinedButton(onClick = { yaw = 90f; pitch = 0f }) { Text("Lateral", fontSize = 12.sp) }
                }
                if (mesh == null) {
                    Box(Modifier.fillMaxWidth().height(340.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentColor)
                    }
                } else {
                    val meshes = mesh!!
                    val maxCommon = max(
                        meshes.first.maxOfOrNull { it.intensity } ?: 1.0,
                        meshes.second.maxOfOrNull { it.intensity } ?: 1.0
                    ).coerceAtLeast(1e-9)
                    val maxA = (meshes.first.maxOfOrNull { it.intensity } ?: 1.0).coerceAtLeast(1e-9)
                    val maxB = (meshes.second.maxOfOrNull { it.intensity } ?: 1.0).coerceAtLeast(1e-9)
                    Canvas(
                        Modifier.fillMaxWidth().height(380.dp).background(backgroundColor, RoundedCornerShape(12.dp))
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoomChange, _ ->
                                    yaw = (yaw + pan.x * 0.45f) % 360f
                                    pitch = (pitch - pan.y * 0.35f).coerceIn(-85f, 85f)
                                    zoom = (zoom * zoomChange).coerceIn(0.45f, 2.8f)
                                }
                            }
                    ) {
                        val centerX = size.width / 2.0
                        val centerY = size.height / 2.0
                        val baseRadius = min(size.width, size.height) * 0.34
                        val commonRadius = if (commonScale) maxCommon else max(maxA, maxB)
                        val gridColor = outlineColor.copy(alpha = .45f)
                        // Eixos cartesianos e referência do nadir.
                        val axis = 0.72 * baseRadius
                        drawLine(gridColor, Offset((centerX-axis).toFloat(), centerY.toFloat()), Offset((centerX+axis).toFloat(), centerY.toFloat()), 1.dp.toPx())
                        drawLine(gridColor, Offset(centerX.toFloat(), (centerY-axis).toFloat()), Offset(centerX.toFloat(), (centerY+axis).toFloat()), 1.dp.toPx())
                        drawCircle(gridColor, 3.dp.toPx(), Offset(centerX.toFloat(), centerY.toFloat()))
                        drawLine(Color(0xFF42D9D0), Offset(centerX.toFloat(), centerY.toFloat()+4.dp.toPx()),
                            Offset(centerX.toFloat(), centerY.toFloat()+20.dp.toPx()), 1.5.dp.toPx())
                        val native = drawContext.canvas.nativeCanvas
                        val axisPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.WHITE; textSize = 12.sp.toPx(); textAlign = NativePaint.Align.CENTER
                        }
                        native.drawText("C0°", centerX.toFloat(), (centerY-axis-5).toFloat(), axisPaint)
                        native.drawText("C180°", centerX.toFloat(), (centerY+axis+14).toFloat(), axisPaint)
                        native.drawText("C90°", (centerX+axis+12).toFloat(), centerY.toFloat(), axisPaint)
                        native.drawText("C270°", (centerX-axis-14).toFloat(), centerY.toFloat(), axisPaint)
                        native.drawText("γ 90°", (centerX+8).toFloat(), (centerY-10).toFloat(), axisPaint)
                        native.drawText("NADIR", (centerX+8).toFloat(), (centerY+axis+26).toFloat(), axisPaint)
                        native.drawText("Imax " + String.format(java.util.Locale("pt","BR"), "%.0f cd/klm", maxCommon), 58f, 14.dp.toPx(), axisPaint)
                        // O rótulo textual do nadir também permanece abaixo do Canvas.

                        fun triangles(vertices: List<SolidPhotometricVertex>, localMax: Double, color: Color, offsetX: Double = 0.0): List<SolidTriangle> {
                            val rows = 37
                            val cols = 36
                            val result = ArrayList<SolidTriangle>(36 * 36 * 2)
                            // Projeta cada vértice apenas uma vez por quadro; a malha compartilha
                            // vértices entre triângulos e evita milhares de trigonometria redundante.
                            val projected = vertices.map { v ->
                                PhotometricSolidProjection.project(
                                    v.x / localMax, v.y / localMax, v.z / localMax,
                                    yaw.toDouble(), pitch.toDouble(), 4.2 / zoom,
                                    centerX + offsetX, centerY, baseRadius
                                )
                            }
                            for (r in 0 until rows - 1) for (c in 0 until cols) {
                                val c2 = (c + 1) % cols
                                val i00 = r * cols + c
                                val i01 = r * cols + c2
                                val i10 = (r + 1) * cols + c
                                val i11 = (r + 1) * cols + c2
                                val p00 = projected[i00]; val p01 = projected[i01]
                                val p10 = projected[i10]; val p11 = projected[i11]
                                val intensity = (vertices[i00].intensity + vertices[i01].intensity + vertices[i10].intensity + vertices[i11].intensity) / 4.0
                                result += SolidTriangle(listOf(p00,p10,p11), (p00.depth+p10.depth+p11.depth)/3f, intensity)
                                result += SolidTriangle(listOf(p00,p11,p01), (p00.depth+p11.depth+p01.depth)/3f, intensity)
                            }
                            return result
                        }
                        fun drawMesh(vertices: List<SolidPhotometricVertex>, localMax: Double, color: Color, xOffset: Double = 0.0, wire: Boolean = false) {
                            val faces = triangles(vertices, localMax, color, xOffset).sortedByDescending { it.depth }
                            faces.forEach { face ->
                                val path = Path().apply {
                                    moveTo(face.points[0].x, face.points[0].y)
                                    lineTo(face.points[1].x, face.points[1].y)
                                    lineTo(face.points[2].x, face.points[2].y)
                                    close()
                                }
                                if (!wire) {
                                    val ratio = (face.intensity / localMax).coerceIn(0.08, 1.0).toFloat()
                                    drawPath(path, color.copy(alpha = 0.18f + ratio * 0.55f))
                                } else {
                                    drawPath(path, color.copy(alpha = .9f), style = Stroke(0.65.dp.toPx()))
                                }
                            }
                        }
                        when (mode) {
                            SolidMode.WIREFRAME -> {
                                drawMesh(meshes.first, if (commonScale) commonRadius else maxA, SimIluSeriesA, wire = true)
                                drawMesh(meshes.second, if (commonScale) commonRadius else maxB, SimIluSeriesB, wire = true)
                            }
                            SolidMode.SHADED -> drawMesh(meshes.first, if (commonScale) commonRadius else maxA, Color(0xFFFF4B4B))
                            SolidMode.OVERLAY -> {
                                drawMesh(meshes.first, if (commonScale) commonRadius else maxA, SimIluSeriesA)
                                drawMesh(meshes.second, if (commonScale) commonRadius else maxB, SimIluSeriesB)
                            }
                            SolidMode.SIDE_BY_SIDE -> {
                                drawMesh(meshes.first, if (commonScale) commonRadius else maxA, Color(0xFFFF3B30), -size.width * .22)
                                drawMesh(meshes.second, if (commonScale) commonRadius else maxB, Color(0xFF168BFF), size.width * .22)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("NADIR ↓", color = Color(0xFF42D9D0), fontSize = 12.sp)
                        Text("Série A", color = SimIluSeriesA, fontSize = 12.sp)
                        if (mode != SolidMode.SHADED) Text("Série B", color = SimIluSeriesB, fontSize = 12.sp)
                        Text("C: 10° • γ: 5°", color = mutedColor, fontSize = 12.sp)
                    }
                    Text("Escala radial: 0 • 25 • 50 • 75 • 100% de Imax (cd/klm)",
                        color = Color(0xFF9AA9C2), fontSize = 12.sp)
                    Text("Arraste para girar • pinça para zoom • malha com 1.332 amostras por luminária",
                        color = Color(0xFF9AA9C2), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SolidModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label, fontSize = 12.sp, maxLines = 1) })
}
