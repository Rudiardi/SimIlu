@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package br.com.similu
import br.com.similu.ui.SimIluActionButton
import br.com.similu.ui.SimIluIconButton
import br.com.similu.ui.SimIluChip
import br.com.similu.ui.SimIluEmphasis
import br.com.similu.ui.SimIluSegmentedBar
import br.com.similu.ui.SimIluSegmentOption
import br.com.similu.ui.theme.SimIluNumericTextStyle
import br.com.similu.ui.theme.SimIluTypography
import br.com.similu.ui.theme.SimIluShapes
import br.com.similu.ui.theme.SimIluSeriesA
import br.com.similu.ui.theme.SimIluSeriesB
import br.com.similu.ui.theme.simIluColorScheme

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.animation.animateContentSize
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
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import br.com.similu.gps.GpsDistanceTracker
import br.com.similu.ies.IesParser
import br.com.similu.ies.DidacticPhotometry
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); WindowCompat.setDecorFitsSystemWindows(window, false); window.statusBarColor = android.graphics.Color.rgb(10, 16, 32); window.navigationBarColor = android.graphics.Color.rgb(10, 16, 32); WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false; setContent { SimIluApp() } }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable private fun SimIluApp() {
        val settingsRepository = remember { br.com.similu.settings.SettingsRepository(this@MainActivity) }
        val persistedSettings by settingsRepository.settings.collectAsState(initial = br.com.similu.settings.PersistedSettings())
        val systemDark = isSystemInDarkTheme()
        val darkTheme = when (persistedSettings.themeMode) { "Claro" -> false; "Escuro" -> true; else -> systemDark }
        val appColors = simIluColorScheme(darkTheme)
        var ies by remember { mutableStateOf<Photometry?>(null) }
        var fileName by remember { mutableStateOf("Nenhuma curva IES selecionada") }
        var errorMessage by remember { mutableStateOf<String?>(null) }
        var mf by remember { mutableFloatStateOf(0.8f) }; var flux by remember { mutableFloatStateOf(1f) }
        var tilt by remember { mutableFloatStateOf(0f) }; var azimuth by remember { mutableFloatStateOf(90f) }
        var road by remember { mutableFloatStateOf(7f) }; var spacing by remember { mutableFloatStateOf(30f) }
        var height by remember { mutableFloatStateOf(9f) }; var arm by remember { mutableFloatStateOf(2f) }
        var pole by remember { mutableFloatStateOf(9f) }; var outreach by remember { mutableFloatStateOf(1f) }
        var sidewalk by remember { mutableFloatStateOf(1.5f) }; var offset by remember { mutableFloatStateOf(0.5f) }; var median by remember { mutableFloatStateOf(0f) }
        var arrangement by remember { mutableStateOf(LightingArrangement.UNILATERAL) }; var trafficDirections by remember { mutableIntStateOf(1) }; var lanesPerDirection by remember { mutableIntStateOf(2) }; var polePlacement by remember { mutableStateOf(PolePlacement.LATERAL) }
        var metrics by remember { mutableStateOf<Metrics?>(null) }; var busy by remember { mutableStateOf(false) }
        var resultsStale by remember { mutableStateOf(false) }
        var calculationRequest by remember { mutableIntStateOf(0) }
        var calculationDelay by remember { mutableLongStateOf(br.com.similu.settings.normalCalculationDelayMs(persistedSettings)) }
        var manualCalculation by remember { mutableStateOf(false) }
        fun requestAutomaticCalculation(delayMs: Long? = null) {
            calculationDelay = delayMs ?: br.com.similu.settings.normalCalculationDelayMs(persistedSettings)
            manualCalculation = false
            calculationRequest++
        }
        fun markTextEdited() {
            resultsStale = true
            requestAutomaticCalculation(br.com.similu.settings.normalCalculationDelayMs(persistedSettings))
        }
        var selectedDidactic by remember { mutableStateOf<String?>(null) }; var topView by remember { mutableStateOf(false) }; var heat by remember { mutableStateOf(false) }; var heatScaleMaxLux by remember { mutableFloatStateOf(10f) }; var heatScaleExpanded by remember { mutableStateOf(false) }; var heatScaleDraft by remember { mutableStateOf("10,0") }; var refinedGrid by remember { mutableStateOf(false) }; var showMatrix by remember { mutableStateOf(false) }; var selectedTab by remember { mutableStateOf(SimIluTab.SIMULACAO) }
        val controlsScrollState = rememberScrollState()
        val density = LocalDensity.current
        val previewHeight = 280.dp
        val previewHeightPx = with(density) { previewHeight.toPx() }
        val previewCoverPx = remember { mutableFloatStateOf(0f) }
        val previewNestedScroll = remember(previewHeightPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val old = previewCoverPx.floatValue
                    val next = (old - available.y).coerceIn(0f, previewHeightPx)
                    previewCoverPx.floatValue = next
                    return Offset(0f, old - next)
                }
            }
        }
        val imeVisible = WindowInsets.isImeVisible
        var roadView by remember { mutableStateOf<RoadView?>(null) }
        val heatScaleFocusManager = LocalFocusManager.current
        val commitHeatScale = {
            val parsed = heatScaleDraft.trim().replace(",", ".").toFloatOrNull()
            if (parsed != null) {
                val normalized = parsed.coerceIn(0.1f, 10000f)
                heatScaleMaxLux = normalized
                roadView?.setDisplayMode(topView, heat, normalized)
            }
            heatScaleDraft = heatScaleMaxLux.toUi()
            heatScaleExpanded = false
            heatScaleFocusManager.clearFocus()
        }
        LaunchedEffect(roadView, selectedTab, previewHeightPx) {
            snapshotFlow { previewCoverPx.floatValue < previewHeightPx - 1f }
                .collect { previewVisible ->
                    roadView?.setRenderingEnabled(selectedTab == SimIluTab.SIMULACAO && previewVisible)
                }
        }
        var gpsMeters by remember { mutableDoubleStateOf(0.0) }; var gpsRunning by remember { mutableStateOf(false) }; var gpsDone by remember { mutableStateOf(false) }; var gpsError by remember { mutableStateOf<String?>(null) }
        val tracker = remember { GpsDistanceTracker(this@MainActivity, { gpsMeters = it }, { gpsError = it }) }
        val gpsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants -> if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) { gpsRunning = true; gpsDone = false; tracker.start() } else gpsError = "Permita o acesso à localização." }
        DisposableEffect(Unit) { onDispose { tracker.stop() } }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) lifecycleScope.launch {
                try {
                    val raw = withContext(Dispatchers.IO) { contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: throw IllegalStateException("Não foi possível ler o arquivo.") }
                    ies = withContext(Dispatchers.Default) { IesParser.parse(raw) }; selectedDidactic = null; resultsStale = false; requestAutomaticCalculation(); fileName = uri.lastPathSegment?.substringAfterLast("/") ?: "curva.ies"; errorMessage = null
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
        MaterialTheme(colorScheme = appColors, typography = SimIluTypography, shapes = SimIluShapes) {
            SideEffect { window.statusBarColor = appColors.background.toArgb(); window.navigationBarColor = appColors.background.toArgb(); WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = !darkTheme; WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = !darkTheme }
            SimIluNavigationLayout(selectedTab, imeVisible, { selectedTab = it }) {
            if (showMatrix && metrics != null && selectedTab == SimIluTab.SIMULACAO) {
                MatrixDetailScreen(metrics!!, ies, azimuth, refinedGrid, busy, { refinedGrid = it; resultsStale = true; requestAutomaticCalculation() }, { showMatrix = false })
            } else if (selectedTab == SimIluTab.SIMULACAO) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column { Text("SIMILU", color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp, fontWeight = FontWeight.SemiBold); Text("SIMULAÇÃO VIÁRIA", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize, letterSpacing = 12.sp) }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds().nestedScroll(previewNestedScroll)) {
                    Box(Modifier.fillMaxWidth().height(previewHeight).align(Alignment.TopCenter).padding(12.dp).clipToBounds()) {
                        AndroidView(factory = { context -> RoadView(context).also { roadView = it } }, modifier = Modifier.fillMaxSize(), update = { view -> view.setMetrics(metrics); view.setGeometry(road, spacing, height, arm, pole, outreach, sidewalk, offset, median, arrangement.ordinal, lanesPerDirection, trafficDirections, polePlacement.ordinal); view.setDisplayMode(topView, heat, heatScaleMaxLux); view.setThemeDark(darkTheme) }, onRelease = { view -> view.shutdown(); if (roadView === view) roadView = null })
                        Column(
                            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    "PRÉVIA 3D • ${road.toUi()} m • ${spacing.toUi()} m • ${height.toUi()} m",
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                SimIluIconButton(if (topView) 12 else 13, "Alternar vista 2D e 3D", { topView = !topView }, topView)
                                SimIluIconButton(20, "Alternar Cena e Lux", { heat = !heat }, heat)
                                SimIluIconButton(14, "Ajustar enquadramento", { roadView?.resetCamera() })
                            }
                        }
                        if (heat && metrics != null) {
                            Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                                Column(Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 9.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    if (heatScaleExpanded) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = heatScaleDraft,
                                                onValueChange = { heatScaleDraft = it },
                                                modifier = Modifier.weight(1f),
                                                label = { Text("Máximo") },
                                                suffix = { Text("lx") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                                keyboardActions = KeyboardActions(onDone = { commitHeatScale() }),
                                                textStyle = SimIluNumericTextStyle.copy(color = MaterialTheme.colorScheme.primary),
                                                shape = MaterialTheme.shapes.medium
                                            )
                                            TextButton(onClick = { commitHeatScale() }) {
                                                Text("✓", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            if (heatScaleExpanded) {
                                                heatScaleDraft = heatScaleMaxLux.toUi()
                                                heatScaleExpanded = false
                                                heatScaleFocusManager.clearFocus()
                                            } else {
                                                heatScaleDraft = heatScaleMaxLux.toUi()
                                                heatScaleExpanded = true
                                            }
                                        },
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val stops = listOf(0xFF000000.toInt(),0xFF7A00B8.toInt(),0xFF001AFF.toInt(),0xFF00D9FF.toInt(),0xFF00C71F.toInt(),0xFFFFF200.toInt(),0xFFFF6B00.toInt(),0xFFE60000.toInt(),0xFFFFFFFF.toInt())
                                        val labels = (0..8).map { i -> if (i == 8) "≥" + heatScaleMaxLux.toUi() else (heatScaleMaxLux * i / 8f).toUi() }
                                        stops.forEachIndexed { i, color ->
                                            Column(
                                                Modifier.weight(1f).heightIn(min = 34.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Box(
                                                    Modifier.size(15.dp)
                                                        .background(Color(color), RoundedCornerShape(2.dp))
                                                )
                                                Text(
                                                    labels[i],
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontSize = 10.sp,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Text("↑", Modifier.padding(start = 2.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().fillMaxHeight()
                            .offset { androidx.compose.ui.unit.IntOffset(0, (previewHeightPx - previewCoverPx.floatValue).roundToInt()) }
                            .background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.medium)
                            .verticalScroll(controlsScrollState)
                            .imePadding()
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 4.dp)
                            .width(32.dp).height(4.dp)
                            .background(MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) { Text("Projeto luminotécnico", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.titleLarge.fontSize, fontWeight = FontWeight.SemiBold) }
                            AssistChip(onClick = {}, enabled = false, label = { Text(if (ies == null) "Aguardando IES" else if (busy) "Calculando…" else if (resultsStale) "Pendente • Simular" else "Resultados atualizados") })
                        }
                        metrics?.let { m -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (resultsStale) Text("Resultados desatualizados – toque em Simular", color = MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.bodySmall.fontSize, fontWeight = FontWeight.SemiBold)
                            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = if (resultsStale) 0.38f else 1f }) { MetricPanel(m) }; SimIluActionButton(5, "Ver matriz detalhada e resultados", { showMatrix = true }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth()) } }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) { SimIluGlyph(0, MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp)); Text("Luminária e fotometria", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold) }
                                Text(fileName, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                                SimIluActionButton(18, "Importar IES / LDT", { picker.launch(arrayOf("*/*")) }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth())
                                Text("Exemplos sintéticos • didáticos", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(selected = selectedDidactic == "Viária", onClick = {
                                        selectedDidactic = "Viária"; ies = DidacticPhotometry.roadAsymmetric()
                                        fileName = "Viária assimétrica — DIDÁTICA"; resultsStale = true
                                        requestAutomaticCalculation(); errorMessage = null
                                    }, label = { Text("Viária") })
                                    FilterChip(selected = selectedDidactic == "Circular", onClick = {
                                        selectedDidactic = "Circular"; ies = DidacticPhotometry.circularSymmetric()
                                        fileName = "Simétrica circular — DIDÁTICA"; resultsStale = true
                                        requestAutomaticCalculation(); errorMessage = null
                                    }, label = { Text("Circular") })
                                    FilterChip(selected = selectedDidactic == "Downlight", onClick = {
                                        selectedDidactic = "Downlight"; ies = DidacticPhotometry.downlight()
                                        fileName = "Downlight — DIDÁTICA"; resultsStale = true
                                        requestAutomaticCalculation(); errorMessage = null
                                    }, label = { Text("Downlight") })
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumericField("MF", mf, Modifier.weight(1f), 0.01f..1.5f) { mf = it; markTextEdited() }; NumericField("Escala de fluxo", flux, Modifier.weight(1f), 0.01f..3f) { flux = it; markTextEdited() } }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumericField("Tilt (°)", tilt, Modifier.weight(1f), -90f..90f) { tilt = it; markTextEdited() }; Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    NumericField("Rotação (°)", azimuth, Modifier.fillMaxWidth(), 0f..359f) { azimuth = it; markTextEdited() }
                                    SimIluActionButton(16, "Girar 90°", { requestAutomaticCalculation(br.com.similu.settings.rotationCalculationDelayMs(persistedSettings)); azimuth = when (azimuth.toInt()) { 0 -> 90f; 90 -> 180f; 180 -> 270f; else -> 0f } }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth())
                                } }
                            }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) { SimIluGlyph(3, MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp)); Text("Geometria da via", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold) }
                                Text("Arraste o controle ou digite diretamente o valor.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                                GeometryControl("Largura da pista", road, 4f..20f, "m", { road = it; requestAutomaticCalculation() }, { road = it; markTextEdited() })
                                GeometryControl("Vão entre postes", spacing, 2f..200f, "m", { spacing = it; requestAutomaticCalculation() }, { spacing = it; markTextEdited() })
                                GeometryControl("Altura de montagem", height, 4f..20f, "m", { height = it; requestAutomaticCalculation() }, { height = it; markTextEdited() })
                                GeometryControl("Comprimento do braço", arm, 0.3f..5f, "m", { arm = it; requestAutomaticCalculation() }, { arm = it; markTextEdited() })
                                Text("Disposição dos postes", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(LightingArrangement.UNILATERAL to "Unilateral", LightingArrangement.ALTERNATING to "Alternada", LightingArrangement.OPPOSITE to "Oposta").forEach { (v, label) -> FilterChip(selected = arrangement == v, onClick = { arrangement = v; requestAutomaticCalculation() }, label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }) }
                                }
                                Text("Sentidos de circulação", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = trafficDirections == 1, onClick = { trafficDirections = 1; polePlacement = PolePlacement.LATERAL; requestAutomaticCalculation() }, label = { Text("Mão única", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
                                    FilterChip(selected = trafficDirections == 2, onClick = { trafficDirections = 2; requestAutomaticCalculation() }, label = { Text("Mão dupla", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
                                }
                                Text("Faixas de rolamento por sentido", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    (1..4).forEach { n -> FilterChip(selected = lanesPerDirection == n, onClick = { lanesPerDirection = n; requestAutomaticCalculation() }, label = { Text(n.toString() + if (n == 1) " faixa" else " faixas", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }) }
                                }
                                Text("Posicionamento do posteamento", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = polePlacement == PolePlacement.LATERAL, onClick = { polePlacement = PolePlacement.LATERAL; requestAutomaticCalculation() }, label = { Text("Lateral", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
                                    FilterChip(selected = polePlacement == PolePlacement.CENTRAL, onClick = { polePlacement = PolePlacement.CENTRAL; trafficDirections = 2; if (median < 0.8f) median = 2f; requestAutomaticCalculation() }, label = { Text("Central", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
                                    FilterChip(selected = polePlacement == PolePlacement.BOTH, onClick = { polePlacement = PolePlacement.BOTH; trafficDirections = 2; if (median < 0.8f) median = 2f; requestAutomaticCalculation() }, label = { Text("Lateral + central", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
                                }
                                if (polePlacement != PolePlacement.LATERAL && (median < 0.8f || trafficDirections != 2)) {
                                    Text(if (trafficDirections != 2) "O posteamento central exige via de mão dupla e canteiro central." else "Para posteamento central, configure um canteiro com largura suficiente (recomendado a partir de 0,8 m).", color = MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                                }
                            }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Parâmetros complementares", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold); Text("Somente digitação • valores padrão editáveis", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumericField("Altura do poste (m)", pole, Modifier.weight(1f), 1f..30f) { pole = it; markTextEdited() }; NumericField("Avanço (m)", outreach, Modifier.weight(1f), 0f..6f) { outreach = it; markTextEdited() } }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NumericField("Calçada (m)", sidewalk, Modifier.weight(1f), 0f..10f) { sidewalk = it; markTextEdited() }; NumericField("Recuo (m)", offset, Modifier.weight(1f), 0f..5f) { offset = it; markTextEdited() } }
                                NumericField("Canteiro central (m)", median, Modifier.fillMaxWidth(), 0f..20f) { median = it; markTextEdited() }
                                OutlinedButton(onClick = { val fine = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; val coarse = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED; if (gpsRunning) { tracker.stop(); gpsRunning = false; gpsDone = true } else if (fine || coarse) { gpsRunning = true; gpsDone = false; tracker.start() } else gpsPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, modifier = Modifier.fillMaxWidth()) { Text(if (gpsRunning) "Finalizar caminhada • " + "%.1f".format(gpsMeters) + " m" else "Medir vão entre postes por GPS") }
                                if (gpsDone && gpsMeters >= 2.0) SimIluActionButton(4, "Aplicar distância medida ao vão", { spacing = gpsMeters.toFloat().coerceIn(2f, 200f); gpsDone = false; requestAutomaticCalculation() })
                                gpsError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
                            }
                        }
                        errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
                        if (ies != null) SimIluActionButton(4, if (busy) "Recalculando…" else "Simular", { manualCalculation = true; calculationRequest++; resultsStale = true }, SimIluEmphasis.Primary, Modifier.fillMaxWidth(), enabled = ies != null)
                        Text("Ferramenta de apoio técnico. Resultados dependem da qualidade da curva IES e das premissas adotadas.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                    }
                    }
                }
            } else if (selectedTab == SimIluTab.DESEMPENHO) {
                PerformanceScreen(ies, fileName, config, mf.toDouble(), flux.toDouble(), tilt.toDouble(), azimuth.toDouble(), resultsStale)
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

    @Composable private fun PerformanceScreen(
        ies: Photometry?, fileName: String, baseConfig: RoadConfig,
        mf: Double, flux: Double, tilt: Double, azimuth: Double, simulationStale: Boolean
    ) {
        val colors = MaterialTheme.colorScheme
        var classificationInfoExpanded by remember { mutableStateOf(false) }
        var roadText by remember(baseConfig.roadWidth) { mutableStateOf(baseConfig.roadWidth.toString()) }
        var spacingText by remember(baseConfig.spacing) { mutableStateOf(baseConfig.spacing.toString()) }
        var heightText by remember(baseConfig.mountingHeight) { mutableStateOf(baseConfig.mountingHeight.toString()) }
        var armText by remember(baseConfig.armLength) { mutableStateOf(baseConfig.armLength.toString()) }
        var classification by remember { mutableStateOf("V1–V5 (referência histórica)") }
        var results by remember { mutableStateOf<List<PerformanceClassResult>>(emptyList()) }
        var calculating by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()
        fun parse(text: String) = text.replace(",", ".").toDoubleOrNull()
        val fields = listOf(roadText, spacingText, heightText, armText)
        val blankCount = fields.count { it.isBlank() }
        Column(
            Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SimIluGlyph(21, colors.primary)
                Text("DESEMPENHO", color = colors.onBackground, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
                Text("Análise da curva fotométrica carregada na Simulação", color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                Text(if (ies == null) "Nenhuma curva carregada" else fileName, color = colors.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
            Card(colors = CardDefaults.cardColors(containerColor = colors.surface), shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("GEOMETRIA DA VIA", color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                    Text("Preencha três parâmetros e deixe somente um vazio. O campo vazio será calculado para cada classe.", color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                    OutlinedTextField(roadText, { roadText = it; results = emptyList() }, Modifier.fillMaxWidth(), label = { Text("Largura da rua (m)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = { Text("m") })
                    OutlinedTextField(spacingText, { spacingText = it; results = emptyList() }, Modifier.fillMaxWidth(), label = { Text("Distância entre postes (m)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = { Text("m") })
                    OutlinedTextField(heightText, { heightText = it; results = emptyList() }, Modifier.fillMaxWidth(), label = { Text("Altura de montagem (m)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = { Text("m") })
                    OutlinedTextField(armText, { armText = it; results = emptyList() }, Modifier.fillMaxWidth(), label = { Text("Comprimento do braço (m)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), suffix = { Text("m") })
                    Text("Classificação viária", color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = classification.startsWith("V"), onClick = { classification = "V1–V5 (referência histórica)"; results = emptyList() }, label = { Text("V1–V5") })
                        FilterChip(selected = classification.startsWith("C"), onClick = { classification = "C0–C5 (conflito)"; results = emptyList() }, label = { Text("C0–C5") })
                        FilterChip(selected = classification.startsWith("M"), onClick = { classification = "M1–M6 (veículos)"; results = emptyList() }, label = { Text("M1–M6") })
                        FilterChip(selected = classification.startsWith("P"), onClick = { classification = "P1–P6 (pedestres)"; results = emptyList() }, label = { Text("P1–P6") })
                    }
                    Text("Curva: ${ies?.let { "fotometria disponível" } ?: "importe uma IES/LDT na Simulação"}. MF ${"%.2f".format(java.util.Locale("pt","BR"), mf)} • fluxo ${"%.2f".format(java.util.Locale("pt","BR"), flux)} • rotação ${azimuth.toInt()}°", color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                    if (simulationStale) Text("A Simulação tem alterações pendentes. O Desempenho usa os parâmetros atuais e a curva carregada.", color = colors.tertiary, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                    Button(
                        onClick = {
                            val values = listOf(parse(roadText), parse(spacingText), parse(heightText), parse(armText))
                            if (ies == null) { message = "Carregue uma curva IES/LDT na aba Simulação."; return@Button }
                            if (classification.startsWith("M")) { message = "As classes M1–M6 exigem verificação de luminância média, uniformidades, TI e razão de áreas adjacentes. O motor atual calcula iluminância horizontal; por segurança, não vou apresentar um espaçamento como conforme para classe M."; return@Button }
                            if (classification.startsWith("P")) { message = "As classes P1–P6 exigem verificação própria das iluminâncias horizontais e, quando aplicável, verticais em áreas de pedestres. Essa malha específica ainda não está implementada; não vou apresentar um resultado como conforme."; return@Button }
                            if (blankCount != 1 || values.filterNotNull().size != 3) { message = "Deixe exatamente um dos quatro campos vazio e preencha os outros três."; return@Button }
                            if (values.filterNotNull().any { !it.isFinite() || it <= 0.0 }) { message = "Informe valores numéricos positivos."; return@Button }
                            calculating = true; message = null; results = emptyList()
                            val missing = fields.indexOfFirst { it.isBlank() }
                            val thresholds = if (classification.startsWith("V")) listOf(
                                Triple("V5", 5.0, 0.20), Triple("V4", 10.0, 0.20), Triple("V3", 15.0, 0.20),
                                Triple("V2", 20.0, 0.30), Triple("V1", 30.0, 0.40)
                            ) else listOf(
                                Triple("C5", 7.5, 0.18), Triple("C4", 10.0, 0.18), Triple("C3", 15.0, 0.18),
                                Triple("C2", 20.0, 0.28), Triple("C1", 30.0, 0.38), Triple("C0", 50.0, 0.38)
                            )
                            scope.launch {
                                val computed = withContext(Dispatchers.Default) {
                                    thresholds.map { (name, minLux, minUniformity) ->
                                        val range = when (missing) { 0 -> 4.0..20.0; 1 -> 2.0..200.0; 2 -> 4.0..20.0; else -> 0.3..5.0 }
                                        val step = when (missing) { 0 -> 0.5; 1 -> 1.0; 2 -> 0.5; else -> 0.1 }
                                        var best: Double? = null
                                        var candidate = range.start
                                        while (candidate <= range.endInclusive + 1e-9) {
                                            val cfg = baseConfig.copy(
                                                roadWidth = if (missing == 0) candidate else values[0]!!,
                                                spacing = if (missing == 1) candidate else values[1]!!,
                                                mountingHeight = if (missing == 2) candidate else values[2]!!,
                                                armLength = if (missing == 3) candidate else values[3]!!
                                            )
                                            val metric = runCatching { LightingEngine.evaluate(ies!!, cfg, mf, flux, tilt, azimuth, false) }.getOrNull()
                                            val passes = metric != null && metric.average >= minLux && metric.uniformity >= minUniformity
                                            if (passes) best = candidate
                                            candidate += step
                                        }
                                        PerformanceClassResult(name, best, minLux, minUniformity)
                                    }
                                }
                                results = computed
                                calculating = false
                                message = if (computed.all { it.value == null }) "Nenhuma das classes avaliadas atende aos critérios com os parâmetros informados." else "Resultado calculado pela malha simplificada de iluminância. Confira os limites normativos e os demais critérios aplicáveis."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !calculating
                    ) { Text(if (calculating) "Calculando…" else "Calcular desempenho por classe") }
                }
            }
            if (results.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = colors.surface), shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("RESULTADO POR CLASSIFICAÇÃO", color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                        Text("Valor calculado: " + when (fields.indexOfFirst { it.isBlank() }) { 0 -> "largura da rua"; 1 -> "distância entre postes"; 2 -> "altura de montagem"; 3 -> "comprimento do braço"; else -> "parâmetro" }, color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                        results.forEach { result ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(result.name, Modifier.weight(1f), color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                                if (result.value != null) Text("✓ ${"%.1f".format(java.util.Locale("pt","BR"), result.value)} m", color = colors.primary, fontWeight = FontWeight.SemiBold)
                                else Text("✕ Não atende", color = colors.error, fontWeight = FontWeight.SemiBold)
                            }
                            Text("Em mín. ${result.minLux} lux • U₀ mín. ${result.minUniformity}", color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                            Divider(color = colors.outlineVariant)
                        }
                    }
                }
            }
            message?.let { Text(it, color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
            Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant), shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sobre a classificação", Modifier.weight(1f), color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                        TextButton(onClick = { classificationInfoExpanded = !classificationInfoExpanded }) {
                            Text(if (classificationInfoExpanded) "Recolher" else "Ver detalhes")
                        }
                    }
                    if (classificationInfoExpanded) {
                        Text("CLASSIFICAÇÃO VIÁRIA • NBR 5101:2024", color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                        Text("A classificação começa pela função da área: M para vias exclusivas de veículos motorizados; C para áreas de conflito entre veículos, pedestres e ciclistas; P para vias de pedestres. A definição considera hierarquia e função da via, velocidade regulamentada, volume e composição do tráfego, separação de fluxos e presença de usuários vulneráveis.", color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                        Text("Para a classe C, o volume noturno de veículos em pista única é: muito baixo <150 veículos/h; baixo 150–300; moderado 300–600; alto 600–1.200; muito alto >1.200. A classe definitiva também depende dos demais fatores e seus pesos; não deve ser escolhida apenas pelo volume.", color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                        Text("NOTA SOBRE O CÁLCULO", color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                        Text("A NBR 5101:2024 adota classes M1–M6 para vias exclusivas de veículos, C0–C5 para áreas de conflito e P1–P6 para pedestres. V1–V5 são mantidas somente como referência de edições anteriores. Nesta versão, o cálculo numérico é disponibilizado para a referência V e para os requisitos de iluminância média e uniformidade das classes C; os demais critérios, inclusive TI, não são verificados. Classes M e P ficam identificadas, mas sem cálculo automático até que os respectivos modelos de luminância e malhas de pedestres sejam implementados. Resultado parcial não equivale a declaração de conformidade normativa.", color = colors.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                    }
                }
            }
        }
    }

    private data class PerformanceClassResult(val name: String, val value: Double?, val minLux: Double, val minUniformity: Double)



    @Composable private fun MatrixDetailScreen(m: Metrics, ies: Photometry?, rotation: Float, refined: Boolean, busy: Boolean, onRefined: (Boolean) -> Unit, onBack: () -> Unit) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("‹ Voltar", color = MaterialTheme.colorScheme.primary) }
                Spacer(Modifier.width(8.dp))
                Column { Text("Matriz de iluminância", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.titleLarge.fontSize, fontWeight = FontWeight.SemiBold); Text("Distribuição detalhada • lux", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize) }
            }
            MetricPanel(m)
            if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary); Text("Atualizando a malha… a matriz anterior permanece visível.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize) }
            if (ies != null) PolarPhotometryChart(ies)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("MALHA DETALHADA • POR SENTIDO DE CIRCULAÇÃO", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                    Text(if (refined) "Malha refinada de visualização (" + m.nx + " × " + m.ny + "); não substitui a malha normativa." else m.nx.toString() + " pontos transversais × " + m.ny + " pontos longitudinais (" + (if (m.directionLabels.distinct().size > 1) "10 por sentido" else "um sentido") + ").", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("Malha refinada", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodySmall.fontSize); Switch(checked = refined, onCheckedChange = onRefined) }
                    Text("Matriz de iluminância (lux)", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    MatrixTable(m)
                    Text("Linhas: posições longitudinais • Colunas: posições transversais • cores relativas ao mínimo e máximo da matriz.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                }
            }
            Text("Em = iluminância média • Emin = menor valor • Emax = maior valor • U₀ = Emin/Em.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        }
    }

    @Composable private fun ModeChip(label: String, selected: Boolean, click: () -> Unit) { Surface(onClick = click, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) { Text(label, Modifier.padding(horizontal = 11.dp, vertical = 7.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodySmall.fontSize, fontWeight = FontWeight.SemiBold) } }

    @Composable private fun GeometryControl(label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String, sliderChange: (Float) -> Unit, textChange: (Float) -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                NumericEditor(value, range, Modifier.width(100.dp), suffix = unit, onCommit = textChange)
            }
            Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = sliderChange, valueRange = range)
        }
    }

    @Composable private fun NumericField(label: String, value: Float, modifier: Modifier, range: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) {
        NumericEditor(value, range, modifier, label = label, onCommit = change)
    }

    /**
     * Keeps an independent text draft while the user edits. The numeric model (and its
     * slider) is only updated after Done or focus loss, so empty and partial strings
     * are never replaced by a clamped value in the middle of typing.
     */
    @Composable private fun NumericEditor(
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        modifier: Modifier,
        label: String? = null,
        suffix: String? = null,
        onCommit: (Float) -> Unit
    ) {
        var draft by remember { mutableStateOf(value.toUi()) }
        var editing by remember { mutableStateOf(false) }
        val focusManager = LocalFocusManager.current

        LaunchedEffect(value, editing) {
            if (!editing) draft = value.toUi()
        }

        fun commitDraft() {
            val parsed = draft.trim().replace(",", ".").toFloatOrNull()
            val normalized = (parsed ?: value).coerceIn(range.start, range.endInclusive)
            draft = normalized.toUi()
            onCommit(normalized)
        }

        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = modifier.onFocusChanged { state ->
                if (editing && !state.isFocused) commitDraft()
                editing = state.isFocused
            },
            label = {
                if (label != null) {
                    Text(label, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            },
            suffix = {
                if (suffix != null) {
                    Text(suffix, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1)
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                commitDraft()
                focusManager.clearFocus()
            }),
            textStyle = SimIluNumericTextStyle.copy(color = MaterialTheme.colorScheme.primary),
            shape = MaterialTheme.shapes.medium
        )
    }

    @Composable private fun PolarPhotometryChart(ies: Photometry) {
        br.com.similu.photometry.ui.PolarPhotometryChart(
            listOf(
                br.com.similu.photometry.ui.PolarCurve("C0–C180", ies, 0.0, 180.0, SimIluSeriesA),
                br.com.similu.photometry.ui.PolarCurve("C90–C270", ies, 90.0, 270.0, SimIluSeriesB, dashed = true)
            )
        )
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
                        MatrixLabelCell("%.2f".format(java.util.Locale("pt","BR"), x), cellWidth, 30.dp, false)
                    }
                }
            }
            items(m.ny, key = { "matrix-row-" + it }) { iy ->
                val y = m.yCoordinates.getOrNull(iy) ?: iy.toDouble()
                val direction = m.directionLabels.getOrNull(iy).orEmpty()
                Row(Modifier.horizontalScroll(sharedXScroll), verticalAlignment = Alignment.CenterVertically) {
                    MatrixLabelCell((if (direction.isNotBlank()) direction + " " else "") + "%.2f".format(java.util.Locale("pt","BR"), y), 64.dp, 34.dp, true)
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
                            drawContext.canvas.nativeCanvas.drawText("%.1f".format(java.util.Locale("pt","BR"), value), ix * cw + cw / 2f, size.height / 2f + 3.dp.toPx(), paint)
                        }
                    }
                }
            }
        }
        Text("X: coordenada transversal local de cada pista • Y: posição longitudinal do trecho. Valores em lux.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
    }

    @Composable private fun MatrixLabelCell(label: String, width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, accent: Boolean) {
        val cellBackground = MaterialTheme.colorScheme.surfaceVariant
        val primaryText = MaterialTheme.colorScheme.primary
        val normalText = MaterialTheme.colorScheme.onSurface
        Canvas(Modifier.width(width).height(height)) {
            drawRoundRect(cellBackground)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = (if (accent) primaryText else normalText).toArgb()
                textSize = if (accent) 8.dp.toPx() else 8.dp.toPx()
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = if (accent) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            }
            drawContext.canvas.nativeCanvas.drawText(label, size.width / 2f, size.height / 2f + 3.dp.toPx(), paint)
        }
    }

    @Composable private fun MetricPanel(m: Metrics) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
            Column(Modifier.padding(12.dp)) { Text("RESULTADO DA SIMULAÇÃO", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.bodySmall.fontSize, fontWeight = FontWeight.SemiBold); Spacer(Modifier.height(7.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Metric("Em", m.average, true); Metric("Emin", m.minimum, true); Metric("Emax", m.maximum, true); Metric("U₀", m.uniformity, false) } }
        }
    }
    @Composable private fun Metric(label: String, value: Double, lux: Boolean) { Column { Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize); Text(if (lux) "%.1f".format(value) else "%.3f".format(value), color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); if (lux) Text("lux", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize) } }
    private fun Float.toUi() = String.format(java.util.Locale("pt","BR"), "%.1f", this)
}