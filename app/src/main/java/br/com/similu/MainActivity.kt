package br.com.similu

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import br.com.similu.gps.GpsDistanceTracker
import br.com.similu.ies.IesParser
import br.com.similu.ies.Photometry
import br.com.similu.photometry.*
import br.com.similu.photometry.Arrangement as LightingArrangement
import br.com.similu.scene3d.RoadView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { SimIluApp() } }
    @Composable private fun SimIluApp() {
        var ies by remember { mutableStateOf<Photometry?>(null) }
        var fileName by remember { mutableStateOf("Nenhum arquivo IES") }
        var error by remember { mutableStateOf<String?>(null) }
        var mf by remember { mutableFloatStateOf(0.8f) }; var flux by remember { mutableFloatStateOf(1f) }
        var tilt by remember { mutableFloatStateOf(0f) }; var azimuth by remember { mutableFloatStateOf(0f) }
        var road by remember { mutableFloatStateOf(7f) }; var spacing by remember { mutableFloatStateOf(30f) }
        var height by remember { mutableFloatStateOf(9f) }; var pole by remember { mutableFloatStateOf(9f) }
        var arm by remember { mutableFloatStateOf(1.5f) }; var outreach by remember { mutableFloatStateOf(1f) }
        var sidewalk by remember { mutableFloatStateOf(1.5f) }; var offset by remember { mutableFloatStateOf(0.5f) }
        var median by remember { mutableFloatStateOf(0f) }; var arrangement by remember { mutableStateOf(LightingArrangement.UNILATERAL) }
        var top by remember { mutableStateOf(false) }; var heat by remember { mutableStateOf(false) }; var panel by remember { mutableStateOf(true) }
        var metrics by remember { mutableStateOf<Metrics?>(null) }
        var gpsMeters by remember { mutableDoubleStateOf(0.0) }
        var gpsError by remember { mutableStateOf<String?>(null) }
        var gpsFinished by remember { mutableStateOf(false) }
        var gpsRunning by remember { mutableStateOf(false) }
        val gpsTracker = remember { GpsDistanceTracker(this@MainActivity, { gpsMeters = it }, { gpsError = it }) }
        val gpsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
                gpsError = null
                gpsFinished = false
                gpsRunning = true
                gpsTracker.start()
            } else gpsError = "Permita o acesso à localização para medir o vão entre postes."
        }
        DisposableEffect(Unit) { onDispose { gpsTracker.stop() } }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                lifecycleScope.launch {
                    try {
                        val data = withContext(Dispatchers.IO) { contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: throw IllegalStateException("Não foi possível ler o arquivo.") }
                        ies = IesParser.parse(data); fileName = uri.lastPathSegment ?: "arquivo.ies"; error = null
                    } catch (e: Exception) { error = e.message ?: "Falha ao interpretar o IES." }
                }
            }
        }
        LaunchedEffect(ies,mf,flux,tilt,azimuth,road,spacing,height,arrangement,offset,outreach) {
            val f=ies ?: return@LaunchedEffect
            metrics = withContext(Dispatchers.Default) { LightingEngine.calculate(f, RoadConfig(road.toDouble(),spacing.toDouble(),height.toDouble(),pole.toDouble(),arm.toDouble(),outreach.toDouble(),0.4,sidewalk.toDouble(),offset.toDouble(),median.toDouble(),arrangement),mf.toDouble(),flux.toDouble(),tilt.toDouble(),azimuth.toDouble()) }
        }
        MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFF8C7CFF),secondary=Color(0xFF58D6C6),surface=Color(0xFF171A25),background=Color(0xFF0C0F17))) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("SimIlu 0.0.1",style=MaterialTheme.typography.titleLarge)
                    TextButton(onClick={panel=!panel}) { Text(if(panel) "Ocultar ajustes" else "Ajustes") }
                }
                AndroidView(factory={RoadView(it)},modifier=Modifier.fillMaxWidth().weight(if(panel) 0.38f else 1f),update={it.setMetrics(metrics)})
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick={top=!top}) { Text(if(top) "Perspectiva" else "Vista superior") }
                    OutlinedButton(onClick={heat=!heat}) { Text(if(heat) "Textura" else "Heatmap") }
                    Button(onClick={ launcher.launch(arrayOf("*/*")) }) { Text("Abrir IES") }
                }
                if(panel) Column(Modifier.weight(0.62f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp, vertical=8.dp)) {
                    Text(fileName,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.secondary)
                    error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                    metrics?.let { m -> Text("Em %.2f lx   Emin %.2f lx   Emax %.2f lx   U₀ %.3f".format(m.average,m.minimum,m.maximum,m.uniformity),style=MaterialTheme.typography.titleSmall) }
                    Text("Fotometria",style=MaterialTheme.typography.titleMedium)
                    SliderRow("Manutenção (MF)",mf,0.5f..1f){mf=it}
                    SliderRow("Escala de fluxo",flux,0.1f..2f){flux=it}
                    SliderRow("Inclinação (°)",tilt,-30f..30f){tilt=it}
                    SliderRow("Azimute (°)",azimuth,0f..360f){azimuth=it}
                    HorizontalDivider()
                    Text("Geometria da via",style=MaterialTheme.typography.titleMedium)
                    SliderRow("Largura da pista (m)",road,4f..16f){road=it}
                    SliderRow("Vão entre postes (m)",spacing,2f..200f){spacing=it}
                    Text("Medição do vão por caminhada", style=MaterialTheme.typography.titleMedium)
                    Text("Inicie junto ao primeiro poste, caminhe até o segundo e finalize a medição. O percurso GPS será aplicado ao vão entre postes.", style=MaterialTheme.typography.bodySmall, color=Color.LightGray)
                    Text(if (gpsRunning) "Medindo: %.1f m".format(gpsMeters) else if (gpsFinished) "Distância medida: %.1f m".format(gpsMeters) else "Distância percorrida: %.1f m".format(gpsMeters), style=MaterialTheme.typography.titleSmall, color=MaterialTheme.colorScheme.secondary)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp), modifier=Modifier.fillMaxWidth()) {
                        Button(onClick={
                            if (gpsRunning) {
                                gpsTracker.stop()
                                gpsRunning = false
                                gpsFinished = true
                            } else {
                                val fine = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                val coarse = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                if (fine || coarse) {
                                    gpsError = null
                                    gpsFinished = false
                                    gpsRunning = true
                                    gpsTracker.start()
                                } else gpsPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            }
                        }, modifier=Modifier.weight(1f)) {
                            Text(if (gpsRunning) "Finalizar medição" else "Iniciar caminhada")
                        }
                        OutlinedButton(onClick={
                            if (gpsFinished && gpsMeters >= 2.0) {
                                spacing = gpsMeters.toFloat().coerceIn(2f,200f)
                                gpsError = null
                            } else gpsError = "Finalize uma medição válida de pelo menos 2 metros."
                        }, enabled=gpsFinished && gpsMeters >= 2.0, modifier=Modifier.weight(1f)) { Text("Usar distância") }
                    }
                    gpsError?.let { Text(it, color=MaterialTheme.colorScheme.error, style=MaterialTheme.typography.bodySmall) }
                    SliderRow("Altura de montagem (m)",height,4f..15f){height=it}
                    SliderRow("Altura do poste (m)",pole,4f..15f){pole=it}
                    SliderRow("Comprimento do braço (m)",arm,0.3f..3f){arm=it}
                    SliderRow("Avanço sobre a pista (m)",outreach,0f..3f){outreach=it}
                    SliderRow("Largura da calçada (m)",sidewalk,0f..5f){sidewalk=it}
                    SliderRow("Recuo do meio-fio (m)",offset,0f..2f){offset=it}
                    SliderRow("Canteiro central (m)",median,0f..10f){median=it}
                    Text("Disposição dos postes")
                    SingleChoiceSegmentedButtonRow {
                        listOf(LightingArrangement.UNILATERAL,LightingArrangement.ALTERNATING,LightingArrangement.OPPOSITE).forEachIndexed { i,a ->
                            SegmentedButton(selected=arrangement==a,onClick={arrangement=a},shape=SegmentedButtonDefaults.itemShape(i,3)) { Text(listOf("Unilateral","Alternado","Oposto")[i]) }
                        }
                    }
                    Text("Malha: 25 × 31 pontos. Ajuste em LightingEngine.calculate().",style=MaterialTheme.typography.bodySmall,color=Color.LightGray)
                }
            }
        }
    }
    @Composable private fun SliderRow(label:String,value:Float,range:ClosedFloatingPointRange<Float>,change:(Float)->Unit) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text(label,style=MaterialTheme.typography.bodyMedium); Text("%.2f".format(value),style=MaterialTheme.typography.labelLarge) }
        Slider(value=value,onValueChange=change,valueRange=range)
    }
}
