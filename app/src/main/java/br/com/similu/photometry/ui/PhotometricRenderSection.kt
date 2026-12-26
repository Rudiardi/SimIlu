package br.com.similu.photometry.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.similu.navigation.CompareTabState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale


private data class RenderBitmaps(
    val a: androidx.compose.ui.graphics.ImageBitmap,
    val b: androidx.compose.ui.graphics.ImageBitmap
)

@Composable
fun PhotometricRenderSection(state: CompareTabState) {
    val renderCard = MaterialTheme.colorScheme.surface
    val renderText = MaterialTheme.colorScheme.onSurface
    val renderMuted = MaterialTheme.colorScheme.onSurfaceVariant
    val renderAccent = MaterialTheme.colorScheme.primary
    val a = state.iesA
    val b = state.iesB
    if (a == null || b == null) {
        Card(colors = CardDefaults.cardColors(containerColor = renderCard)) {
            Column(Modifier.padding(16.dp)) {
                Text("Prévia renderizada", color = renderAccent, fontSize = 12.sp)
                Text("Importe as duas fotometrias IES para comparar a forma dos fachos.", color = renderMuted, fontSize = 12.sp)
            }
        }
        return
    }

    var plane by remember { mutableStateOf(PreviewPlane.FLOOR) }
    var brightness by remember { mutableFloatStateOf(1.0f) }
    var zoom by remember { mutableFloatStateOf(1.0f) }
    var wallDistance by remember { mutableFloatStateOf(5.0f) }
    var commonExposure by remember { mutableStateOf(true) }
    var curtainEnabled by remember { mutableStateOf(false) }
    var curtain by remember { mutableFloatStateOf(0.5f) }

    val mountingHeight = state.roadConfig.mountingHeight.coerceAtLeast(0.1)
    val fluxA = state.fluxA.replace(",", ".").toDoubleOrNull() ?: 1.0
    val fluxB = state.fluxB.replace(",", ".").toDoubleOrNull() ?: 1.0
    val mfA = state.mfA.replace(",", ".").toDoubleOrNull() ?: 1.0
    val mfB = state.mfB.replace(",", ".").toDoubleOrNull() ?: 1.0
    val rotationA = state.rotationA.replace(",", ".").toDoubleOrNull() ?: 0.0
    val rotationB = state.rotationB.replace(",", ".").toDoubleOrNull() ?: 0.0

    val grids by produceState<Pair<PreviewLuxGrid, PreviewLuxGrid>?>(null, a, b, plane, mountingHeight,
        wallDistance, zoom, fluxA, fluxB, mfA, mfB, rotationA, rotationB) {
        value = withContext(Dispatchers.Default) {
            PhotometricPreviewRenderer.sample(a, plane, mountingHeight, wallDistance.toDouble(), zoom.toDouble(), mfA, fluxA, rotationA) to
                PhotometricPreviewRenderer.sample(b, plane, mountingHeight, wallDistance.toDouble(), zoom.toDouble(), mfB, fluxB, rotationB)
        }
    }

    val maxLux = grids?.let { maxOf(it.first.maximumLux, it.second.maximumLux) } ?: 0.0
    val bitmaps by produceState<RenderBitmaps?>(null, grids, brightness, commonExposure) {
        value = grids?.let { pair ->
            withContext(Dispatchers.Default) {
                val refA = if (commonExposure) maxOf(pair.first.maximumLux, pair.second.maximumLux) else pair.first.maximumLux
                val refB = if (commonExposure) maxOf(pair.first.maximumLux, pair.second.maximumLux) else pair.second.maximumLux
                val pixelsA = PhotometricPreviewRenderer.colorize(pair.first, refA, brightness.toDouble())
                val pixelsB = PhotometricPreviewRenderer.colorize(pair.second, refB, brightness.toDouble())
                val bitmapA = Bitmap.createBitmap(pixelsA, 192, 192, Bitmap.Config.ARGB_8888).asImageBitmap()
                val bitmapB = Bitmap.createBitmap(pixelsB, 192, 192, Bitmap.Config.ARGB_8888).asImageBitmap()
                RenderBitmaps(bitmapA, bitmapB)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = renderCard)) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("PLANO DE PROJEÇÃO", color = renderAccent, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PreviewChoice("Piso", plane == PreviewPlane.FLOOR) { plane = PreviewPlane.FLOOR }
                    PreviewChoice("Parede", plane == PreviewPlane.WALL) { plane = PreviewPlane.WALL }
                }
                PreviewSlider("Brilho", brightness, 0.2f..2.5f, "× %.1f") { brightness = it }
                PreviewSlider("Zoom", zoom, 0.5f..3.0f, "× %.1f") { zoom = it }
                PreviewSlider("Distância", wallDistance, 1.0f..20.0f, "%.1f m", enabled = plane == PreviewPlane.WALL) { wallDistance = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Exposição comum", color = renderText, fontSize = 12.sp)
                        Text(if (commonExposure) "A e B usam o mesmo Eref" else "Cada imagem usa seu próprio Eref", color = renderMuted, fontSize = 12.sp)
                    }
                    Switch(checked = commonExposure, onCheckedChange = { commonExposure = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Cortina A | B", color = renderText, fontSize = 12.sp)
                        Text("Divisor arrastável sobre as duas imagens", color = renderMuted, fontSize = 12.sp)
                    }
                    Switch(checked = curtainEnabled, onCheckedChange = { curtainEnabled = it })
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PRÉVIA 192 × 192", color = renderAccent, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(if (plane == PreviewPlane.FLOOR) "Piso horizontal" else "Parede vertical • d=" + String.format(Locale.US, "%.1f", wallDistance) + " m",
                color = renderMuted, fontSize = 12.sp)
        }

        if (bitmaps == null || grids == null) {
            Text("Calculando prévias fotométricas…", color = renderMuted, fontSize = 12.sp)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                if (!curtainEnabled) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("A • " + state.nameA, color = renderText, fontSize = 12.sp, maxLines = 1)
                        Image(bitmaps!!.a, "Prévia fotométrica A", Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(7.dp)))
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("B • " + state.nameB, color = renderText, fontSize = 12.sp, maxLines = 1)
                        Image(bitmaps!!.b, "Prévia fotométrica B", Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(7.dp)))
                    }
                } else {
                    Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("A à esquerda • B à direita", color = renderText, fontSize = 12.sp)
                        Slider(value = curtain, onValueChange = { curtain = it }, valueRange = 0.05f..0.95f)
                        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(7.dp))
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    curtain = (change.position.x / size.width).coerceIn(0.05f, 0.95f)
                                }
                            }) {
                            val dst = IntSize(size.width.toInt(), size.height.toInt())
                            drawImage(bitmaps!!.a, dstSize = dst)
                            val divider = size.width * curtain
                            clipRect(left = divider, top = 0f, right = size.width, bottom = size.height) {
                                drawImage(bitmaps!!.b, dstSize = dst)
                            }
                            drawLine(Color.White, androidx.compose.ui.geometry.Offset(divider, 0f),
                                androidx.compose.ui.geometry.Offset(divider, size.height), 2.dp.toPx())
                        }
                    }
                }
                Column(Modifier.width(40.dp).height(192.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(maxLux.toLuxLabel() + " lx", color = renderMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(2.dp))
                    Box(Modifier.width(13.dp).weight(1f).background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFFFF4DC), Color.Black))))
                    Spacer(Modifier.height(2.dp))
                    Text("0 lx", color = renderMuted, fontSize = 12.sp)
                }
            }
            Text("Emax A: " + grids!!.first.maximumLux.toLuxLabel() + " lx • Emax B: " + grids!!.second.maximumLux.toLuxLabel() + " lx",
                color = renderAccent, fontSize = 12.sp)
            Text(if (commonExposure) "Exposição comum: Eref = maior Emax entre A e B."
                else "Exposição individual: cada imagem é normalizada pelo próprio Emax.",
                color = renderMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PreviewChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label, fontSize = 12.sp) })
}

@Composable
private fun PreviewSlider(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: String,
    enabled: Boolean = true, onValueChange: (Float) -> Unit
) {
    val renderText = MaterialTheme.colorScheme.onSurface
    val renderAccent = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = renderText, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(String.format(Locale.US, format, value), color = renderAccent, fontSize = 12.sp)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range, enabled = enabled)
    }
}

private fun Double.toLuxLabel(): String = if (this >= 100.0) String.format(Locale.US, "%.0f", this)
    else String.format(Locale.US, "%.2f", this)
