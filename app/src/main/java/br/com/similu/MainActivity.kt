@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package br.com.similu

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import br.com.similu.gps.GpsDistanceTracker
import br.com.similu.ies.IesParser
import br.com.similu.ies.Photometry
import br.com.similu.photometry.*
import br.com.similu.photometry.Arrangement as LightingArrangement
import br.com.similu.photometry.PolePlacement
import br.com.similu.scene3d.RoadView
import br.com.similu.navigation.SimIluTab
import br.com.similu.navigation.SimIluNavigationLayout
import br.com.similu.navigation.SimIluGlyph
import br.com.similu.comparison.ui.CompareScreen
import br.com.similu.measurement.ui.MeasurementScreen
import br.com.similu.settings.ui.SettingsScreen
import br.com.similu.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlinx.coroutines.withContext

private val PURPLE = Color(0xFF8978FF)
private val AQUA = Color(0xFF42D9D0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); WindowCompat.setDecorFitsSystemWindows(window, false); window.statusBarColor = android.graphics.Color.rgb(10, 16, 32); window.navigationBarColor = android.graphics.Color.rgb(10, 16, 32); WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false; setContent { SimIluApp() } }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable private fun SimIluApp() {
        val settingsRepository = remember { br.com.similu.settings.SettingsRepository(this@MainActivity) }
        val persistedSettings by settingsRepository.settings.collectAsState(initial = br.com.similu.settings.PersistedSettings())
        val systemDark = isSystemInDarkTheme()
        val darkTheme = when (persistedSettings.themeMode) { "Claro" -> false; "Escuro" -> true; else -> systemDark }
        val appColors = if (darkTheme) darkColorScheme(primary = PURPLE, secondary = AQUA, background = Color(0xFF0A1020), surface = Color(0xFF121D31), onBackground = Color(0xFFF3F6FF), onSurface = Color(0xFFF3F6FF), surfaceVariant = Color(0xFF1C2B45), onSurfaceVariant = Color(0xFF9AA9C2)) else lightColorScheme(primary = Color(0xFF5145B8), secondary = Color(0xFF087F79), background = Color(0xFFF5F7FB), surface = Color.White, onBackground = Color(0xFF18212F), onSurface = Color(0xFF18212F), surfaceVariant = Color(0xFFE9EDF4), onSurfaceVariant = Color(0xFF536174))
        var ies by remember { mutableStateOf<Photometry?>(null) }
        var fileName by remember { mutableStateOf("Nenhuma curva IES selecionada") }
        var errorMessage by remember { mutableStateOf<String?>(null) }
        var mf by remember { mutableFloatStateOf(0.8f) }; var flux by remember { mutableFloatStateOf(1f) }
        var tilt by remember { mutableFloatStateOf(0f) }; var azimuth by remember { mutableFloatStateOf(0f) }
        var road by remember { mutableFloatStateOf(7f) }; var spacing by remember { mutableFloatStateOf(30f) }
        var height by remember { mutableFloatStateOf(9f) }; var arm by remember { mutableFloatStateOf(2f) }
        var pole by remember { mutableFloatStateOf(9f) }; var outreach by remember { mutableFloatStateOf(1f) }
        var sidewalk by remember { mutableFloatStateOf(1.5f) }; var offset by remember { mutableFloatStateOf(0.5f) }; var median by remember { mutableFloatStateOf(0f) }
        var arrangement by remember { mutableStateOf(LightingArrangement.UNILATERAL) }; var trafficDirections by remember { mutableIntStateOf(1) }; var lanesPerDirection by remember { mutableIntStateOf(2) }; var polePlacement by remember { mutableStateOf(PolePlacement.LATERAL) }
        var metrics by remember { mutableStateOf<Metrics?>(null) }; var busy by remember { mutableStateOf(false) }
        var resultsStale by remember { mutableStateOf(false) }
        var calculationRequest by remember { mutableIntStateOf(0) }
        var calculationDelay by remember { mutableLongStateOf(2000L) }
        var manualCalculation by remember { mutableStateOf(false) }
        fun requestAutomaticCalculation(delayMs: Long = 2000L) { calculationDelay = delayMs; manualCalculation = false; calculationRequest++ }
        fun markTextEdited() { resultsStale = true }
        var topView by remember { mutableStateOf(false) }; var heat by remember { mutableStateOf(false) }; var refinedGrid by remember { mutableStateOf(false) }; var showMatrix by remember { mutableStateOf(false) }; var selectedTab by remember { mutableStateOf(SimIluTab.SIMULACAO) }; var previewCollapsed by remember { mutableStateOf(false) }; val controlsScrollState = rememberScrollState(); var previousControlsScroll by remember { mutableIntStateOf(0) }
        LaunchedEffect(controlsScrollState.value) { val current = controlsScrollState.value; if (current > previousControlsScroll + 3) previewCollapsed = true else if (current < previousControlsScroll - 3) previewCollapsed = false; previousControlsScroll = current }
        val imeVisible = WindowInsets.isImeVisible
        var roadView by remember { mutableStateOf<RoadView?>(null) }
        LaunchedEffect(imeVisible, roadView, selectedTab) { roadView?.let { if (imeVisible || selectedTab != SimIluTab.SIMULACAO) it.onPause() else it.onResume() } }
        var gpsMeters by remember { mutableDoubleStateOf(0.0) }; var gpsRunning by remember { mutableStateOf(false) }; var gpsDone by remember { mutableStateOf(false) }; var gpsError by remember { mutableStateOf<String?>(null) }
        val tracker = remember { GpsDistanceTracker(this@MainActivity, { gpsMeters = it }, { gpsError = it }) }
        val gpsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants -> if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) { gpsRunning = true; gpsDone = false; tracker.start() } else gpsError = "Permita o acesso à localização." }
        DisposableEffect(Unit) { onDispose { tracker.stop() } }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) lifecycleScope.launch {
                try {
                    val raw = withContext(Dispatchers.IO) { contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: throw IllegalStateException("Não foi possível ler o arquivo.") }
                    ies = withContext(Dispatchers.Default) { IesParser.parse(raw) }; resultsStale = false; requestAutomaticCalculation(2000L); fileName = uri.lastPathSegment?.substringAfterLast("/") ?: "curva.ies"; errorMessage = null
                } catch (e: Exception) { errorMessage = e.message ?: "Falha ao interpretar IES." }
            }
        }
        val config = RoadConfig(roadWidth = road.toDouble(), spacing = spacing.toDouble(), mountingHeight = height.toDouble(), poleHeight = pole.toDouble(), armLength = arm.toDouble(), outreach = outreach.toDouble(), armRise = 0.4, sidewalkWidth = sidewalk.toDouble(), curbOffset = offset.toDouble(), medianWidth = median.toDouble(), arrangement = arrangement, trafficDirections = trafficDirections, lanesPerDirection = lanesPerDirection, polePlacement = polePlacement)
        LaunchedEffect(calculationRequest, manualCalculation) {
            if (ies == null) { busy = false; return@LaunchedEffect }
            val immediate = manualCalculation
            if (!immediate) delay(calculationDelay)
            busy = true
            try {
                val source = ies ?: return@LaunchedEffect
                val calculated = withContext(Dispatchers.Default) {
                    LightingEngine.calculate(source, config, mf.toDouble(), flux.toDouble(), tilt.toDouble(), azimuth.toDouble(), refinedGrid)
                }
                metrics = calculated
                resultsStale = false
                errorMessage = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = e.message ?: "Falha no cálculo."
            } finally {
                busy = false
            }
        }
        MaterialTheme(colorScheme = appColors) {
            SideEffect { window.statusBarColor = appColors.background.toArgb(); window.navigationBarColor = appColors.background.toArgb(); WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = !darkTheme; WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = !darkTheme }
            SimIluNavigationLayout(selectedTab, imeVisible, { selectedTab = it }) {
            if (showMatrix && metrics != null && selectedTab == SimIluTab.SIMULACAO) {
                MatrixDetailScreen(metrics!!, ies, azimuth, refinedGrid, busy, { refinedGrid = it; resultsStale = true; requestAutomaticCalculation(2000L) }, { showMatrix = false })
            } else if (selectedTab == SimIluTab.SIMULACAO) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column { Text("SIMILU", color = MaterialTheme.colorScheme.onSurface, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp); Text("SIMULAÇÃO VIÁRIA", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, letterSpacing = 1.5.sp) }
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(50)) { Text("v${BuildConfig.VERSION_NAME}", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = AQUA, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                    Box(Modifier.fillMaxWidth().then(if (imeVisible) Modifier.height(0.dp) else if (previewCollapsed) Modifier.height(56.dp) else Modifier.weight(0.47f).heightIn(min = 220.dp)).padding(12.dp).clipToBounds()) {
                        AndroidView(factory = { context -> RoadView(context).also { roadView = it } }, modifier = Modifier.fillMaxSize(), update = { view -> view.setMetrics(metrics); view.setGeometry(road, spacing, height, arm, pole, outreach, sidewalk, offset, median, arrangement.ordinal, lanesPerDirection, trafficDirections, polePlacement.ordinal); view.setDisplayMode(topView, heat); view.setThemeDark(darkTheme) })
                        Row(Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)).clickable { previewCollapsed = !previewCollapsed }.padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(if (previewCollapsed) "PRÉ-VISUALIZAÇÃO 3D  ·  ${road.toUi()} m • ${spacing.toUi()} m • ${height.toUi()} m" else "PRÉ-VISUALIZAÇÃO 3D  ·  ${road.toUi()} m pista • ${spacing.toUi()} m vão • ${height.toUi()} m altura", color = MaterialTheme.colorScheme.onSurface, fontSize = 10.sp, fontWeight = FontWeight.Bold); if (previewCollapsed) Text("  ↑", color = AQUA, fontSize = 12.sp) }
                        Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ModeChip(if (topView) "3D" else "2D", topView) { topView = !topView }; ModeChip(if (heat) "Lux" else "Cena", heat) { heat = !heat }
                        }
                        if (heat && metrics != null) {
                            Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), color = Color(0xCC101827), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color(0x5542D9D0))) {
                                Row(Modifier.padding(horizontal = 5.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                    val stops = listOf(0xFF000000.toInt(),0xFF7A00B8.toInt(),0xFF001AFF.toInt(),0xFF00D9FF.toInt(),0xFF00C71F.toInt(),0xFFFFF200.toInt(),0xFFFF6B00.toInt(),0xFFE60000.toInt(),0xFFFFFFFF.toInt())
                                    val labels = listOf("0","1,25","2,5","3,75","5","6,25","7,5","8,75","≥10")
                                    stops.forEachIndexed { i, color -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.width(18.dp).height(6.dp).background(Color(color), RoundedCornerShape(2.dp))); Text(labels[i], color = Color.White, fontSize = 7.sp) } }
                                }
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(controlsScrollState).imePadding().padding(horizontal = 14.dp).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) { Text("Projeto luminotécnico", color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold); Text("Configure a via e execute a análise", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
                            AssistChip(onClick = {}, enabled = false, label = { Text(if (ies == null) "Aguardando IES" else if (busy) "Calculando…" else if (resultsStale) "Pendente • Simular" else "Resultados atualizados") })
                        }
                        metrics?.let { m -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (resultsStale) Text("Resultados desatualizados – toque em Simular", color = Color(0xFFFFC66D), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = if (resultsStale) 0.38f else 1f }) { MetricPanel(m) }; OutlinedButton(onClick = { showMatrix = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = AQUA), border = BorderStroke(1.dp, AQUA), shape = RoundedCornerShape(11.dp)) { Text("Ver matriz detalhada e resultados") } } }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(17.dp), border = BorderStroke(1.dp, Color(0xFF283A59))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) { SimIluGlyph(0, AQUA); Spacer(Modifier.width(8.dp)); Text("Luminária e fotometria", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) }
                                Text(fileName, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Selecionar arquivo .IES") }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumericField("MF", mf, Modifier.weight(1f), 0.01f..1.5f) { mf = it; markTextEdited() }; NumericField("Escala de fluxo", flux, Modifier.weight(1f), 0.01f..3f) { flux = it; markTextEdited() } }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumericField("Tilt (°)", tilt, Modifier.weight(1f), -90f..90f) { tilt = it; markTextEdited() }; Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    NumericField("Rotação (°)", azimuth, Modifier.fillMaxWidth(), 0f..359f) { azimuth = it; markTextEdited() }
                                    OutlinedButton(onClick = { requestAutomaticCalculation(300L); azimuth = when (azimuth.toInt()) { 0 -> 90f; 90 -> 180f; 180 -> 270f; else -> 0f } }, modifier = Modifier.fillMaxWidth()) { Text("Girar luminária 90° • ${azimuth.toInt()}°") }
                                } }
                            }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(17.dp), border = BorderStroke(1.dp, Color(0xFF283A59))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) { SimIluGlyph(3, PURPLE); Spacer(Modifier.width(8.dp)); Text("Geometria da via", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) }
                                Text("Arraste o controle ou digite diretamente o valor.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                GeometryControl("Largura da pista", road, 4f..20f, "m", { road = it; requestAutomaticCalculation() }, { road = it; markTextEdited() })
                                GeometryControl("Vão entre postes", spacing, 2f..200f, "m", { spacing = it; requestAutomaticCalculation() }, { spacing = it; markTextEdited() })
                                GeometryControl("Altura de montagem", height, 4f..20f, "m", { height = it; requestAutomaticCalculation() }, { height = it; markTextEdited() })
                                GeometryControl("Comprimento do braço", arm, 0.3f..5f, "m", { arm = it; requestAutomaticCalculation() }, { arm = it; markTextEdited() })
                                Text("Disposição dos postes", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(LightingArrangement.UNILATERAL to "Unilateral", LightingArrangement.ALTERNATING to "Alternada", LightingArrangement.OPPOSITE to "Oposta").forEach { (v, label) -> FilterChip(selected = arrangement == v, onClick = { arrangement = v; requestAutomaticCalculation() }, label = { Text(label) }) }
                                }
                                Text("Sentidos de circulação", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = trafficDirections == 1, onClick = { trafficDirections = 1; polePlacement = PolePlacement.LATERAL; requestAutomaticCalculation() }, label = { Text("Mão única") })
                                    FilterChip(selected = trafficDirections == 2, onClick = { trafficDirections = 2; requestAutomaticCalculation() }, label = { Text("Mão dupla") })
                                }
                                Text("Faixas de rolamento por sentido", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    (1..4).forEach { n -> FilterChip(selected = lanesPerDirection == n, onClick = { lanesPerDirection = n; requestAutomaticCalculation() }, label = { Text(n.toString() + if (n == 1) " faixa" else " faixas") }) }
                                }
                                Text("Posicionamento do posteamento", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = polePlacement == PolePlacement.LATERAL, onClick = { polePlacement = PolePlacement.LATERAL; requestAutomaticCalculation() }, label = { Text("Lateral") })
                                    FilterChip(selected = polePlacement == PolePlacement.CENTRAL, onClick = { polePlacement = PolePlacement.CENTRAL; trafficDirections = 2; if (median < 0.8f) median = 2f; requestAutomaticCalculation() }, label = { Text("Central") })
                                    FilterChip(selected = polePlacement == PolePlacement.BOTH, onClick = { polePlacement = PolePlacement.BOTH; trafficDirections = 2; if (median < 0.8f) median = 2f; requestAutomaticCalculation() }, label = { Text("Lateral + central") })
                                }
                                if (polePlacement != PolePlacement.LATERAL && (median < 0.8f || trafficDirections != 2)) {
                                    Text(if (trafficDirections != 2) "O posteamento central exige via de mão dupla e canteiro central." else "Para posteamento central, configure um canteiro com largura suficiente (recomendado a partir de 0,8 m).", color = Color(0xFFFFC66D), fontSize = 10.sp)
                                }
                            }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(17.dp), border = BorderStroke(1.dp, Color(0xFF283A59))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Parâmetros complementares", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold); Text("Somente digitação • valores padrão editáveis", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumericField("Altura do poste (m)", pole, Modifier.weight(1f), 1f..30f) { pole = it; markTextEdited() }; NumericField("Avanço (m)", outreach, Modifier.weight(1f), 0f..6f) { outreach = it; markTextEdited() } }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumericField("Calçada (m)", sidewalk, Modifier.weight(1f), 0f..10f) { sidewalk = it; markTextEdited() }; NumericField("Recuo (m)", offset, Modifier.weight(1f), 0f..5f) { offset = it; markTextEdited() } }
                                NumericField("Canteiro central (m)", median, Modifier.fillMaxWidth(), 0f..20f) { median = it; markTextEdited() }
                                OutlinedButton(onClick = { val fine = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; val coarse = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED; if (gpsRunning) { tracker.stop(); gpsRunning = false; gpsDone = true } else if (fine || coarse) { gpsRunning = true; gpsDone = false; tracker.start() } else gpsPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, modifier = Modifier.fillMaxWidth()) { Text(if (gpsRunning) "Finalizar caminhada • " + "%.1f".format(gpsMeters) + " m" else "Medir vão entre postes por GPS") }
                                if (gpsDone && gpsMeters >= 2.0) TextButton(onClick = { spacing = gpsMeters.toFloat().coerceIn(2f, 200f); gpsDone = false }) { Text("Aplicar distância medida ao vão") }
                                gpsError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                            }
                        }
                        errorMessage?.let { Text(it, color = Color(0xFFFF8A8A), fontSize = 12.sp) }
                        if (ies != null) OutlinedButton(onClick = { manualCalculation = true; calculationRequest++; resultsStale = true }, modifier = Modifier.fillMaxWidth(), enabled = ies != null) { Text(if (busy) "Recalcular agora" else "Simular") }
                        Text("Ferramenta de apoio técnico. Resultados dependem da qualidade da curva IES e das premissas adotadas.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                    }
                }
            } else if (selectedTab == SimIluTab.COMPARAR) {
                CompareScreen(config, tilt.toDouble(), refinedGrid, { selectedTab = SimIluTab.SIMULACAO })
            } else if (selectedTab == SimIluTab.MEDICAO) {
                MeasurementScreen()
            } else {
                SettingsScreen()
            }
            }
        }
    }

    @Composable private fun MatrixDetailScreen(m: Metrics, ies: Photometry?, rotation: Float, refined: Boolean, busy: Boolean, onRefined: (Boolean) -> Unit, onBack: () -> Unit) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("‹ Voltar", color = AQUA) }
                Spacer(Modifier.width(8.dp))
                Column { Text("Matriz de iluminância", color = MaterialTheme.colorScheme.onSurface, fontSize = 19.sp, fontWeight = FontWeight.Bold); Text("Distribuição detalhada • lux", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp) }
            }
            MetricPanel(m)
            if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = AQUA); Text("Atualizando a malha… a matriz anterior permanece visível.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp) }
            if (ies != null) PolarPhotometryChart(ies)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(15.dp), border = BorderStroke(1.dp, Color(0xFF283A59))) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("MALHA DETALHADA • POR SENTIDO DE CIRCULAÇÃO", color = AQUA, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text(if (refined) "Malha refinada de visualização (" + m.nx + " × " + m.ny + "); não substitui a malha normativa." else m.nx.toString() + " pontos transversais × " + m.ny + " pontos longitudinais (" + (if (m.directionLabels.distinct().size > 1) "10 por sentido" else "um sentido") + ").", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("Malha refinada", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp); Switch(checked = refined, onCheckedChange = onRefined) }
                    Text("Matriz de iluminância (lux)", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    MatrixTable(m)
                    Text("Linhas: posições longitudinais • Colunas: posições transversais • cores relativas ao mínimo e máximo da matriz.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                }
            }
            Text("Em = iluminância média • Emin = menor valor • Emax = maior valor • U₀ = Emin/Em.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        }
    }

    @Composable private fun ModeChip(label: String, selected: Boolean, click: () -> Unit) { Surface(onClick = click, color = if (selected) PURPLE else Color(0xCC0A1020), shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Color(0x5542D9D0))) { Text(label, Modifier.padding(horizontal = 11.dp, vertical = 7.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = 10.sp, fontWeight = FontWeight.Bold) } }

    @Composable private fun GeometryControl(label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String, sliderChange: (Float) -> Unit, textChange: (Float) -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp); OutlinedTextField(value = value.toUi(), onValueChange = { it.replace(",", ".").toFloatOrNull()?.let { v -> textChange(v.coerceIn(range.start, range.endInclusive)) } }, modifier = Modifier.width(100.dp), singleLine = true, textStyle = MaterialTheme.typography.labelLarge.copy(color = AQUA), suffix = { Text(unit, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(8.dp)) }
            Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = sliderChange, valueRange = range)
        }
    }

    @Composable private fun NumericField(label: String, value: Float, modifier: Modifier, range: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) {
        OutlinedTextField(value = value.toUi(), onValueChange = { it.replace(",", ".").toFloatOrNull()?.let { v -> change(v.coerceIn(range.start, range.endInclusive)) } }, modifier = modifier, label = { Text(label, fontSize = 10.sp) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), textStyle = MaterialTheme.typography.bodyMedium.copy(color = AQUA), shape = RoundedCornerShape(9.dp))
    }

    @Composable private fun PolarPhotometryChart(ies: Photometry) {
        val chartText = MaterialTheme.colorScheme.onSurface
        val chartMuted = MaterialTheme.colorScheme.onSurfaceVariant
        val polarPlot = remember(ies) {
            val flux = ies.effectiveFluxLumens().coerceAtLeast(1.0)
            val planes = listOf(0.0, 180.0, 90.0, 270.0)
            val curves = planes.map { c -> (0..180).map { g -> ies.intensity(c, g.toDouble()) * 1000.0 / flux } }
            val peak = curves.flatten().maxOrNull() ?: 0.0
            Pair(maxOf(1400.0, kotlin.math.ceil(peak / 200.0) * 200.0), curves)
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(15.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CURVA FOTOMÉTRICA POLAR", color = chartText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text("Intensidade luminosa normalizada • cd/klm", color = chartMuted, fontSize = 10.sp)
                Text("Fluxo por luminária: %.0f lm%s".format(java.util.Locale.US, ies.effectiveFluxLumens(), if (ies.lumensPerLamp < 0.0) " (integrado das candelas)" else ""), color = Color(0xFF526170), fontSize = 10.sp)
                Canvas(Modifier.fillMaxWidth().height(330.dp)) {
                    val w = size.width
                    val h = size.height
                    val cx = w / 2f
                    val cy = 24.dp.toPx()
                    val radius = min(w / 2f - 38.dp.toPx(), h - 58.dp.toPx()).coerceAtLeast(1f)
                    val scale = polarPlot.first
                    val ringColor = Color(0xFFB8C1CC)
                    val axisColor = Color(0xFF66717D)
                    val native = drawContext.canvas.nativeCanvas
                    val save = native.save()
                    native.clipRect(0f, 0f, w, h)
                    for (value in 200..scale.toInt() step 200) {
                        val r = radius * (value / scale).toFloat()
                        drawCircle(ringColor, r, androidx.compose.ui.geometry.Offset(cx, cy), style = Stroke(0.8.dp.toPx()))
                    }
                    for (angle in 0..180 step 15) {
                        val a = Math.toRadians(angle.toDouble())
                        val x = cx + radius * kotlin.math.sin(a).toFloat()
                        val y = cy + radius * kotlin.math.cos(a).toFloat()
                        drawLine(axisColor.copy(alpha = 0.65f), androidx.compose.ui.geometry.Offset(cx, cy), androidx.compose.ui.geometry.Offset(x, y), 0.75.dp.toPx())
                    }
                    drawCircle(Color(0xFF374151), 2.dp.toPx(), androidx.compose.ui.geometry.Offset(cx, cy))
                    fun plot(curveIndex: Int, left: Boolean, color: Color) {
                        val path = Path()
                        for (gamma in 0..180) {
                            val cdKlm = polarPlot.second[curveIndex][gamma]
                            val r = (cdKlm / scale).coerceIn(0.0, 1.0) * radius
                            val a = Math.toRadians(gamma.toDouble())
                            val sign = if (left) -1f else 1f
                            val x = cx + sign * (r * kotlin.math.sin(a)).toFloat()
                            val y = cy + (r * kotlin.math.cos(a)).toFloat()
                            if (gamma == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color, style = Stroke(2.2.dp.toPx()))
                    }
                    plot(0, false, Color(0xFFD32F2F))
                    plot(1, true, Color(0xFFD32F2F))
                    plot(2, false, Color(0xFF1565C0))
                    plot(3, true, Color(0xFF1565C0))
                    val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = chartText.toArgb()
                        textSize = 9.dp.toPx()
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    val ringPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.rgb(48, 57, 66)
                        textSize = 9.dp.toPx()
                        textAlign = android.graphics.Paint.Align.LEFT
                    }
                    for (angle in 15..105 step 15) {
                        val a = Math.toRadians(angle.toDouble())
                        val lx = cx + (radius + 13.dp.toPx()) * kotlin.math.sin(a).toFloat()
                        val ly = cy + (radius + 13.dp.toPx()) * kotlin.math.cos(a).toFloat()
                        native.drawText("$angle°", lx, ly + 3.dp.toPx(), labelPaint)
                        native.drawText("$angle°", 2f * cx - lx, ly + 3.dp.toPx(), labelPaint)
                    }
                    for (value in 200..scale.toInt() step 200) {
                        val r = radius * (value / scale).toFloat()
                        native.drawText(value.toString(), cx + 4.dp.toPx(), cy - r + 10.dp.toPx(), ringPaint)
                    }
                    native.restoreToCount(save)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.width(22.dp).height(3.dp).background(Color(0xFFD32F2F)))
                        Text("C0–C180", color = chartText, fontSize = 10.sp)
                    }
                    Spacer(Modifier.width(22.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.width(22.dp).height(3.dp).background(Color(0xFF1565C0)))
                        Text("C90–C270", color = Color(0xFF263238), fontSize = 10.sp)
                    }
                }
                Text("Escala radial: 200 cd/klm por círculo.", color = chartMuted, fontSize = 9.sp)
            }
        }
    }

    @Composable private fun MatrixTable(m: Metrics) {
        val sharedXScroll = rememberScrollState()
        val cellWidth = if (m.nx > 10) 42.dp else 54.dp
        val low = m.minimum.coerceAtLeast(0.0)
        val high = m.maximum.coerceAtLeast(low + 0.001)
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            item(key = "matrix-header") {
                Row(Modifier.horizontalScroll(sharedXScroll), verticalAlignment = Alignment.CenterVertically) {
                    MatrixLabelCell("Y / X", 64.dp, 30.dp, true)
                    for (ix in 0 until m.nx) {
                        val x = m.xCoordinates.getOrNull(ix) ?: ix.toDouble()
                        MatrixLabelCell("%.2f".format(java.util.Locale.US, x), cellWidth, 30.dp, false)
                    }
                }
            }
            items(m.ny, key = { "matrix-row-" + it }) { iy ->
                val y = m.yCoordinates.getOrNull(iy) ?: iy.toDouble()
                val direction = m.directionLabels.getOrNull(iy).orEmpty()
                Row(Modifier.horizontalScroll(sharedXScroll), verticalAlignment = Alignment.CenterVertically) {
                    MatrixLabelCell((if (direction.isNotBlank()) direction + " " else "") + "%.2f".format(java.util.Locale.US, y), 64.dp, 34.dp, true)
                    Canvas(Modifier.width(cellWidth * m.nx).height(34.dp)) {
                        val cw = cellWidth.toPx()
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.WHITE
                            textAlign = android.graphics.Paint.Align.CENTER
                            textSize = (if (m.nx > 10) 8 else 10).dp.toPx()
                            typeface = android.graphics.Typeface.DEFAULT_BOLD
                        }
                        for (ix in 0 until m.nx) {
                            val value = m.valueAt(ix, iy)
                            val t = ((value - low) / (high - low)).toFloat().coerceIn(0f, 1f)
                            val cell = androidx.compose.ui.graphics.lerp(Color(0xFF253B8F), Color(0xFFFFC247), t)
                            drawRect(cell, topLeft = androidx.compose.ui.geometry.Offset(ix * cw, 0f), size = androidx.compose.ui.geometry.Size(cw - 2.dp.toPx(), size.height))
                            drawContext.canvas.nativeCanvas.drawText("%.1f".format(java.util.Locale.US, value), ix * cw + cw / 2f, size.height / 2f + 3.dp.toPx(), paint)
                        }
                    }
                }
            }
        }
        Text("X: coordenada transversal local de cada pista • Y: posição longitudinal do trecho. Valores em lux.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
    }

    @Composable private fun MatrixLabelCell(label: String, width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, accent: Boolean) {
        Canvas(Modifier.width(width).height(height)) {
            drawRoundRect(Color(0xFF1C2B45))
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = if (accent) android.graphics.Color.rgb(66, 217, 208) else android.graphics.Color.WHITE
                textSize = if (accent) 8.dp.toPx() else 8.dp.toPx()
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = if (accent) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            }
            drawContext.canvas.nativeCanvas.drawText(label, size.width / 2f, size.height / 2f + 3.dp.toPx(), paint)
        }
    }

    @Composable private fun MetricPanel(m: Metrics) {
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF172A3B)), shape = RoundedCornerShape(15.dp), border = BorderStroke(1.dp, Color(0xFF2E6570))) {
            Column(Modifier.padding(12.dp)) { Text("RESULTADO DA SIMULAÇÃO", color = AQUA, fontSize = 10.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(7.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Metric("Em", m.average, true); Metric("Emin", m.minimum, true); Metric("Emax", m.maximum, true); Metric("U₀", m.uniformity, false) } }
        }
    }
    @Composable private fun Metric(label: String, value: Double, lux: Boolean) { Column { Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp); Text(if (lux) "%.1f".format(value) else "%.3f".format(value), color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold); if (lux) Text("lux", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp) } }
    private fun Float.toUi() = String.format(java.util.Locale.US, "%.1f", this)
}