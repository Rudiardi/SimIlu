package br.com.similu.comparison.ui
import br.com.similu.ui.theme.SimIluNumericTextStyle
import br.com.similu.ui.theme.SimIluSeriesA
import br.com.similu.ui.theme.SimIluSeriesB
import br.com.similu.ui.SimIluActionButton
import br.com.similu.ui.SimIluIconButton
import br.com.similu.ui.SimIluChip
import br.com.similu.ui.SimIluEmphasis
import br.com.similu.ui.SimIluSegmentedBar
import br.com.similu.ui.SimIluSegmentOption

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import android.graphics.Bitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.similu.ies.IesParser
import br.com.similu.ies.EulumdatParser
import br.com.similu.navigation.CompareSection
import br.com.similu.navigation.CompareMapMode
import br.com.similu.navigation.CompareViewModel
import br.com.similu.navigation.CompareTabState
import br.com.similu.photometry.Arrangement as PoleArrangement
import br.com.similu.photometry.LuminaireComparisonEngine
import br.com.similu.photometry.LightingEngine
import br.com.similu.photometry.PolePlacement
import br.com.similu.photometry.RoadConfig
import br.com.similu.scene3d.RoadView
import br.com.similu.scene3d.RoadCameraState
import br.com.similu.photometry.ui.PolarCurve
import br.com.similu.photometry.ui.PolarPhotometryChart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.lazy.LazyColumn
import java.util.Locale

private data class ProfilesDerived(
    val a: br.com.similu.photometry.ProfileSeries,
    val b: br.com.similu.photometry.ProfileSeries,
    val distributionA: br.com.similu.photometry.DistributionData,
    val distributionB: br.com.similu.photometry.DistributionData
)


@Composable
fun CompareScreen(
    config: RoadConfig,
    tilt: Double,
    refined: Boolean,
    onEditSimulation: () -> Unit,
    vm: CompareViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val settingsRepository = remember(context) { br.com.similu.settings.SettingsRepository(context) }
    val persistedSettings by settingsRepository.settings.collectAsState(initial = br.com.similu.settings.PersistedSettings())
    val scope = rememberCoroutineScope()
    var calculationJob by remember { mutableStateOf<Job?>(null) }
    var spanSweepJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(config) { vm.initializeGeometry(config) }
    LaunchedEffect(state.result, state.iesA, state.iesB, state.roadConfig, state.fluxA, state.fluxB, state.powerA, state.powerB, state.stale) {
        val result = state.result
        val iesA = state.iesA
        val iesB = state.iesB
        if (!state.stale && result != null && iesA != null && iesB != null &&
            (state.indicatorsA == null || state.indicatorsB == null)) {
            val pair = withContext(Dispatchers.Default) {
                val a = br.com.similu.photometry.ComparisonAnalytics.indicators(
                    result.a, iesA, state.roadConfig,
                    state.fluxA.toDecimalOrNull() ?: 1.0, state.powerA.toDecimalOrNull()
                )
                val b = br.com.similu.photometry.ComparisonAnalytics.indicators(
                    result.b, iesB, state.roadConfig,
                    state.fluxB.toDecimalOrNull() ?: 1.0, state.powerB.toDecimalOrNull()
                )
                a to b
            }
            vm.update { current ->
                if (current.result === result && !current.stale &&
                    current.iesA === iesA && current.iesB === iesB) {
                    current.copy(indicatorsA = pair.first, indicatorsB = pair.second)
                } else current
            }
        }
    }

    LaunchedEffect(state.section) {
        if (state.section != CompareSection.VAO_MAXIMO && vm.state.value.spanSweepRunning) {
            spanSweepJob?.cancel()
            vm.update { it.copy(spanSweepRunning = false) }
        }
    }

    fun updateCalculationParameters(autoDelayMs: Long? = br.com.similu.settings.normalCalculationDelayMs(persistedSettings), transform: (CompareTabState) -> CompareTabState) {
        calculationJob?.cancel()
        calculationJob = null
        spanSweepJob?.cancel()
        vm.cancelCalculation()
        vm.update { transform(it).copy(stale = true, spanSweepRunning = false, autoRecalcPending = autoDelayMs != null, autoRecalcDelayMs = autoDelayMs ?: it.autoRecalcDelayMs) }
    }

    fun calculate(snapshot: CompareTabState = state) {
        spanSweepJob?.cancel()
        vm.update { it.copy(spanSweepRunning = false, autoRecalcPending = false) }
        val a = snapshot.iesA
        val b = snapshot.iesB
        if (a == null || b == null) {
            vm.update { it.copy(calculationError = "Selecione os arquivos IES de A e B.") }
            return
        }
        val mfA = snapshot.mfA.toDecimalOrNull()
        val mfB = snapshot.mfB.toDecimalOrNull()
        val fluxA = snapshot.fluxA.toDecimalOrNull()
        val fluxB = snapshot.fluxB.toDecimalOrNull()
        val rotationA = snapshot.rotationA.toDecimalOrNull()
        val rotationB = snapshot.rotationB.toDecimalOrNull()
        if (listOf(mfA, mfB, fluxA, fluxB, rotationA, rotationB).any { it == null }) {
            vm.update { it.copy(calculationError = "Confira MF, fator de fluxo e rotação de A e B.") }
            return
        }
        calculationJob?.cancel()
        val token = vm.beginCalculation()
        calculationJob = scope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    LuminaireComparisonEngine.calculate(
                        a, b, snapshot.roadConfig,
                        mfA!!, fluxA!!, rotationA!!,
                        mfB!!, fluxB!!, rotationB!!,
                        tilt, refined
                    )
                }
                vm.finishCalculation(token, result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                vm.failCalculation(token, error.message ?: "Falha na comparação.")
            }
        }
    }

    fun startSpanSweep(snapshot: CompareTabState = state) {
        val a = snapshot.iesA
        val b = snapshot.iesB
        if (a == null || b == null) {
            vm.update { it.copy(calculationError = "Selecione os dois arquivos IES antes da varredura.") }
            return
        }
        val mfA = snapshot.mfA.toDecimalOrNull() ?: 0.8
        val mfB = snapshot.mfB.toDecimalOrNull() ?: 0.8
        val fluxA = snapshot.fluxA.toDecimalOrNull() ?: 1.0
        val fluxB = snapshot.fluxB.toDecimalOrNull() ?: 1.0
        val rotA = snapshot.rotationA.toDecimalOrNull() ?: 0.0
        val rotB = snapshot.rotationB.toDecimalOrNull() ?: 0.0
        calculationJob?.cancel()
        vm.cancelCalculation()
        spanSweepJob?.cancel()
        vm.update { it.copy(spanSweep = emptyList(), spanSweepRunning = true, spanSweepProgress = 0, calculationError = null) }
        spanSweepJob = scope.launch {
            try {
                val points = withContext(Dispatchers.Default) {
                    val output = mutableListOf<br.com.similu.photometry.SpanSweepPoint>()
                    val sweepValues: List<Double> = if (snapshot.spanSweepByHeight) (4..20).map { it.toDouble() } else (0..790).map { 1.0 + it * 0.1 }
                    sweepValues.forEachIndexed { index, axisValue ->
                        currentCoroutineContext().ensureActive()
                        val cfg = if (snapshot.spanSweepByHeight) snapshot.roadConfig.copy(mountingHeight = axisValue)
                            else snapshot.roadConfig.copy(spacing = axisValue)
                        val ma = LightingEngine.evaluate(a, cfg, mfA, fluxA, tilt, rotA, refined)
                        val mb = LightingEngine.evaluate(b, cfg, mfB, fluxB, tilt, rotB, refined)
                        output += br.com.similu.photometry.SpanSweepPoint(axisValue,
                            ma.average, ma.minimum, ma.uniformity, mb.average, mb.minimum, mb.uniformity,
                            if (ma.maximum > 0.0) ma.minimum / ma.maximum else 0.0,
                            if (mb.maximum > 0.0) mb.minimum / mb.maximum else 0.0)
                        if ((index + 1) % 10 == 0 || index == sweepValues.lastIndex) {
                            withContext(Dispatchers.Main) {
                                vm.update { it.copy(spanSweep = output.toList(), spanSweepProgress = (index + 1) * 100 / sweepValues.size) }
                            }
                        }
                    }
                    output
                }
                vm.update { it.copy(spanSweep = points, spanSweepRunning = false, spanSweepProgress = 100) }
            } catch (cancelled: CancellationException) {
                vm.update { it.copy(spanSweepRunning = false) }
                throw cancelled
            } catch (error: Exception) {
                vm.update { it.copy(spanSweepRunning = false, calculationError = error.message ?: "Falha na varredura de vão.") }
            }
        }
    }

    LaunchedEffect(state.roadConfig, state.iesA, state.iesB, state.rotationA, state.rotationB, state.autoRecalcPending, state.autoRecalcDelayMs) {
        if (state.autoRecalcPending && state.iesA != null && state.iesB != null) {
            delay(state.autoRecalcDelayMs)
            if (vm.state.value.autoRecalcPending) calculate(vm.state.value)
        }
    }
    DisposableEffect(Unit) {
        onDispose { calculationJob?.cancel(); spanSweepJob?.cancel(); vm.cancelCalculation(); vm.update { it.copy(spanSweepRunning = false) } }
    }

    val pickerA = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { loadPhotometry(it, context.contentResolver, scope, { p, n ->
            updateCalculationParameters(br.com.similu.settings.normalCalculationDelayMs(persistedSettings)) { old -> old.copy(iesA = p, nameA = n, powerA = p.inputWatts.takeIf { it > 0.0 }?.toUi().orEmpty(), selectedMapIndex = null) }
        }, { message -> vm.update { it.copy(calculationError = message) } }) }
    }
    val pickerB = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { loadPhotometry(it, context.contentResolver, scope, { p, n ->
            updateCalculationParameters(br.com.similu.settings.normalCalculationDelayMs(persistedSettings)) { old -> old.copy(iesB = p, nameB = n, powerB = p.inputWatts.takeIf { it > 0.0 }?.toUi().orEmpty(), selectedMapIndex = null) }
        }, { message -> vm.update { it.copy(calculationError = message) } }) }
    }

    val isTabletLayout = LocalConfiguration.current.screenWidthDp >= 840

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        item { Text("COMPARAR", color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                LuminairePickerCard("A", state.nameA, state.powerA, state.mfA, state.fluxA, state.rotationA,
                    Modifier.weight(1f), { pickerA.launch(arrayOf("*/*")) },
                    { v -> updateCalculationParameters { it.copy(powerA = v) } },
                    { v -> updateCalculationParameters { it.copy(mfA = v) } },
                    { v -> updateCalculationParameters { it.copy(fluxA = v) } },
                    { updateCalculationParameters(br.com.similu.settings.rotationCalculationDelayMs(persistedSettings)) { it.copy(rotationA = (((it.rotationA.toDecimalOrNull() ?: 0.0) + 90.0) % 360.0).toInt().toString()) } })
                LuminairePickerCard("B", state.nameB, state.powerB, state.mfB, state.fluxB, state.rotationB,
                    Modifier.weight(1f), { pickerB.launch(arrayOf("*/*")) },
                    { v -> updateCalculationParameters { it.copy(powerB = v) } },
                    { v -> updateCalculationParameters { it.copy(mfB = v) } },
                    { v -> updateCalculationParameters { it.copy(fluxB = v) } },
                    { updateCalculationParameters(br.com.similu.settings.rotationCalculationDelayMs(persistedSettings)) { it.copy(rotationB = (((it.rotationB.toDecimalOrNull() ?: 0.0) + 90.0) % 360.0).toInt().toString()) } })
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(state.nameA + "  ×  " + state.nameB, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1)
                Text(state.roadConfig.summary(), color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SimIluActionButton(1, if (state.calculationRunning) "Comparando…" else "Comparar", { calculate(state) }, SimIluEmphasis.Primary, Modifier.weight(1f), !state.calculationRunning)
                SimIluActionButton(19, "Trocar A↔B", {
                    updateCalculationParameters(br.com.similu.settings.normalCalculationDelayMs(persistedSettings)) { old ->
                        old.copy(
                            iesA = old.iesB, iesB = old.iesA,
                            nameA = old.nameB, nameB = old.nameA,
                            powerA = old.powerB, powerB = old.powerA,
                            mfA = old.mfB, mfB = old.mfA,
                            fluxA = old.fluxB, fluxB = old.fluxA,
                            rotationA = old.rotationB, rotationB = old.rotationA
                        )
                    }
                }, SimIluEmphasis.Secondary)
                SimIluIconButton(11, if (state.geometryExpanded) "Recolher geometria" else "Expandir geometria",
                    { vm.update { it.copy(geometryExpanded = !it.geometryExpanded) } }, state.geometryExpanded)
            }
        }
        if (state.geometryExpanded) item {
            GeometryPanel(state.roadConfig, onChange = { next -> updateCalculationParameters(br.com.similu.settings.normalCalculationDelayMs(persistedSettings)) { it.copy(roadConfig = next) } },
                onUseSimulation = { updateCalculationParameters(br.com.similu.settings.normalCalculationDelayMs(persistedSettings)) { it.copy(roadConfig = config) } })
        }
        if (state.calculationError != null) item { Text(state.calculationError!!, color = MaterialTheme.colorScheme.error, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
        if (state.stale && state.result != null) item {
            Text("Parâmetros alterados — resultado anterior preservado. Compare para atualizar.", color = MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        }
        item {
            val sections = CompareSection.values()
            if (isTabletLayout) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        sections.forEach { section ->
                            NavigationRailItem(
                                selected = state.section == section,
                                onClick = { vm.update { it.copy(section = section) } },
                                icon = { Text(section.shortLabel(), fontSize = MaterialTheme.typography.labelSmall.fontSize) },
                                label = { Text(section.label(), fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 2) },
                                alwaysShowLabel = true
                            )
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompareSectionContent(state, vm, ::startSpanSweep, { spanSweepJob?.cancel(); vm.update { it.copy(spanSweepRunning = false) } })
                    }
                }
            } else {
                SimIluSegmentedBar(
                    sections.map { section -> SimIluSegmentOption(section.glyph(), section.label(), section.name) },
                    state.section.name,
                    { value -> sections.firstOrNull { it.name == value }?.let { selected -> vm.update { old -> old.copy(section = selected) } } },
                    true, Modifier.fillMaxWidth()
                )
            }
        }
        if (!isTabletLayout) {
            item(key = "section-content") {
                CompareSectionContent(state, vm, ::startSpanSweep, { spanSweepJob?.cancel(); vm.update { it.copy(spanSweepRunning = false) } })
            }
        }
    }
}

@Composable
private fun LuminairePickerCard(
    title: String, name: String, power: String, mf: String, flux: String, rotation: String,
    modifier: Modifier, onPick: () -> Unit, onPower: (String) -> Unit, onMf: (String) -> Unit,
    onFlux: (String) -> Unit, onRotate: () -> Unit
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("LUMINÁRIA $title", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
            Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            OutlinedButton(onClick = onPick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(2.dp)) { Text("Selecionar IES", fontSize = MaterialTheme.typography.labelLarge.fontSize) }
            CompactField("Potência (W)", power, onPower)
            CompactField("Fator de fluxo", flux, onFlux)
            CompactField("MF", mf, onMf)
            if (power.toDecimalOrNull() == null || power.toDecimalOrNull() == 0.0) {
                Text("Informe a potência para calcular lm/W.", color = MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rotação $rotation°", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.weight(1f))
                TextButton(onClick = onRotate, contentPadding = PaddingValues(0.dp)) { Text("+90°", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelLarge.fontSize) }
            }
        }
    }
}

@Composable
private fun CompactField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth(), label = { Text(label, fontSize = MaterialTheme.typography.labelSmall.fontSize) },
        singleLine = true, textStyle = SimIluNumericTextStyle, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
}

@Composable
private fun GeometryPanel(config: RoadConfig, onChange: (RoadConfig) -> Unit, onUseSimulation: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("CONDIÇÕES COMUNS A A E B", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize, modifier = Modifier.weight(1f))
                TextButton(onClick = onUseSimulation) { Text("Usar dados da Simulação", fontSize = MaterialTheme.typography.labelLarge.fontSize) }
            }
            GeometrySlider("Largura da pista", config.roadWidth, 3f..30f, "m") { onChange(config.copy(roadWidth = it.toDouble())) }
            GeometrySlider("Vão entre postes", config.spacing, 5f..80f, "m") { onChange(config.copy(spacing = it.toDouble())) }
            GeometrySlider("Altura de montagem", config.mountingHeight, 3f..25f, "m") { onChange(config.copy(mountingHeight = it.toDouble())) }
            GeometrySlider("Braço", config.armLength, 0f..5f, "m") { onChange(config.copy(armLength = it.toDouble())) }
            GeometrySlider("Avanço", config.outreach, 0f..4f, "m") { onChange(config.copy(outreach = it.toDouble())) }
            GeometrySlider("Recuo", config.curbOffset, 0f..3f, "m") { onChange(config.copy(curbOffset = it.toDouble())) }
            GeometrySlider("Calçada", config.sidewalkWidth, 0f..8f, "m") { onChange(config.copy(sidewalkWidth = it.toDouble())) }
            GeometrySlider("Faixas por sentido", config.lanesPerDirection.toDouble(), 1f..6f, "") { onChange(config.copy(lanesPerDirection = it.toInt().coerceAtLeast(1))) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Disposição", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.weight(1f))
                PoleArrangement.values().forEach { item ->
                    FilterChip(selected = config.arrangement == item, onClick = { onChange(config.copy(arrangement = item)) },
                        label = { Text(item.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Posição dos postes", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.weight(1f))
                PolePlacement.values().forEach { item ->
                    FilterChip(selected = config.polePlacement == item, onClick = { onChange(config.copy(polePlacement = item)) },
                        label = { Text(item.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sentidos de tráfego", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.weight(1f))
                FilterChip(selected = config.trafficDirections == 1, onClick = { onChange(config.copy(trafficDirections = 1)) }, label = { Text("Mão única", fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
                FilterChip(selected = config.trafficDirections == 2, onClick = { onChange(config.copy(trafficDirections = 2)) }, label = { Text("Dupla", fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
            }
            Text(config.summary(), color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        }
    }
}

@Composable
private fun GeometrySlider(label: String, value: Double, range: ClosedFloatingPointRange<Float>, unit: String, change: (Float) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.weight(1f))
            Text(String.format(Locale("pt", "BR"), "%.1f %s", value, unit), color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        }
        Slider(value.toFloat().coerceIn(range.start, range.endInclusive), onValueChange = change, valueRange = range)
    }
}

@Composable
private fun SummarySection(state: CompareTabState, vm: CompareViewModel) {
    val result = state.result
    val iesA = state.iesA
    val iesB = state.iesB
    if (result == null || iesA == null || iesB == null) {
        EmptySection("Resumo", "Importe dois arquivos IES e toque em Comparar para gerar os resultados.")
        return
    }
    if (state.stale) {
        EmptySection("Comparação desatualizada", "Os parâmetros mudaram. Toque em Comparar para atualizar a tabela e os indicadores.")
        return
    }
    val indicatorsA = state.indicatorsA
    val indicatorsB = state.indicatorsB
    if (indicatorsA == null || indicatorsB == null) {
        Text("Calculando indicadores do resumo…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        return
    }
    val context = LocalContext.current
    val exportScope = rememberCoroutineScope()
    var generatedSummaryPdf by remember { mutableStateOf<java.io.File?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedButton(onClick = {
                exportScope.launch {
                    val file = withContext(Dispatchers.IO) { CompareExporter.createCsv(context, state) }
                    CompareExporter.share(context, file, "text/csv")
                }
            }, modifier = Modifier.weight(1f)) { Text("Exportar CSV", fontSize = MaterialTheme.typography.labelLarge.fontSize) }
            OutlinedButton(onClick = {
                exportScope.launch {
                    val file = withContext(Dispatchers.IO) { CompareExporter.createPdf(context, state) }
                    generatedSummaryPdf = file
                }
            }, modifier = Modifier.weight(1f)) { Text("Exportar PDF", fontSize = MaterialTheme.typography.labelLarge.fontSize) }
        }
        MetricTable(state, indicatorsA, indicatorsB)
        PerformanceRadar(indicatorsA, indicatorsB)
        PhotometricFileInfoPanel(iesA, iesB, state.fluxA, state.fluxB)
        Text("Pista: grade de análise. Calçada: estimativa adicional pela grade visual; não substitui a avaliação normativa.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        val sentences = br.com.similu.photometry.ComparisonNarrative.sentences(
            result.a.average, result.b.average,
            indicatorsA.inputPowerW, indicatorsB.inputPowerW,
            indicatorsA.efficacyLmW, indicatorsB.efficacyLmW,
            result.a.uniformity, result.b.uniformity
        )
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("LEITURA AUTOMÁTICA", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                sentences.forEach { Text("• " + it, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodySmall.fontSize) }
            }
        }
        if (indicatorsA.efficacyLmW == null || indicatorsB.efficacyLmW == null) {
            Text("Informe a potência de entrada de A e B para calcular lm/W, W/m², Dp e kW/km.",
                color = MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        }
    }
    generatedSummaryPdf?.let { file ->
        AlertDialog(
            onDismissRequest = { generatedSummaryPdf = null },
            title = { Text("PDF gerado") },
            text = { Text("Escolha abrir no leitor de PDF ou compartilhar o arquivo.") },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { CompareExporter.open(context, file) }
                        .onFailure { android.widget.Toast.makeText(context, it.message ?: "Não foi possível abrir o PDF.", android.widget.Toast.LENGTH_LONG).show() }
                    generatedSummaryPdf = null
                }) { Text("Abrir") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        runCatching { CompareExporter.share(context, file, "application/pdf") }
                        generatedSummaryPdf = null
                    }) { Text("Compartilhar") }
                    TextButton(onClick = { generatedSummaryPdf = null }) { Text("Fechar") }
                }
            }
        )
    }
}

@Composable
private fun PerformanceRadar(a: br.com.similu.photometry.ComparisonIndicators, b: br.com.similu.photometry.ComparisonIndicators) {
    val rawA = listOf(a.mean, a.u0, a.ud, a.efficacyLmW ?: 0.0, a.utilizationFactor, 1.0 / (1.0 + a.ulorPercent), 1.0 / (1.0 + a.i90CdKlM), 1.0 / (1.0 + a.wattsPerSquareMeter.orZero()))
    val rawB = listOf(b.mean, b.u0, b.ud, b.efficacyLmW ?: 0.0, b.utilizationFactor, 1.0 / (1.0 + b.ulorPercent), 1.0 / (1.0 + b.i90CdKlM), 1.0 / (1.0 + b.wattsPerSquareMeter.orZero()))
    val names = listOf("Em", "U₀", "Ud", "lm/W", "Utilização", "Retroluz", "I90", "W/m²")
    val maxes = rawA.zip(rawB).map { maxOf(it.first, it.second).coerceAtLeast(1e-9) }
    val valuesA = rawA.zip(maxes).map { it.first / it.second }
    val valuesB = rawB.zip(maxes).map { it.first / it.second }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("RADAR DE DESEMPENHO • MELHOR ENTRE A E B = 100%", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
            val outlineColor = MaterialTheme.colorScheme.outline
            Canvas(Modifier.fillMaxWidth().height(230.dp)) {
                val center = androidx.compose.ui.geometry.Offset(size.width/2f,size.height/2f)
                val radius = minOf(size.width,size.height)*.39f
                for (ring in 1..4) {
                    val path=Path()
                    for (i in names.indices) {
                        val angle=(-Math.PI/2.0)+2.0*Math.PI*i/names.size
                        val p=androidx.compose.ui.geometry.Offset(center.x+radius*ring/4f*kotlin.math.cos(angle).toFloat(),center.y+radius*ring/4f*kotlin.math.sin(angle).toFloat())
                        if(i==0)path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
                    }
                    path.close(); drawPath(path,outlineColor,style=Stroke(0.7.dp.toPx()))
                    drawValueLabel("${ring * 25}%", center.x + radius * ring / 4f + 2.dp.toPx(), center.y - 2.dp.toPx(), android.graphics.Color.LTGRAY, 8f)
                }
                fun polygon(values:List<Double>, color:Color) {
                    val path=Path()
                    values.forEachIndexed { i,v ->
                        val angle=(-Math.PI/2.0)+2.0*Math.PI*i/values.size
                        val p=androidx.compose.ui.geometry.Offset(center.x+radius*v.toFloat()*kotlin.math.cos(angle).toFloat(),center.y+radius*v.toFloat()*kotlin.math.sin(angle).toFloat())
                        if(i==0)path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
                    }
                    path.close(); drawPath(path,color.copy(alpha=.18f)); drawPath(path,color,style=Stroke(2.dp.toPx()))
                }
                polygon(valuesA,SimIluSeriesA); polygon(valuesB,SimIluSeriesB)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                Text("Série A",color=SimIluSeriesA,fontSize = MaterialTheme.typography.labelSmall.fontSize)
                Text("Série B",color=SimIluSeriesB,fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
            names.forEachIndexed { i,name -> Text("$name: A ${(valuesA[i]*100).toInt()}% • B ${(valuesB[i]*100).toInt()}%",color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize = MaterialTheme.typography.labelSmall.fontSize) }
        }
    }
}

private fun Double?.orZero() = this ?: 0.0

@Composable
private fun PhotometricFileInfoPanel(a: br.com.similu.ies.Photometry, b: br.com.similu.ies.Photometry, fluxA: String, fluxB: String) {
    var expanded by remember { mutableStateOf(false) }
    Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("INFORMAÇÕES DOS ARQUIVOS",color=MaterialTheme.colorScheme.primary,fontSize = MaterialTheme.typography.titleSmall.fontSize,modifier=Modifier.weight(1f))
                TextButton(onClick={expanded=!expanded}) { Text(if(expanded)"Recolher" else "Detalhar A e B",fontSize = MaterialTheme.typography.labelLarge.fontSize) }
            }
            if(expanded) listOf("A" to a,"B" to b).forEach { (name,p) ->
                val info=p.info
                Text("LUMINÁRIA $name • ${p.label}",color=MaterialTheme.colorScheme.onSurface,fontSize = MaterialTheme.typography.labelSmall.fontSize)
                val lines=listOf(
                    "Arquivo: ${info.sourceFile ?: info.fileName ?: p.label}",
                    "Teste: ${info.test ?: "—"} • Laboratório: ${info.testLab ?: "—"}",
                    "Fabricante: ${info.manufacturer ?: "—"} • Catálogo: ${info.catalog ?: "—"}",
                    "Luminária: ${info.luminaire ?: "—"} • Lâmpada: ${info.lamp ?: "—"}",
                    "Lâmpadas × lm: ${p.lamps} × ${p.lumensPerLamp.toUi()}",
                    "Potência: ${p.inputWatts.takeIf { it>0 }?.toUi() ?: "—"} W • Multiplicador: ${p.candelaMultiplier.toUi()} • Ballast: ${p.ballastFactor.toUi()}",
                    "Abertura: ${info.apertureWidthM?.toUi() ?: info.luminaireWidthM?.toUi() ?: "—"} × ${info.apertureLengthM?.toUi() ?: info.luminaireLengthM?.toUi() ?: "—"} m",
                    "Tipo fotométrico: ${p.photometricType} • Simetria: ${info.symmetryIndicator?.toString() ?: "não informada"}",
                    "Ângulos: C ${p.horizontalAngles.size} • γ ${p.verticalAngles.size}"
                )
                lines.forEach { Text(it,color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize = MaterialTheme.typography.labelSmall.fontSize) }
                p.warnings.forEach { Text("⚠ $it",color=MaterialTheme.colorScheme.tertiary,fontSize = MaterialTheme.typography.labelSmall.fontSize) }
            }
        }
    }
}

@Composable
private fun MetricTable(
    state: CompareTabState,
    a: br.com.similu.photometry.ComparisonIndicators,
    b: br.com.similu.photometry.ComparisonIndicators
) {
    val roadA = a.roadSurface
    val roadB = b.roadSurface
    val walkA = a.sidewalkSurface
    val walkB = b.sidewalkSurface
    val rows = listOf(
        br.com.similu.photometry.MetricComparisonRow("Em • pista (lx)", roadA?.average, roadB?.average, true),
        br.com.similu.photometry.MetricComparisonRow("Emin • pista (lx)", roadA?.minimum, roadB?.minimum, true),
        br.com.similu.photometry.MetricComparisonRow("Emax • pista (lx)", roadA?.maximum, roadB?.maximum, null),
        br.com.similu.photometry.MetricComparisonRow("U₀ • pista", roadA?.u0, roadB?.u0, true),
        br.com.similu.photometry.MetricComparisonRow("Ud • pista", roadA?.ud, roadB?.ud, true),
        br.com.similu.photometry.MetricComparisonRow("Emax/Em • pista", roadA?.maxMean, roadB?.maxMean, null),
        br.com.similu.photometry.MetricComparisonRow("Em • calçada (lx)", walkA?.average, walkB?.average, true),
        br.com.similu.photometry.MetricComparisonRow("Emin • calçada (lx)", walkA?.minimum, walkB?.minimum, true),
        br.com.similu.photometry.MetricComparisonRow("Emax • calçada (lx)", walkA?.maximum, walkB?.maximum, null),
        br.com.similu.photometry.MetricComparisonRow("U₀ • calçada", walkA?.u0, walkB?.u0, true),
        br.com.similu.photometry.MetricComparisonRow("Ud • calçada", walkA?.ud, walkB?.ud, true),
        br.com.similu.photometry.MetricComparisonRow("Emax/Em • calçada", walkA?.maxMean, walkB?.maxMean, null),
        br.com.similu.photometry.MetricComparisonRow("Fluxo efetivo (lm)", a.effectiveFluxLm, b.effectiveFluxLm, null),
        br.com.similu.photometry.MetricComparisonRow("Potência (W)", a.inputPowerW, b.inputPowerW, false),
        br.com.similu.photometry.MetricComparisonRow("Eficácia (lm/W)", a.efficacyLmW, b.efficacyLmW, true),
        br.com.similu.photometry.MetricComparisonRow("ULOR (%)", a.ulorPercent, b.ulorPercent, false),
        br.com.similu.photometry.MetricComparisonRow("DLOR (%)", a.dlorPercent, b.dlorPercent, null),
        br.com.similu.photometry.MetricComparisonRow("Imax γ=70° (cd/klm)", a.i70CdKlM, b.i70CdKlM, false),
        br.com.similu.photometry.MetricComparisonRow("Imax γ=80° (cd/klm)", a.i80CdKlM, b.i80CdKlM, false),
        br.com.similu.photometry.MetricComparisonRow("Imax γ=90° (cd/klm)", a.i90CdKlM, b.i90CdKlM, false),
        br.com.similu.photometry.MetricComparisonRow("Imax global (cd/klm)", a.iMaxCdKlM, b.iMaxCdKlM, false),
        br.com.similu.photometry.MetricComparisonRow("Fator de utilização", a.utilizationFactor, b.utilizationFactor, true),
        br.com.similu.photometry.MetricComparisonRow("Potência específica (W/m²)", a.wattsPerSquareMeter, b.wattsPerSquareMeter, false),
        br.com.similu.photometry.MetricComparisonRow("Dp (W/(lx·m²))", a.dp, b.dp, false),
        br.com.similu.photometry.MetricComparisonRow("Postes/km", a.polesPerKm, b.polesPerKm, null),
        br.com.similu.photometry.MetricComparisonRow("Potência (kW/km)", a.kwPerKm, b.kwPerKm, false),
        br.com.similu.photometry.MetricComparisonRow("Fluxo (lm/km)", a.lumensPerKm, b.lumensPerKm, null)
    )
    val sharedXScroll = rememberScrollState()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.horizontalScroll(sharedXScroll), verticalAlignment = Alignment.CenterVertically) {
                Text("Métrica", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.width(148.dp))
                listOf("A", "B", "Δ abs", "Δ %").forEach { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.width(66.dp)) }
            }
            rows.forEach { MetricRow(it, sharedXScroll) }
        }
    }
}

@Composable
private fun MetricRow(row: br.com.similu.photometry.MetricComparisonRow, sharedXScroll: androidx.compose.foundation.ScrollState) {
    Row(Modifier.horizontalScroll(sharedXScroll), verticalAlignment = Alignment.CenterVertically) {
        Text(row.label, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.width(148.dp))
        Text(row.valueA?.toUi() ?: "—", color = if (row.winner == "A") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize), modifier = Modifier.width(66.dp))
        Text(row.valueB?.toUi() ?: "—", color = if (row.winner == "B") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize), modifier = Modifier.width(66.dp))
        Text(row.deltaAbsolute?.toUi() ?: "—", color = MaterialTheme.colorScheme.onSurface, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize), modifier = Modifier.width(66.dp))
        Text(row.deltaPercent?.let { String.format(Locale("pt","BR"), "%+.1f%%", it) } ?: "—", color = MaterialTheme.colorScheme.onSurfaceVariant, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize), modifier = Modifier.width(66.dp))
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MapsSection(state: CompareTabState, vm: CompareViewModel) {
    var heatScaleExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(state.heatScaleMaxLux, heatScaleExpanded) { if (heatScaleExpanded) { delay(1500); heatScaleExpanded = false } }
    val show3d = state.show3d
    val context = LocalContext.current
    val map3dExpandedHeight = LocalConfiguration.current.screenHeightDp.dp * 0.60f
    val result = state.result
    if (state.stale) {
        EmptySection("Via desatualizada", "Os parâmetros ou as fotometrias foram alterados após a última comparação. Execute Comparar novamente para atualizar os mapas com a geometria atual.")
        return
    }
    if (result == null) { EmptySection("Mapas", "Os mapas serão exibidos após a comparação."); return }
    val a = result.a
    val b = result.b
    val validGridA = isValidVisualGrid(a.visualNx, a.visualNy, a.visualGrid.size, a.visualX.size, a.visualY.size)
    val validGridB = isValidVisualGrid(b.visualNx, b.visualNy, b.visualGrid.size, b.visualX.size, b.visualY.size)
    val sameGrid = validGridA && validGridB &&
        a.visualNx == b.visualNx && a.visualNy == b.visualNy
    if (!sameGrid) {
        EmptySection("Mapas indisponíveis", "A comparação foi calculada, mas a grade visual recebida está incompleta ou inconsistente. Execute Comparar novamente para regenerar os mapas.")
        return
    }
    val index = safeSelectedMapIndex(state.selectedMapIndex, a.visualGrid.size)
    val cursorText = index?.let {
        val xIndex = it % a.visualNx
        val yIndex = it / a.visualNx
        val x = a.visualX.getOrNull(xIndex) ?: 0.0
        val y = a.visualY.getOrNull(yIndex) ?: 0.0
        val luxA = a.visualGrid[it]
        val luxB = b.visualGrid[it]
        "x=${String.format(Locale("pt","BR"), "%.2f", x)} m • y=${String.format(Locale("pt","BR"), "%.2f", y)} m • A=${luxA.toUi()} lx • B=${luxB.toUi()} lx • Δ=${(luxA-luxB).toUi()} lx"
    }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().animateContentSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SimIluIconButton(12,"Vista 2D",{ vm.update { it.copy(show3d = false) } },!show3d)
            SimIluIconButton(13,"Vista 3D",{ vm.update { it.copy(show3d = true) } },show3d)
            Surface(
                modifier = Modifier.weight(1f).clickable { heatScaleExpanded = !heatScaleExpanded },
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(50)
            ) {
                Text("Escala ${state.heatScaleMaxLux} lx  ${if (heatScaleExpanded) "▴" else "▾"}", Modifier.padding(horizontal = 12.dp, vertical = 9.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1)
            }
        }
        if (heatScaleExpanded) {
        OutlinedTextField(
            value = state.heatScaleMaxLux,
            onValueChange = { value -> vm.update { it.copy(heatScaleMaxLux = value.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(8)) } },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            label = { Text("Escala máx. (lx)", maxLines = 1, softWrap = false) },
            singleLine = true
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val palette = listOf(Color.Black, Color(0xFF7A00B8), Color.Blue, Color.Cyan, Color.Green, Color.Yellow, Color(0xFFFF6B00), Color.Red, Color.White)
            palette.forEachIndexed { i, color ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(22.dp).height(6.dp).background(color, RoundedCornerShape(2.dp)))
                    Text(
                        if (i == 8) "≥" + (state.heatScaleMaxLux.replace(",", ".").toFloatOrNull() ?: 50f).toDouble().toUi()
                        else (((state.heatScaleMaxLux.replace(",", ".").toFloatOrNull() ?: 50f) * i / 8f).toDouble()).toUi(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.sp,
                        maxLines = 1
                    )
                }
            }
        }
        }
        if (show3d) {
            val cfg = state.roadConfig
            val camera = RoadCameraState(state.cameraYaw, state.cameraPitch, state.cameraDistance, state.cameraPanX, state.cameraPanZ)
            val updateGeometry: (RoadView, br.com.similu.photometry.Metrics) -> Unit = { view, metrics ->
                view.setMetrics(metrics)
                view.setGeometry(cfg.roadWidth.toFloat(), cfg.spacing.toFloat(), cfg.mountingHeight.toFloat(),
                    cfg.armLength.toFloat(), cfg.poleHeight.toFloat(), cfg.outreach.toFloat(),
                    cfg.sidewalkWidth.toFloat(), cfg.curbOffset.toFloat(), cfg.medianWidth.toFloat(),
                    cfg.arrangement.ordinal, cfg.lanesPerDirection, cfg.trafficDirections, cfg.polePlacement.ordinal)
                view.setDisplayMode(false, true, state.heatScaleMaxLux.replace(",", ".").toFloatOrNull() ?: 50f)
            }
            @Composable
            fun PairViews(modifier: Modifier) {
                Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("A • ${state.nameA}", color = SimIluSeriesA, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Em ${a.average.toUi()} lx", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                        RoadMap3DHost(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            yaw = camera.yaw, pitch = camera.pitch, distance = camera.distance, panX = camera.panX, panZ = camera.panZ,
                            onCameraChanged = { v -> vm.update { it.copy(cameraYaw = v.yaw, cameraPitch = v.pitch, cameraDistance = v.distance, cameraPanX = v.panX, cameraPanZ = v.panZ) } },
                            update = { view -> updateGeometry(view, a) }
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("B • ${state.nameB}", color = SimIluSeriesB, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Em ${b.average.toUi()} lx", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                        RoadMap3DHost(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            yaw = camera.yaw, pitch = camera.pitch, distance = camera.distance, panX = camera.panX, panZ = camera.panZ,
                            onCameraChanged = { v -> vm.update { it.copy(cameraYaw = v.yaw, cameraPitch = v.pitch, cameraDistance = v.distance, cameraPanX = v.panX, cameraPanZ = v.panZ) } },
                            update = { view -> updateGeometry(view, b) }
                        )
                    }
                }
            }
            if (state.map3dExpanded) {
                Dialog(onDismissRequest = { vm.update { it.copy(map3dExpanded = false) } }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        PairViews(Modifier.fillMaxSize().padding(8.dp))
                    }
                }
            } else {
                PairViews(Modifier.fillMaxWidth().height(if (state.map3dCompact) 250.dp else map3dExpandedHeight))
            }
            Text("Arraste com um dedo para girar. Use dois dedos para zoom e deslocamento; as duas câmeras acompanham o mesmo movimento.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        }
        if (!show3d) {
            // A barra gerencia seu próprio scroll horizontal; não adicionar Row.horizontalScroll ao redor.
            SimIluSegmentedBar(
                listOf(
                    SimIluSegmentOption(5, "Lado a lado", CompareMapMode.LADO_A_LADO.name),
                    SimIluSegmentOption(14, "Cortina", CompareMapMode.CORTINA.name),
                    SimIluSegmentOption(6, "Diferença", CompareMapMode.DIFERENCA.name),
                    SimIluSegmentOption(11, "Razão A/B", CompareMapMode.RAZAO.name)
                ),
                state.mapMode.name,
                { value -> CompareMapMode.values().firstOrNull { it.name == value }?.let { mode ->
                    vm.update { it.copy(mapMode = mode) }
                } },
                true,
                Modifier.fillMaxWidth()
            )
        }
        if (!show3d) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SimIluChip("Escala log", state.logarithmicMapScale, { vm.update { it.copy(logarithmicMapScale = !it.logarithmicMapScale) } })
            Text(if (state.logarithmicMapScale) "Níveis: 0,5 • 1 • 2 • 5 • 10 • 20 • 30 lx"
                else "Escala fixa DIALux: 0–10 lx", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        }
        when (state.mapMode) {
            CompareMapMode.LADO_A_LADO -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeatmapPanel("A • " + state.nameA, a.visualGrid, a.visualNx, a.visualNy, Modifier.weight(1f),
                        state.roadConfig, a.visualX, a.visualY, selectedIndex = index, dashedContours = false, logarithmic = state.logarithmicMapScale, onTap = { selected -> vm.update { it.copy(selectedMapIndex = selected) } })
                    HeatmapPanel("B • " + state.nameB, b.visualGrid, b.visualNx, b.visualNy, Modifier.weight(1f),
                        state.roadConfig, b.visualX, b.visualY, selectedIndex = index, dashedContours = true, logarithmic = state.logarithmicMapScale, onTap = { selected -> vm.update { it.copy(selectedMapIndex = selected) } })
                }
                Text("Escala fixa 0–10 lx • A isolinhas contínuas • B isolinhas tracejadas.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
            CompareMapMode.CORTINA -> {
                Slider(value = state.curtainPosition, onValueChange = { value -> vm.update { it.copy(curtainPosition = value) } }, valueRange = 0.05f..0.95f)
                ComparisonMapCanvas("Cortina A | B", a.visualGrid, b.visualGrid, a.visualNx, a.visualNy, state.roadConfig, a.visualX, a.visualY,
                    selectedIndex = index, curtain = state.curtainPosition, logarithmic = state.logarithmicMapScale, onTap = { selected -> vm.update { it.copy(selectedMapIndex = selected) } }, onCurtainChange = { value -> vm.update { it.copy(curtainPosition = value) } })
                Text("A à esquerda • B à direita", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
            CompareMapMode.DIFERENCA, CompareMapMode.RAZAO -> {
                val limit = if (state.mapMode == CompareMapMode.RAZAO) 1.0 else state.differenceLimitLux.toDecimalOrNull()?.coerceAtLeast(0.1) ?: 5.0
                val difference = if (state.mapMode == CompareMapMode.DIFERENCA)
                    a.visualGrid.indices.map { a.visualGrid[it] - b.visualGrid[it] }
                else a.visualGrid.indices.map { if (b.visualGrid[it] > 1e-9) a.visualGrid[it] / b.visualGrid[it] else 0.0 }
                HeatmapDifferenceCanvas(difference, a.visualGrid, b.visualGrid, a.visualNx, a.visualNy, state.roadConfig, a.visualX, a.visualY, limit, state.mapMode == CompareMapMode.RAZAO, index, state.logarithmicMapScale,
                    { selected -> vm.update { it.copy(selectedMapIndex = selected) } })
                if (state.mapMode == CompareMapMode.DIFERENCA) CompactField("Limite ± lx", state.differenceLimitLux,
                    { value -> vm.update { it.copy(differenceLimitLux = value) } })
                Text(if (state.mapMode == CompareMapMode.DIFERENCA) "Azul: A < B • branco: A = B • vermelho: A > B • escala ±${limit.toUi()} lx"
                    else "Azul: A/B < 1 • branco: A/B = 1 • vermelho: A/B > 1", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
        }
        if (state.mapMode == CompareMapMode.DIFERENCA || state.mapMode == CompareMapMode.RAZAO) {
            DifferenceLegend()
        } else {
            DialuxLegend(state.logarithmicMapScale)
        }
        val areaBetter = br.com.similu.photometry.ComparisonAnalytics.percentAreaWhereAGreaterThanB(a, b)
        areaBetter?.let { Text(String.format(Locale("pt","BR"), "A > B em %.1f%% da área da pista", it), color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
        cursorText?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
        Text("Toque no mapa para consultar o mesmo ponto em A e B.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        }
    }
}

@Composable
private fun RoadMap3DHost(
    modifier: Modifier,
    yaw: Float,
    pitch: Float,
    distance: Float,
    panX: Float,
    panZ: Float,
    onCameraChanged: (RoadCameraState) -> Unit,
    update: (RoadView) -> Unit
) {
    val context = LocalContext.current
    AndroidView(
        factory = {
            RoadView(context).apply {
                setCameraState(RoadCameraState(yaw, pitch, distance, panX, panZ))
                setCaptureParentGestures(true)
                setCameraChangedListener(onCameraChanged)
            }
        },
        modifier = modifier,
        update = { view ->
            view.setCaptureParentGestures(true)
            view.setCameraChangedListener(onCameraChanged)
            val current = view.getCameraState()
            if (kotlin.math.abs(current.yaw - yaw) > 0.15f ||
                kotlin.math.abs(current.pitch - pitch) > 0.15f ||
                kotlin.math.abs(current.distance - distance) > 0.015f ||
                kotlin.math.abs(current.panX - panX) > 0.015f ||
                kotlin.math.abs(current.panZ - panZ) > 0.015f) {
                view.setCameraState(RoadCameraState(yaw, pitch, distance, panX, panZ))
            }
            update(view)
        },
        onRelease = { view ->
            // Evita publicar estado de câmera enquanto a seção Via está sendo desmontada.
            view.setCameraChangedListener(null)
            view.setRenderingEnabled(false)
            view.shutdown()
        }
    )
}

@Composable
private fun PhotometricSolidSection(state: CompareTabState) {
    val a = state.iesA
    val b = state.iesB
    if (a == null || b == null) {
        EmptySection("Sólido 3D", "Importe as duas fotometrias para visualizar a distribuição espacial.")
        return
    }
    br.com.similu.photometry.ui.PhotometricSolid3D(
        a = a,
        b = b,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun CurvesSection(state: CompareTabState, vm: CompareViewModel) {
    val a = state.iesA
    val b = state.iesB
    if (a == null || b == null) {
        EmptySection("Curvas", "Importe as duas curvas IES para visualizar os diagramas fotométricos.")
        return
    }
    br.com.similu.photometry.ui.AdvancedPhotometricCurves(
        a = a,
        b = b,
        mountingHeight = state.roadConfig.mountingHeight,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ProfilesSection(state: CompareTabState, vm: CompareViewModel) {
    val r = state.result
    if (r == null) { EmptySection("Perfis", "Calcule A e B para gerar os perfis."); return }
    val selectedColumn = state.profileColumn.coerceIn(0, r.a.nx - 1)
    val derived by produceState<ProfilesDerived?>(null, r.a, r.b, selectedColumn) {
        value = withContext(Dispatchers.Default) {
            ProfilesDerived(
                br.com.similu.photometry.ComparisonAnalytics.profiles(r.a, selectedColumn),
                br.com.similu.photometry.ComparisonAnalytics.profiles(r.b, selectedColumn),
                br.com.similu.photometry.ComparisonAnalytics.distribution(r.a.grid, maxOf(r.a.maximum, r.b.maximum)),
                br.com.similu.photometry.ComparisonAnalytics.distribution(r.b.grid, maxOf(r.a.maximum, r.b.maximum))
            )
        }
    }
    if (derived == null) {
        Text("Calculando perfis e distribuição…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        return
    }
    val profilesA = derived!!.a
    val profilesB = derived!!.b
    val distributionA = derived!!.distributionA
    val distributionB = derived!!.distributionB
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Faixa / posição transversal: coluna ${selectedColumn + 1} de ${r.a.nx}", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                Slider(value = selectedColumn.toFloat(), onValueChange = { value -> vm.update { current -> current.copy(profileColumn = value.toInt()) } }, valueRange = 0f..(r.a.nx - 1).toFloat(), steps = (r.a.nx - 2).coerceAtLeast(0))
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("PERFIL LONGITUDINAL • FAIXA SELECIONADA", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                Text("Coluna selecionada da grade; eixo Y percorre o vão.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                ProfileChart(profilesA.longitudinal, profilesB.longitudinal, true, state.roadConfig.spacing, "posição longitudinal (m)")
                Text("Série A     Série B     |     postes nas extremidades do vão", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("PERFIL TRANSVERSAL • SOB O POSTE", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                ProfileChart(profilesA.underPole, profilesB.underPole, false, state.roadConfig.roadWidth, "largura transversal (m)")
                Text("PERFIL TRANSVERSAL • MEIO DO VÃO", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                ProfileChart(profilesA.midSpan, profilesB.midSpan, false, state.roadConfig.roadWidth, "largura transversal (m)")
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("DISTRIBUIÇÃO ACUMULADA", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                Text("% da área da pista com iluminância ≥ x lx", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                CumulativeChart(distributionA.areaPercentAtOrAbove, distributionB.areaPercentAtOrAbove, state.targetEm.toDecimalOrNull(), distributionA.thresholds.lastOrNull() ?: 1.0)
                Text("Série A     Série B", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("HISTOGRAMA DE ILUMINÂNCIA", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                HistogramChart(distributionA.histogram, distributionB.histogram, distributionA.thresholds)
                Text("Classes de lux com a mesma faixa para A e B.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("MÉTRICAS NORMALIZADAS • A = 100%", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
                val aU0 = if (r.a.average > 0.0) r.a.minimum / r.a.average else 0.0
                val bU0 = if (r.b.average > 0.0) r.b.minimum / r.b.average else 0.0
                val aUd = if (r.a.maximum > 0.0) r.a.minimum / r.a.maximum else 0.0
                val bUd = if (r.b.maximum > 0.0) r.b.minimum / r.b.maximum else 0.0
                val normalized = listOf(
                    "Em" to (r.a.average to r.b.average),
                    "Emin" to (r.a.minimum to r.b.minimum),
                    "Emax" to (r.a.maximum to r.b.maximum),
                    "U₀" to (aU0 to bU0),
                    "Ud" to (aUd to bUd)
                )
                NormalizedMetricsChart(normalized)
                Text("Vermelho: A (100%) • azul: B em relação a A.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
        }
    }
}

@Composable
private fun ProfileChart(a: List<Double>, b: List<Double>, markPosts: Boolean, axisLength: Double, xLabel: String) {
    Canvas(Modifier.fillMaxWidth().height(164.dp)) {
        val max = (a + b).maxOrNull()?.coerceAtLeast(0.001) ?: 1.0
        val left = 42.dp.toPx(); val top = 10.dp.toPx()
        val width = size.width - left - 8.dp.toPx(); val height = size.height - top - 34.dp.toPx()
        drawAxisTicks(left, top, width, height,
            (0..4).map { ChartAnnotations.formatPtBr(axisLength * it / 4.0) },
            (0..4).map { ChartAnnotations.formatPtBr(max * it / 4.0) }, xLabel, "iluminância (lx)")
        if (markPosts) {
            drawLine(Color.White.copy(alpha = .65f), androidx.compose.ui.geometry.Offset(left, top),
                androidx.compose.ui.geometry.Offset(left, top + height), 1.dp.toPx())
            drawLine(Color.White.copy(alpha = .65f), androidx.compose.ui.geometry.Offset(left + width, top),
                androidx.compose.ui.geometry.Offset(left + width, top + height), 1.dp.toPx())
        }
        listOf(a to SimIluSeriesA, b to SimIluSeriesB).forEach { (values, color) ->
            if (values.isNotEmpty()) {
                val path = Path()
                values.forEachIndexed { i, value ->
                    val x = left + if (values.size <= 1) 0f else width * i / (values.size - 1)
                    val y = top + height - (value / max).toFloat() * height
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(2.dp.toPx()))
            }
        }
    }
}
@Composable
private fun CumulativeChart(a: List<Double>, b: List<Double>, targetLux: Double?, maxLux: Double) {
    Canvas(Modifier.fillMaxWidth().height(164.dp)) {
        val left = 42.dp.toPx(); val top = 10.dp.toPx()
        val width = size.width - left - 8.dp.toPx(); val height = size.height - top - 34.dp.toPx()
        val xMax = maxLux.coerceAtLeast(1e-9)
        drawAxisTicks(left, top, width, height, (0..4).map { ChartAnnotations.formatPtBr(xMax * it / 4.0) },
            listOf("0","25","50","75","100"), "limiar de iluminância (lx)", "área ≥ (%)")
        if (targetLux != null && targetLux >= 0.0) {
            val x = left + width * (targetLux / xMax).toFloat().coerceIn(0f, 1f)
            drawLine(Color.Yellow, androidx.compose.ui.geometry.Offset(x, top), androidx.compose.ui.geometry.Offset(x, top + height),
                1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f,4f)))
            drawValueLabel("Meta " + ChartAnnotations.formatPtBr(targetLux) + " lx", x + 3f, top + 10f, android.graphics.Color.YELLOW)
        }
        listOf(a to SimIluSeriesA, b to SimIluSeriesB).forEach { (values, color) ->
            if (values.isNotEmpty()) {
                val path = Path()
                values.forEachIndexed { i, value ->
                    val x = left + width * i / (values.size - 1).coerceAtLeast(1)
                    val y = top + height - height * (value / 100.0).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(2.dp.toPx()))
            }
        }
    }
}
@Composable
private fun NormalizedMetricsChart(metrics: List<Pair<String, Pair<Double, Double>>>) {
    Canvas(Modifier.fillMaxWidth().height(164.dp)) {
        val maxRatio = metrics.maxOfOrNull { if (it.second.first > 0.0) it.second.second / it.second.first * 100.0 else 0.0 }?.coerceAtLeast(100.0) ?: 100.0
        val left = 42.dp.toPx(); val top = 10.dp.toPx()
        val width = size.width - left - 8.dp.toPx(); val height = size.height - top - 34.dp.toPx()
        val group = width / metrics.size.coerceAtLeast(1)
        drawAxisTicks(left, top, width, height, metrics.map { it.first },
            (0..4).map { ChartAnnotations.formatPtBr(maxRatio * it / 4.0) }, "métrica", "valor relativo (%)")
        metrics.forEachIndexed { index, metric ->
            val aValue = 100.0
            val bValue = if (metric.second.first > 0.0) metric.second.second / metric.second.first * 100.0 else 0.0
            val ah = height * (aValue / maxRatio).toFloat(); val bh = height * (bValue / maxRatio).toFloat()
            val xa = left + index * group + group * .08f; val xb = left + index * group + group * .52f
            drawRect(SimIluSeriesA, androidx.compose.ui.geometry.Offset(xa, top + height - ah), androidx.compose.ui.geometry.Size(group * .34f, ah))
            drawRect(SimIluSeriesB, androidx.compose.ui.geometry.Offset(xb, top + height - bh), androidx.compose.ui.geometry.Size(group * .34f, bh))
            drawValueLabel("100", xa + group * .1f, top + height - ah - 3f, android.graphics.Color.RED)
            drawValueLabel(ChartAnnotations.formatPtBr(bValue), xb + group * .05f, top + height - bh - 3f, android.graphics.Color.BLUE)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Série A", color = SimIluSeriesA, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        Text("Série B", color = SimIluSeriesB, fontSize = MaterialTheme.typography.labelSmall.fontSize)
    }
}
@Composable
private fun HistogramChart(a: List<Int>, b: List<Int>, thresholds: List<Double>) {
    Canvas(Modifier.fillMaxWidth().height(164.dp)) {
        val maximum = (a + b).maxOrNull()?.coerceAtLeast(1) ?: 1
        val n = maxOf(a.size, b.size).coerceAtLeast(1)
        val left = 42.dp.toPx(); val top = 12.dp.toPx()
        val width = size.width - left - 8.dp.toPx(); val height = size.height - top - 48.dp.toPx()
        val group = width / n
        val tickIndices = (0..4).map { (n * it / 4).coerceIn(0, n) }
        val xLabels = tickIndices.map { index ->
            ChartAnnotations.formatPtBr(thresholds.getOrNull(index) ?: 0.0)
        }
        drawAxisTicks(left, top, width, height, xLabels,
            (0..4).map { ChartAnnotations.formatPtBr(maximum.toDouble() * it / 4.0) },
            "iluminância (lx)", "quantidade de pontos")
        for (i in 0 until n) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            val ah = height * av / maximum.toFloat()
            val bh = height * bv / maximum.toFloat()
            val x = left + i * group
            val xa = x + group * .08f
            val xb = x + group * .52f
            drawRect(SimIluSeriesA, androidx.compose.ui.geometry.Offset(xa, top + height - ah), androidx.compose.ui.geometry.Size(group * .38f, ah))
            drawRect(SimIluSeriesB, androidx.compose.ui.geometry.Offset(xb, top + height - bh), androidx.compose.ui.geometry.Size(group * .38f, bh))
            if (av > 0) drawValueLabel(av.toString(), xa + group * .19f, top + height - ah - 2.dp.toPx(), android.graphics.Color.RED, 8f)
            if (bv > 0) drawValueLabel(bv.toString(), xb + group * .19f, top + height - bh - 2.dp.toPx(), android.graphics.Color.BLUE, 8f)
        }
        drawColorLegend(left + width - 116.dp.toPx(), top + 2.dp.toPx(), 108.dp.toPx(),
            listOf(SimIluSeriesA, SimIluSeriesB), listOf("A", "B"), "pontos")
    }
}
@Composable
private fun MaxSpanSection(state: CompareTabState, vm: CompareViewModel, onStart: () -> Unit, onCancel: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FilterChip(selected = !state.spanSweepByHeight, onClick = { vm.update { it.copy(spanSweepByHeight = false, spanSweep = emptyList()) } }, label = { Text("Variar vão", fontSize = MaterialTheme.typography.bodySmall.fontSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
            FilterChip(selected = state.spanSweepByHeight, onClick = { vm.update { it.copy(spanSweepByHeight = true, spanSweep = emptyList()) } }, label = { Text("Variar altura", fontSize = MaterialTheme.typography.bodySmall.fontSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onStart, enabled = !state.spanSweepRunning && !state.calculationRunning && state.iesA != null && state.iesB != null) {
                Text(if (state.spanSweepByHeight) "Executar varredura" else "Calcular vão máximo V1–V5")
            }
            Spacer(Modifier.width(8.dp))
            if (state.spanSweepRunning) OutlinedButton(onClick = onCancel) { Text("Cancelar") }
        }
        if (state.spanSweepRunning) {
            LinearProgressIndicator(progress = { state.spanSweepProgress / 100f }, modifier = Modifier.fillMaxWidth())
            Text(if (state.spanSweepByHeight) "Calculando alturas: ${state.spanSweepProgress}%" else "Calculando vãos: ${state.spanSweepProgress}%", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        }
        if (state.spanSweep.isEmpty()) {
            EmptySection("Varredura paramétrica", if (state.spanSweepByHeight) "Varredura de 4 a 20 m de altura, em passos de 1 m." else "Varredura de 1 a 80 m de vão, em passos de 0,1 m. É executada somente quando solicitada.")
        } else {
            val emTarget = state.targetEm.toDecimalOrNull()
            val eminTarget = state.targetEmin.toDecimalOrNull()
            val u0Target = state.targetU0.toDecimalOrNull()
            val udTarget = state.targetUd.toDecimalOrNull()
            val hasTargets = emTarget != null || eminTarget != null || u0Target != null || udTarget != null
            fun passes(em: Double, emin: Double, u0: Double, ud: Double): Boolean = hasTargets &&
                (emTarget == null || em >= emTarget) &&
                (eminTarget == null || emin >= eminTarget) &&
                (u0Target == null || u0 >= u0Target) &&
                (udTarget == null || ud >= udTarget)
            val sweepComplete = !state.spanSweepRunning && state.spanSweepProgress >= 100
            val maxA = if (sweepComplete) state.spanSweep.filter { passes(it.emA, it.eminA, it.u0A, it.udA) }.maxOfOrNull { it.spacing } else null
            val maxB = if (sweepComplete) state.spanSweep.filter { passes(it.emB, it.eminB, it.u0B, it.udB) }.maxOfOrNull { it.spacing } else null
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(if (state.spanSweepByHeight) "EM MÉDIA × ALTURA" else "EM MÉDIA × VÃO", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    SpanSweepChart(state.spanSweep, true, state.targetEm.toDecimalOrNull(), maxA, maxB)
                    Text(if (state.spanSweepByHeight) "U₀ × ALTURA" else "U₀ × VÃO", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    SpanSweepChart(state.spanSweep, false, state.targetU0.toDecimalOrNull(), maxA, maxB)
                    Text(if (state.spanSweepByHeight) "Altura de montagem (m): 4–20" else "Vão entre postes (m): 1–80", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    if (hasTargets || state.spanSweepByHeight) Text((if (!sweepComplete) "Varredura incompleta — máximo ainda não validado. " else (if (state.spanSweepByHeight) "Maior altura" else "Maior vão") + " conforme metas: A " + (maxA?.toInt()?.toString() ?: "—") + " m • B " + (maxB?.toInt()?.toString() ?: "—") + " m"),
                        color = if (sweepComplete) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    if (!state.spanSweepByHeight && sweepComplete) {
                        val vehicleClasses = listOf(Triple("V5", 5.0, 0.20), Triple("V4", 10.0, 0.20), Triple("V3", 15.0, 0.20), Triple("V2", 20.0, 0.30), Triple("V1", 30.0, 0.40))
                        Divider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text("VÃO MÁXIMO POR CLASSE V (ILUMINÂNCIA)", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                        Text("Aprovação com Em ≥ requisito e U₀ = Emin/Em ≥ requisito. Varredura de 1 a 80 m, em passos de 0,1 m.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Classe", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize); Text("A", color = SimIluSeriesA, fontSize = MaterialTheme.typography.labelSmall.fontSize); Text("B", color = SimIluSeriesB, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
                        vehicleClasses.forEach { (className, requiredEm, requiredU0) ->
                            val spanA = state.spanSweep.filter { it.emA >= requiredEm && it.u0A >= requiredU0 }.maxOfOrNull { it.spacing }
                            val spanB = state.spanSweep.filter { it.emB >= requiredEm && it.u0B >= requiredU0 }.maxOfOrNull { it.spacing }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(0.8f)) {
                                    Text(className, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                                    Text("${requiredEm.toUi()} lx · U₀ ≥ ${String.format(Locale("pt", "BR"), "%.2f", requiredU0)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                                }
                                Text(spanA?.let { if (it >= 80.0) "Passa em ≥ 80 m*" else "Passa até ${it.toUi()} m" } ?: "Não atende", modifier = Modifier.weight(1.1f), color = if (spanA != null) SimIluSeriesA else MaterialTheme.colorScheme.error, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 2)
                                Text(spanB?.let { if (it >= 80.0) "Passa em ≥ 80 m*" else "Passa até ${it.toUi()} m" } ?: "Não atende", modifier = Modifier.weight(1.1f), color = if (spanB != null) SimIluSeriesB else MaterialTheme.colorScheme.error, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 2)
                            }
                        }
                        Text("Premissa: esta verificação usa somente iluminância horizontal média e uniformidade U₀. Não avalia luminância, uniformidade longitudinal Uₗ, TI ou SR; portanto, não substitui a verificação normativa completa.", color = MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    }
                    if (!state.spanSweepByHeight && maxA != null && maxB != null) {
                        val polesA = br.com.similu.photometry.ComparisonAnalytics.poleCountPerKm(state.roadConfig, maxA)
                        val polesB = br.com.similu.photometry.ComparisonAnalytics.poleCountPerKm(state.roadConfig, maxB)
                        val saving = polesB - polesA
                        val percent = if (polesB > 0.0) saving / polesB * 100.0 else 0.0
                        Text("Postes/km nos vãos máximos: A ${String.format(Locale("pt","BR"), "%.1f", polesA)} • B ${String.format(Locale("pt","BR"), "%.1f", polesB)}. Diferença A−B: ${String.format(Locale("pt","BR"), "%+.1f", polesA - polesB)} postes/km (${String.format(Locale("pt","BR"), "%+.1f%%", -percent)} de A em relação a B).",
                            color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    } else if (!hasTargets && state.spanSweepByHeight) Text("Preencha pelo menos uma meta em Metas para identificar a maior altura admissível.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                    else if (maxA == null && maxB == null) Text("Nenhuma das duas luminárias atende às metas informadas dentro da faixa varrida.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                    else Text("Somente uma das luminárias atende às metas na faixa varrida; consulte o maior vão/altura acima.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                }
            }
        }
    }
}

@Composable
private fun SpanSweepChart(points: List<br.com.similu.photometry.SpanSweepPoint>, plotEm: Boolean, target: Double?, maxA: Double?, maxB: Double?) {
    Canvas(Modifier.fillMaxWidth().height(164.dp)) {
        if (points.isEmpty()) return@Canvas
        val values = points.flatMap { if (plotEm) listOf(it.emA, it.emB) else listOf(it.u0A, it.u0B) }
        val min = values.minOrNull() ?: 0.0; val max = values.maxOrNull()?.coerceAtLeast(min + .001) ?: 1.0
        val left = 42.dp.toPx(); val top = 10.dp.toPx()
        val width = size.width - left - 8.dp.toPx(); val height = size.height - top - 34.dp.toPx()
        drawAxisTicks(left, top, width, height,
            listOf(points.first().spacing, points[points.size / 2].spacing, points.last().spacing).map { ChartAnnotations.formatPtBr(it) },
            listOf(min, (min + max) / 2.0, max).map { ChartAnnotations.formatPtBr(it) },
            "vão / altura (m)", if (plotEm) "iluminância (lx)" else "uniformidade U₀")
        if (target != null && max > min) {
            val y = top + height - ((target - min) / (max - min)).toFloat().coerceIn(0f,1f) * height
            drawLine(Color.Yellow, androidx.compose.ui.geometry.Offset(left,y), androidx.compose.ui.geometry.Offset(left+width,y), 1.dp.toPx(),
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f,4f)))
            drawValueLabel("Meta ${ChartAnnotations.formatPtBr(target)} ${if (plotEm) "lx" else "U₀"}", left + 4.dp.toPx(), y - 3.dp.toPx(), android.graphics.Color.YELLOW, 8f)
        }
        listOf(maxA to SimIluSeriesA, maxB to SimIluSeriesB).forEach { (limit,color) ->
            val index = limit?.let { v -> points.indexOfLast { it.spacing <= v } } ?: -1
            if (index >= 0 && points.size > 1) {
                val x = left + width * index / (points.size - 1)
                drawLine(color, androidx.compose.ui.geometry.Offset(x,top), androidx.compose.ui.geometry.Offset(x,top+height), 1.2.dp.toPx())
            }
        }
        drawColorLegend(left + width - 105.dp.toPx(), top + 2.dp.toPx(), 98.dp.toPx(),
            listOf(SimIluSeriesA, SimIluSeriesB), listOf("A", "B"), if (plotEm) "lx" else "U₀")
        listOf(SimIluSeriesA, SimIluSeriesB).forEachIndexed { index,color ->
            val path = Path()
            points.forEachIndexed { i,p ->
                val v = if (plotEm) { if (index==0) p.emA else p.emB } else { if(index==0) p.u0A else p.u0B }
                val x = left + width * i / (points.size - 1).coerceAtLeast(1)
                val y = top + height - ((v-min)/(max-min)).toFloat() * height
                if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
            }
            drawPath(path,color,style=Stroke(2.dp.toPx()))
        }
    }
}
@Composable
private fun TargetsSection(state: CompareTabState, vm: CompareViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Preencha as metas do projeto; não há valores normativos pré-configurados.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        TargetField("Em mínimo (lx)", state.targetEm) { vm.update { s -> s.copy(targetEm = it) } }
        TargetField("Emin mínimo (lx)", state.targetEmin) { vm.update { s -> s.copy(targetEmin = it) } }
        TargetField("U₀ mínimo", state.targetU0) { vm.update { s -> s.copy(targetU0 = it) } }
        TargetField("Ud mínimo", state.targetUd) { vm.update { s -> s.copy(targetUd = it) } }
        val r = state.result
        if (r != null) {
            listOf("Em" to (state.targetEm to (r.a.average to r.b.average)),
                "Emin" to (state.targetEmin to (r.a.minimum to r.b.minimum)),
                "U₀" to (state.targetU0 to (r.a.uniformity to r.b.uniformity)),
                "Ud" to (state.targetUd to ((if (r.a.maximum > 0.0) r.a.minimum / r.a.maximum else 0.0) to (if (r.b.maximum > 0.0) r.b.minimum / r.b.maximum else 0.0)))).forEach { (label, data) ->
                val target = data.first.toDecimalOrNull()
                if (target != null) Text("$label: A ${if (data.second.first >= target) "✓" else "✗"}   B ${if (data.second.second >= target) "✓" else "✗"}", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            }
        }
        Text("Ud e os perfis de calçada serão avaliados quando a grade de análise for estendida para separar essas regiões.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
    }
}

@Composable
private fun TargetField(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
}

@Composable
private fun CompareSectionContent(
    state: CompareTabState,
    vm: CompareViewModel,
    onStartSweep: (CompareTabState) -> Unit,
    onCancelSweep: () -> Unit
) {
    when (state.section) {
        CompareSection.RESUMO -> SummarySection(state, vm)
        CompareSection.CURVAS -> CurvesSection(state, vm)
        CompareSection.SOLIDO_3D -> PhotometricSolidSection(state)
        CompareSection.VIA -> MapsSection(state, vm)
        CompareSection.RENDER -> br.com.similu.photometry.ui.PhotometricRenderSection(state)
        CompareSection.CLASSIFICACAO -> PhotometricClassificationSection(state)
        CompareSection.UTILIZACAO -> UtilizationSection(state)
        CompareSection.EQUIVALENCIA -> EquivalenceSection(state, vm)
        CompareSection.RELATORIO -> ReportSection(state, vm)
        CompareSection.PERFIS -> ProfilesSection(state, vm)
        CompareSection.VAO_MAXIMO -> MaxSpanSection(state, vm, { onStartSweep(state) }, onCancelSweep)
        CompareSection.METAS -> TargetsSection(state, vm)
    }
}

@Composable
private fun PhotometricClassificationSection(state: CompareTabState) {
    Phase7ClassificationSection(state)
}

@Composable
private fun UtilizationSection(state: CompareTabState) {
    Phase7UtilizationSection(state)
}

@Composable
private fun EquivalenceSection(state: CompareTabState, vm: CompareViewModel) {
    Phase8EquivalenceSection(state, vm)
}

@Composable
private fun ReportSection(state: CompareTabState, vm: CompareViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prefs by remember(context) { mutableStateOf(ReportPreferencesStore.load(context)) }
    var pngMenu by remember { mutableStateOf(false) }
    var generatedPdf by remember { mutableStateOf<java.io.File?>(null) }
    fun changePrefs(next: ReportPreferences) {
        prefs = next
        ReportPreferencesStore.save(context, next)
    }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            changePrefs(prefs.copy(logoUri = it.toString()))
        }
    }
    val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            scope.launch {
                runCatching {
                    val loaded = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(it)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                            Phase9ReportExporter.decodeComparison(reader.readText())
                        } ?: error("Nao foi possivel ler o arquivo.")
                    }
                    vm.update { loaded.copy(section = CompareSection.RESUMO) }
                    android.widget.Toast.makeText(context, "comparação carregada. Execute Comparar para recalcular os resultados.", android.widget.Toast.LENGTH_LONG).show()
                }.onFailure { error ->
                    android.widget.Toast.makeText(context, error.message ?: "Falha ao abrir comparação.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    val reportState = state.copy(
        energyHoursPerYear = prefs.hoursPerYear,
        energyTariff = prefs.tariff
    )
    val options = prefs.options()
    fun exportFile(action: suspend () -> Unit) {
        scope.launch {
            runCatching { action() }.onFailure {
                android.widget.Toast.makeText(context, it.message ?: "Falha na exportacao.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("IDENTIFICAÇÃO DO RELATÓRIO", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
        OutlinedTextField(prefs.company, { changePrefs(prefs.copy(company = it)) }, label = { Text("Empresa") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(prefs.project, { changePrefs(prefs.copy(project = it)) }, label = { Text("Projeto") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(prefs.responsible, { changePrefs(prefs.copy(responsible = it)) }, label = { Text("Responsável técnico") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(prefs.responsibleCrea, { changePrefs(prefs.copy(responsibleCrea = it)) }, label = { Text("CREA/CAU (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(prefs.artNumber, { changePrefs(prefs.copy(artNumber = it)) }, label = { Text("ART/RRT (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SimIluActionButton(18, if (prefs.logoUri.isBlank()) "Adicionar logo" else "Trocar logo", { logoPicker.launch(arrayOf("image/*")) }, SimIluEmphasis.Secondary)
            if (prefs.logoUri.isNotBlank()) {
                Text("Logo selecionada", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                SimIluActionButton(15, "Remover", { changePrefs(prefs.copy(logoUri = "")) }, SimIluEmphasis.Secondary)
            }
        }
        Text("PARÂMETROS DO RELATÓRIO", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(prefs.hoursPerYear, { changePrefs(prefs.copy(hoursPerYear = it)) }, label = { Text("Horas/ano") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(prefs.tariff, { changePrefs(prefs.copy(tariff = it)) }, label = { Text("Tarifa R$/kWh") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(prefs.standardReference, { changePrefs(prefs.copy(standardReference = it)) }, label = { Text("Norma de referência (ex.: ABNT NBR 5101)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(prefs.lightingClass, { changePrefs(prefs.copy(lightingClass = it)) }, label = { Text("Classe de iluminação (ex.: V2, P2)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(prefs.pavement, { changePrefs(prefs.copy(pavement = it)) }, label = { Text("Pavimento (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SimIluChip("Delta A − B", prefs.deltaConvention == "A_MINUS_B", { changePrefs(prefs.copy(deltaConvention = "A_MINUS_B")) })
            SimIluChip("Delta B − A", prefs.deltaConvention == "B_MINUS_A", { changePrefs(prefs.copy(deltaConvention = "B_MINUS_A")) })
        }
        OutlinedTextField(prefs.reachThresholdLux, { changePrefs(prefs.copy(reachThresholdLux = it)) }, label = { Text("Limiar de alcance (lx)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            SimIluChip("Escala DIALux", !prefs.logarithmicScale, { changePrefs(prefs.copy(logarithmicScale = false)) })
            SimIluChip("Logaritmica", prefs.logarithmicScale, { changePrefs(prefs.copy(logarithmicScale = true)) })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Suavizacao padrao do polar", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            Switch(checked = prefs.polarSmoothing, onCheckedChange = { changePrefs(prefs.copy(polarSmoothing = it)) })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Anexar tabela de candelas ao PDF", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            Switch(checked = prefs.includeCandelaAppendix, onCheckedChange = { changePrefs(prefs.copy(includeCandelaAppendix = it)) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SimIluChip("Português", prefs.language == "Português", { changePrefs(prefs.copy(language = "Português")) })
            SimIluChip("English", prefs.language == "English", { changePrefs(prefs.copy(language = "English")) })
        }
        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .25f))
        Text("EXPORTAR", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
        SimIluActionButton(18, "Exportar relatório PDF A4", {
            if (state.result == null || state.stale) {
                android.widget.Toast.makeText(context, "Atualize a comparação antes de exportar.", android.widget.Toast.LENGTH_SHORT).show()
            } else exportFile {
                val file = withContext(Dispatchers.IO) { Phase9ReportExporter.createPdf(context, reportState, options) }
                generatedPdf = file
            }
        }, SimIluEmphasis.Primary, Modifier.fillMaxWidth())
        SimIluActionButton(18, "Exportar relatório HTML", {
            if (state.result == null || state.stale) android.widget.Toast.makeText(context, "Atualize a comparação antes de exportar.", android.widget.Toast.LENGTH_SHORT).show()
            else exportFile {
                val file = withContext(Dispatchers.IO) { Phase9ReportExporter.createHtml(context, reportState, options) }
                Phase9ReportExporter.share(context, file, "text/html", "Compartilhar relatório HTML SimIlu")
            }
        }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth())
        SimIluActionButton(18, "Exportar metricas CSV", {
            if (state.result == null || state.stale) android.widget.Toast.makeText(context, "Atualize a comparação antes de exportar.", android.widget.Toast.LENGTH_SHORT).show()
            else exportFile {
                val file = withContext(Dispatchers.IO) { Phase9ReportExporter.createCsv(context, reportState, options) }
                Phase9ReportExporter.share(context, file, "text/csv")
            }
        }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth())
        SimIluActionButton(18, "Exportar tabela de candelas CSV", {
            if (state.iesA == null || state.iesB == null) android.widget.Toast.makeText(context, "Importe as duas fotometrias.", android.widget.Toast.LENGTH_SHORT).show()
            else exportFile {
                val file = withContext(Dispatchers.IO) { Phase9ReportExporter.createCandelaCsv(context, reportState) }
                Phase9ReportExporter.share(context, file, "text/csv")
            }
        }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth())
        Box {
            SimIluActionButton(18, "Exportar grafico PNG  ⋮", { pngMenu = true }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth())
            DropdownMenu(expanded = pngMenu, onDismissRequest = { pngMenu = false }) {
                listOf(
                    "Polar" to "polar", "I×γ" to "cartesian", "I×C" to "cartesian_c",
                    "Isocandela A" to "isocandela_a", "Isocandela B" to "isocandela_b",
                    "Mapa de lux A" to "map_a", "Mapa de lux B" to "map_b",
                    "Diferenca A-B" to "map_difference", "Perfis" to "profiles"
                ).forEach { (label, key) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = {
                        pngMenu = false
                        if (state.result == null || state.stale) {
                            android.widget.Toast.makeText(context, "Atualize a comparação antes de exportar.", android.widget.Toast.LENGTH_SHORT).show()
                        } else exportFile {
                            val file = withContext(Dispatchers.IO) { Phase9ReportExporter.createChartPng(context, reportState, key, options) }
                            Phase9ReportExporter.share(context, file, "image/png", "Compartilhar grafico SimIlu")
                        }
                    })
                }
            }
        }
        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .25f))
        Text("SALVAR E REABRIR COMPARAÇÃO", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.titleSmall.fontSize)
        SimIluActionButton(18, "Salvar comparação (JSON)", {
            if (state.iesA == null || state.iesB == null) android.widget.Toast.makeText(context, "Importe as duas fotometrias.", android.widget.Toast.LENGTH_SHORT).show()
            else exportFile {
                val json = withContext(Dispatchers.IO) { Phase9ReportExporter.encodeComparison(reportState) }
                val file = withContext(Dispatchers.IO) { java.io.File(context.cacheDir, "similu-comparação.json").apply { writeText(json, Charsets.UTF_8) } }
                Phase9ReportExporter.share(context, file, "application/json", "Salvar ou compartilhar comparação")
            }
        }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth())
        SimIluActionButton(18, "Abrir comparação JSON", { jsonPicker.launch(arrayOf("application/json", "text/plain", "*/*")) }, SimIluEmphasis.Secondary, Modifier.fillMaxWidth())
        if (state.result == null || state.stale) {
            Text("A comparação carregada ou alterada precisa ser recalculada na aba Resumo antes da geração do relatório.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        } else {
            Text("relatório pronto para " + state.nameA + " × " + state.nameB + ".", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        }
    }
    generatedPdf?.let { file ->
        AlertDialog(
            onDismissRequest = { generatedPdf = null },
            title = { Text("Relatório PDF gerado") },
            text = { Text("O arquivo está pronto. Você pode abri-lo no leitor instalado ou compartilhar uma cópia.") },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { Phase9ReportExporter.open(context, file) }
                        .onFailure { android.widget.Toast.makeText(context, it.message ?: "Não foi possível abrir o PDF.", android.widget.Toast.LENGTH_LONG).show() }
                    generatedPdf = null
                }) { Text("Abrir") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        runCatching { Phase9ReportExporter.share(context, file, "application/pdf") }
                            .onFailure { android.widget.Toast.makeText(context, it.message ?: "Não foi possível compartilhar o PDF.", android.widget.Toast.LENGTH_LONG).show() }
                        generatedPdf = null
                    }) { Text("Compartilhar") }
                    TextButton(onClick = { generatedPdf = null }) { Text("Fechar") }
                }
            }
        )
    }
}

@Composable
private fun EmptySection(title: String, message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) { Text(title, color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.bodySmall.fontSize); Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize) }
    }
}

@Composable
private fun DialuxLegend(logarithmic: Boolean = false) {
    val colors = listOf(Color.Black, Color(0xFF7A00B8), Color.Blue, Color.Cyan, Color.Green, Color.Yellow, Color(0xFFFF6B00), Color.Red, Color.White)
    val labels = if (logarithmic) listOf("0", "0,5", "1", "2", "5", "10", "20", "30", "≥30")
        else listOf("0", "1,25", "2,5", "3,75", "5", "6,25", "7,5", "8,75", "10")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        colors.forEachIndexed { index, color ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(8.dp).background(color))
                Text(labels[index], color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
        }
        Text("lx", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
    }
}

@Composable
private fun DifferenceLegend() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(12.dp).background(SimIluSeriesA))
        Text("A menor", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        Box(Modifier.size(12.dp).background(Color.White))
        Text("Igual", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        Box(Modifier.size(12.dp).background(SimIluSeriesB))
        Text("A maior", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
    }
}

@Composable
private fun HeatmapPanel(
    label: String, values: List<Double>, nx: Int, ny: Int, modifier: Modifier,
    config: RoadConfig, xCoordinates: List<Double>, yCoordinates: List<Double>, selectedIndex: Int?, dashedContours: Boolean, logarithmic: Boolean = false, onTap: (Int) -> Unit
) {
    val signature = remember(values, nx, ny, config, selectedIndex, logarithmic, dashedContours) {
        mapRenderSignature(nx, ny, values.size, values.hashCode(), roadWidth = config.roadWidth,
            spacing = config.spacing, mountingHeight = config.mountingHeight, sidewalkWidth = config.sidewalkWidth,
            mapMode = if (dashedContours) "AUXILIAR_TRACEJADA" else "MAPA",
            logarithmic = logarithmic, selectedIndex = selectedIndex)
    }
    val canvasSize = remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val axisLeft = with(density) { 46.dp.toPx() }
    val axisTop = with(density) { 8.dp.toPx() }
    val axisRight = with(density) { 8.dp.toPx() }
    val axisBottom = with(density) { 38.dp.toPx() }
    val plotWidthPx = (canvasSize.value.width - axisLeft - axisRight).toInt().coerceAtLeast(0)
    val plotHeightPx = (canvasSize.value.height - axisTop - axisBottom).toInt().coerceAtLeast(0)
    val renderWidth = plotWidthPx.takeIf { it > 0 }?.coerceIn(256, 1024) ?: 0
    val renderHeight = if (renderWidth > 0 && plotWidthPx > 0 && plotHeightPx > 0)
        (renderWidth.toFloat() * plotHeightPx / plotWidthPx).toInt().coerceIn(256, 1536) else 0
    val bitmapResult by produceState<Result<Bitmap>?>(null, signature, canvasSize.value, axisLeft, axisTop, axisRight, axisBottom) {
        value = if (renderWidth <= 0 || renderHeight <= 0) null else runCatching {
            withContext(Dispatchers.Default) {
                MapBitmapRenderer.heatmap(values, nx, ny, config, selectedIndex, logarithmic, dashedContours, renderWidth, renderHeight)
            }
        }.onFailure { if (it is CancellationException) throw it }
    }
    val bitmap = bitmapResult?.getOrNull()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, maxLines = 1)
        Canvas(Modifier.fillMaxWidth().height(220.dp).onSizeChanged { canvasSize.value = it }.background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.medium)
            .pointerInput(nx, ny, config, axisLeft, axisTop, axisRight, axisBottom) {
                detectTapGestures { tap ->
                    val drawW = size.width - axisLeft - axisRight
                    val drawH = size.height - axisTop - axisBottom
                    val left = axisLeft; val top = axisTop
                    if (drawW > 0f && drawH > 0f && tap.x in left..(left + drawW) && tap.y in top..(top + drawH)) {
                        val ix = (((tap.x - left) / drawW) * (nx - 1)).toInt().coerceIn(0, nx - 1)
                        val iy = (((tap.y - top) / drawH) * (ny - 1)).toInt().coerceIn(0, ny - 1)
                        onTap(iy * nx + ix)
                    }
                }
            }) {
            bitmap?.let {
                drawImage(it.asImageBitmap(), dstOffset = IntOffset(axisLeft.toInt(), axisTop.toInt()),
                    dstSize = IntSize(plotWidthPx.coerceAtLeast(1), plotHeightPx.coerceAtLeast(1)))
            }
            val xMin = xCoordinates.firstOrNull() ?: -(config.roadWidth / 2.0 + config.sidewalkWidth)
            val xMax = xCoordinates.lastOrNull() ?: (config.roadWidth / 2.0 + config.sidewalkWidth)
            val yMin = yCoordinates.firstOrNull() ?: -2.0 * config.spacing
            val yMax = yCoordinates.lastOrNull() ?: 2.0 * config.spacing
            drawAxisTicks(axisLeft, axisTop, plotWidthPx.toFloat(), plotHeightPx.toFloat(),
                (0..4).map { ChartAnnotations.formatPtBr(xMin + (xMax - xMin) * it / 4.0) },
                (0..4).map { ChartAnnotations.formatPtBr(yMin + (yMax - yMin) * it / 4.0) },
                "x transversal (m)", "y longitudinal (m)")
        }
        if (bitmapResult?.isFailure == true) MapRenderFailureCard()
    }
}
@Composable
private fun ComparisonMapCanvas(
    label: String, a: List<Double>, b: List<Double>, nx: Int, ny: Int, config: RoadConfig,
    xCoordinates: List<Double>, yCoordinates: List<Double>, selectedIndex: Int?, curtain: Float, logarithmic: Boolean = false, onTap: (Int) -> Unit, onCurtainChange: (Float) -> Unit
) {
    val signature = remember(a, b, nx, ny, config, selectedIndex, curtain, logarithmic) {
        mapRenderSignature(nx, ny, a.size, a.hashCode(), b.hashCode(), curtain,
            config.roadWidth, config.spacing, config.mountingHeight, "CORTINA", logarithmic, selectedIndex, config.sidewalkWidth)
    }
    val canvasSize = remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val axisLeft = with(density) { 46.dp.toPx() }
    val axisTop = with(density) { 8.dp.toPx() }
    val axisRight = with(density) { 8.dp.toPx() }
    val axisBottom = with(density) { 38.dp.toPx() }
    val plotWidthPx = (canvasSize.value.width - axisLeft - axisRight).toInt().coerceAtLeast(0)
    val plotHeightPx = (canvasSize.value.height - axisTop - axisBottom).toInt().coerceAtLeast(0)
    val renderWidth = plotWidthPx.takeIf { it > 0 }?.coerceIn(256, 1024) ?: 0
    val renderHeight = if (renderWidth > 0 && plotWidthPx > 0 && plotHeightPx > 0)
        (renderWidth.toFloat() * plotHeightPx / plotWidthPx).toInt().coerceIn(256, 1536) else 0
    val bitmapResult by produceState<Result<Bitmap>?>(null, signature, canvasSize.value, axisLeft, axisTop, axisRight, axisBottom) {
        value = if (renderWidth <= 0 || renderHeight <= 0) null else runCatching {
            withContext(Dispatchers.Default) {
                MapBitmapRenderer.curtain(a, b, nx, ny, config, selectedIndex, curtain, logarithmic, renderWidth, renderHeight)
            }
        }.onFailure { if (it is CancellationException) throw it }
    }
    val bitmap = bitmapResult?.getOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        Canvas(Modifier.fillMaxWidth().height(220.dp).onSizeChanged { canvasSize.value = it }.background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.medium)
            .pointerInput(nx, ny, config, axisLeft, axisTop, axisRight, axisBottom) {
                detectTapGestures { tap ->
                    val drawW = size.width - axisLeft - axisRight
                    val drawH = size.height - axisTop - axisBottom
                    val left = axisLeft; val top = axisTop
                    if (drawW > 0f && drawH > 0f && tap.x in left..(left + drawW) && tap.y in top..(top + drawH)) {
                        val ix = (((tap.x - left) / drawW) * (nx - 1)).toInt().coerceIn(0, nx - 1)
                        val iy = (((tap.y - top) / drawH) * (ny - 1)).toInt().coerceIn(0, ny - 1)
                        onTap(iy * nx + ix)
                    }
                }
            }
            .pointerInput(nx, ny, config, axisLeft, axisTop, axisRight, axisBottom) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val plotWidth = (size.width - axisLeft - axisRight).coerceAtLeast(1f)
                    onCurtainChange(((change.position.x - axisLeft) / plotWidth).coerceIn(0.05f, 0.95f))
                }
            }) {
            bitmap?.let {
                drawImage(it.asImageBitmap(), dstOffset = IntOffset(axisLeft.toInt(), axisTop.toInt()),
                    dstSize = IntSize(plotWidthPx.coerceAtLeast(1), plotHeightPx.coerceAtLeast(1)))
            }
            val xMin = xCoordinates.firstOrNull() ?: -(config.roadWidth / 2.0 + config.sidewalkWidth)
            val xMax = xCoordinates.lastOrNull() ?: (config.roadWidth / 2.0 + config.sidewalkWidth)
            val yMin = yCoordinates.firstOrNull() ?: -2.0 * config.spacing
            val yMax = yCoordinates.lastOrNull() ?: 2.0 * config.spacing
            drawAxisTicks(axisLeft, axisTop, plotWidthPx.toFloat(), plotHeightPx.toFloat(),
                (0..4).map { ChartAnnotations.formatPtBr(xMin + (xMax - xMin) * it / 4.0) },
                (0..4).map { ChartAnnotations.formatPtBr(yMin + (yMax - yMin) * it / 4.0) },
                "x transversal (m)", "y longitudinal (m)")
        }
        if (bitmapResult?.isFailure == true) MapRenderFailureCard()
    }
}
@Composable
private fun HeatmapDifferenceCanvas(
    values: List<Double>, contourA: List<Double>, contourB: List<Double>, nx: Int, ny: Int, config: RoadConfig, xCoordinates: List<Double>, yCoordinates: List<Double>, limit: Double, ratio: Boolean,
    selectedIndex: Int?, logarithmic: Boolean = false, onTap: (Int) -> Unit
) {
    val signature = remember(values, contourA, contourB, nx, ny, config, limit, ratio, selectedIndex, logarithmic) {
        mapRenderSignature(nx, ny, values.size, values.hashCode(), 31 * contourA.hashCode() + contourB.hashCode(),
            limit.toFloat(), config.roadWidth, config.spacing, config.mountingHeight,
            if (ratio) "RAZAO" else "DIFERENCA", logarithmic, selectedIndex, config.sidewalkWidth)
    }
    val canvasSize = remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val axisLeft = with(density) { 46.dp.toPx() }
    val axisTop = with(density) { 8.dp.toPx() }
    val axisRight = with(density) { 8.dp.toPx() }
    val axisBottom = with(density) { 38.dp.toPx() }
    val plotWidthPx = (canvasSize.value.width - axisLeft - axisRight).toInt().coerceAtLeast(0)
    val plotHeightPx = (canvasSize.value.height - axisTop - axisBottom).toInt().coerceAtLeast(0)
    val renderWidth = plotWidthPx.takeIf { it > 0 }?.coerceIn(256, 1024) ?: 0
    val renderHeight = if (renderWidth > 0 && plotWidthPx > 0 && plotHeightPx > 0)
        (renderWidth.toFloat() * plotHeightPx / plotWidthPx).toInt().coerceIn(256, 1536) else 0
    val bitmapResult by produceState<Result<Bitmap>?>(null, signature, canvasSize.value, axisLeft, axisTop, axisRight, axisBottom) {
        value = if (renderWidth <= 0 || renderHeight <= 0) null else runCatching {
            withContext(Dispatchers.Default) {
                MapBitmapRenderer.difference(values, contourA, contourB, nx, ny, config, limit, ratio, selectedIndex, logarithmic, renderWidth, renderHeight)
            }
        }.onFailure { if (it is CancellationException) throw it }
    }
    val bitmap = bitmapResult?.getOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Canvas(Modifier.fillMaxWidth().height(220.dp).onSizeChanged { canvasSize.value = it }.background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.medium)
        .pointerInput(nx, ny, config, axisLeft, axisTop, axisRight, axisBottom) {
            detectTapGestures { tap ->
                val drawW = size.width - axisLeft - axisRight
                val drawH = size.height - axisTop - axisBottom
                val left = axisLeft; val top = axisTop
                if (drawW > 0f && drawH > 0f && tap.x in left..(left + drawW) && tap.y in top..(top + drawH)) {
                    val ix = (((tap.x - left) / drawW) * (nx - 1)).toInt().coerceIn(0, nx - 1)
                    val iy = (((tap.y - top) / drawH) * (ny - 1)).toInt().coerceIn(0, ny - 1)
                    onTap(iy * nx + ix)
                }
            }
        }) {
        bitmap?.let {
            drawImage(it.asImageBitmap(), dstOffset = IntOffset(axisLeft.toInt(), axisTop.toInt()),
                dstSize = IntSize(plotWidthPx.coerceAtLeast(1), plotHeightPx.coerceAtLeast(1)))
        }
        val xMin = xCoordinates.firstOrNull() ?: -(config.roadWidth / 2.0 + config.sidewalkWidth)
        val xMax = xCoordinates.lastOrNull() ?: (config.roadWidth / 2.0 + config.sidewalkWidth)
        val yMin = yCoordinates.firstOrNull() ?: -2.0 * config.spacing
        val yMax = yCoordinates.lastOrNull() ?: 2.0 * config.spacing
        drawAxisTicks(axisLeft, axisTop, plotWidthPx.toFloat(), plotHeightPx.toFloat(),
            (0..4).map { ChartAnnotations.formatPtBr(xMin + (xMax - xMin) * it / 4.0) },
            (0..4).map { ChartAnnotations.formatPtBr(yMin + (yMax - yMin) * it / 4.0) },
            "x transversal (m)", "y longitudinal (m)")
    }
    if (bitmapResult?.isFailure == true) MapRenderFailureCard()
    }
}
@Composable
private fun MapRenderFailureCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth()) {
        Text(
            "Não foi possível renderizar o mapa. Tente alternar a visualização ou reabrir a seção Via.",
            color = MaterialTheme.colorScheme.error, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.padding(10.dp)
        )
    }
}

private fun DrawScope.drawPhotometricGrid(values: List<Double>, nx: Int, ny: Int, config: RoadConfig, selectedIndex: Int?, logarithmic: Boolean = false) {
    if (nx <= 1 || ny <= 1 || values.size < nx * ny) return
    val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
    val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
    val scale = minOf(size.width / worldW, size.height / worldL)
    val drawW = worldW * scale; val drawH = worldL * scale
    val cw = drawW / nx; val ch = drawH / ny
    val left = (size.width - drawW) / 2f; val top = (size.height - drawH) / 2f
    val stops = listOf(Color.Black, Color(0xFF7A00B8), Color.Blue, Color.Cyan, Color.Green, Color.Yellow, Color(0xFFFF6B00), Color.Red, Color.White)
    val logLevels = listOf(0.0, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0)
    for (y in 0 until ny) for (x in 0 until nx) {
        val v = values[y * nx + x].coerceAtLeast(0.0)
        val t = if (!logarithmic) (v.coerceAtMost(10.0) / 10.0 * (stops.size - 1))
        else {
            val segment = (0 until logLevels.lastIndex).firstOrNull { v <= logLevels[it + 1] } ?: (logLevels.lastIndex - 1)
            val fraction = ((v - logLevels[segment]) / (logLevels[segment + 1] - logLevels[segment])).coerceIn(0.0, 1.0)
            (segment + fraction) / (logLevels.size - 1) * (stops.size - 1)
        }
        val bounded = t.coerceIn(0.0, (stops.size - 1).toDouble()).toFloat()
        val i = bounded.toInt().coerceIn(0, stops.lastIndex - 1)
        drawRect(androidx.compose.ui.graphics.lerp(stops[i], stops[i + 1], bounded - i),
            androidx.compose.ui.geometry.Offset(left + x * cw, top + y * ch),
            androidx.compose.ui.geometry.Size(cw + 0.5f, ch + 0.5f))
    }
    selectedIndex?.takeIf { it in values.indices }?.let { idx ->
        drawCircle(Color.White, 5.dp.toPx(), androidx.compose.ui.geometry.Offset(left + ((idx % nx) + .5f) * cw, top + ((idx / nx) + .5f) * ch), style = Stroke(2.dp.toPx()))
    }
}

private fun DrawScope.drawContours(values: List<Double>, nx: Int, ny: Int, config: RoadConfig, color: Color, dashed: Boolean, logarithmic: Boolean = false) {
    if (nx < 2 || ny < 2 || values.size < nx * ny) return
    val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
    val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
    val scale = minOf(size.width / worldW, size.height / worldL)
    val drawW = worldW * scale; val drawH = worldL * scale
    val cw = drawW / (nx - 1); val ch = drawH / (ny - 1)
    val left = (size.width - drawW) / 2f; val top = (size.height - drawH) / 2f
    val effect = if (dashed) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5f, 4f)) else null
    val thresholds = if (logarithmic) listOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0) else listOf(1.0, 2.0, 3.0, 5.0, 7.0, 10.0)
    for (threshold in thresholds) {
        for (y in 0 until ny - 1) for (x in 0 until nx - 1) {
            val v = listOf(values[y*nx+x], values[y*nx+x+1], values[(y+1)*nx+x+1], values[(y+1)*nx+x])
            val p = listOf(
                androidx.compose.ui.geometry.Offset(left + x*cw, top + y*ch),
                androidx.compose.ui.geometry.Offset(left + (x+1)*cw, top + y*ch),
                androidx.compose.ui.geometry.Offset(left + (x+1)*cw, top + (y+1)*ch),
                androidx.compose.ui.geometry.Offset(left + x*cw, top + (y+1)*ch)
            )
            val intersections = mutableListOf<androidx.compose.ui.geometry.Offset>()
            for (edge in 0..3) {
                val next = (edge + 1) % 4
                if ((v[edge] < threshold && v[next] >= threshold) || (v[edge] >= threshold && v[next] < threshold)) {
                    val t = ((threshold - v[edge]) / (v[next] - v[edge])).toFloat()
                    intersections += androidx.compose.ui.geometry.Offset(
                        p[edge].x + (p[next].x - p[edge].x) * t,
                        p[edge].y + (p[next].y - p[edge].y) * t)
                }
            }
            if (intersections.size >= 2) {
                drawLine(color.copy(alpha = .75f), intersections[0], intersections[1], 0.8.dp.toPx(), pathEffect = effect)
                if (intersections.size == 4) drawLine(color.copy(alpha = .75f), intersections[2], intersections[3], 0.8.dp.toPx(), pathEffect = effect)
            }
        }
    }
}

private fun loadPhotometry(uri: Uri, resolver: android.content.ContentResolver, scope: kotlinx.coroutines.CoroutineScope,
    onLoaded: (br.com.similu.ies.Photometry, String) -> Unit, onError: (String) -> Unit) {
    scope.launch {
        try {
            val raw = withContext(Dispatchers.IO) {
                resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Não foi possível ler o arquivo fotométrico.")
            }
            val name = uri.lastPathSegment?.substringAfterLast("/")?.substringAfterLast(":")
                ?.takeIf { it.isNotBlank() } ?: "curva"
            val parsed = withContext(Dispatchers.Default) {
                val normalized = raw.trimStart('\uFEFF', ' ', '\n', '\r')
                if (normalized.startsWith("IESNA", ignoreCase = true) ||
                    Regex("(?im)^TILT\\s*=").containsMatchIn(raw)
                ) IesParser.parse(raw) else EulumdatParser.parse(raw, name)
            }
            onLoaded(parsed, name)
        } catch (e: Exception) {
            onError(e.message ?: "Falha ao importar arquivo IES/LDT.")
        }
    }
}

private fun RoadConfig.summary() = "${roadWidth.toUi()} m pista • ${spacing.toUi()} m vão • ${mountingHeight.toUi()} m altura"
private fun CompareSection.label() = when (this) {
    CompareSection.RESUMO -> "Resumo"
    CompareSection.CURVAS -> "Curvas"
    CompareSection.SOLIDO_3D -> "Sólido 3D"
    CompareSection.VIA -> "Via"
    CompareSection.RENDER -> "Render"
    CompareSection.CLASSIFICACAO -> "Classificação"
    CompareSection.UTILIZACAO -> "Utilização"
    CompareSection.EQUIVALENCIA -> "Equivalência"
    CompareSection.RELATORIO -> "Relatório"
    CompareSection.PERFIS -> "Perfis"
    CompareSection.VAO_MAXIMO -> "Vão máx."
    CompareSection.METAS -> "Metas"
}
private fun CompareSection.glyph() = when (this) {
    CompareSection.RESUMO -> 4
    CompareSection.CURVAS -> 6
    CompareSection.SOLIDO_3D -> 13
    CompareSection.VIA -> 5
    CompareSection.RENDER -> 5
    CompareSection.CLASSIFICACAO -> 11
    CompareSection.UTILIZACAO -> 3
    CompareSection.EQUIVALENCIA -> 14
    CompareSection.RELATORIO -> 18
    CompareSection.PERFIS -> 7
    CompareSection.VAO_MAXIMO -> 10
    CompareSection.METAS -> 11
}
private fun CompareSection.shortLabel() = when (this) {
    CompareSection.RESUMO -> "R"
    CompareSection.CURVAS -> "C"
    CompareSection.SOLIDO_3D -> "3D"
    CompareSection.VIA -> "V"
    CompareSection.RENDER -> "Re"
    CompareSection.CLASSIFICACAO -> "Cl"
    CompareSection.UTILIZACAO -> "U"
    CompareSection.EQUIVALENCIA -> "Eq"
    CompareSection.RELATORIO -> "Rp"
    CompareSection.PERFIS -> "P"
    CompareSection.VAO_MAXIMO -> "Vm"
    CompareSection.METAS -> "M"
}
private fun String.toDecimalOrNull(): Double? = replace(",", ".").toDoubleOrNull()
private fun Double.toUi() = String.format(Locale("pt","BR"), "%.2f", this)
private fun percent(delta: Double, base: Double) = String.format(Locale("pt","BR"), "%+.1f%%", delta / kotlin.math.abs(base) * 100.0)
