package br.com.similu.comparison.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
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

private val Bg = Color(0xFF0A1020)
private val CardBg = Color(0xFF121D31)
private val Aqua = Color(0xFF42D9D0)
private val Muted = Color(0xFF9AA9C2)
private val Txt = Color(0xFFF3F6FF)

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
    val scope = rememberCoroutineScope()
    var calculationJob by remember { mutableStateOf<Job?>(null) }
    var spanSweepJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(config) { vm.initializeGeometry(config) }
    LaunchedEffect(state.section) {
        if (state.section != CompareSection.VAO_MAXIMO && vm.state.value.spanSweepRunning) {
            spanSweepJob?.cancel()
            vm.update { it.copy(spanSweepRunning = false) }
        }
    }

    fun updateCalculationParameters(autoDelayMs: Long? = null, transform: (CompareTabState) -> CompareTabState) {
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
                    val sweepValues = if (snapshot.spanSweepByHeight) (4..20).toList() else (10..100).toList()
                    sweepValues.forEachIndexed { index, axisValue ->
                        currentCoroutineContext().ensureActive()
                        val cfg = if (snapshot.spanSweepByHeight) snapshot.roadConfig.copy(mountingHeight = axisValue.toDouble())
                            else snapshot.roadConfig.copy(spacing = axisValue.toDouble())
                        val ma = LightingEngine.calculate(a, cfg, mfA, fluxA, tilt, rotA, refined)
                        val mb = LightingEngine.calculate(b, cfg, mfB, fluxB, tilt, rotB, refined)
                        output += br.com.similu.photometry.SpanSweepPoint(axisValue.toDouble(),
                            ma.average, ma.minimum, ma.uniformity, mb.average, mb.minimum, mb.uniformity,
                            if (ma.maximum > 0.0) ma.minimum / ma.maximum else 0.0,
                            if (mb.maximum > 0.0) mb.minimum / mb.maximum else 0.0)
                        withContext(Dispatchers.Main) {
                            vm.update { it.copy(spanSweep = output.toList(), spanSweepProgress = (index + 1) * 100 / sweepValues.size) }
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
            updateCalculationParameters(2000L) { old -> old.copy(iesA = p, nameA = n, powerA = p.inputWatts.takeIf { it > 0.0 }?.toUi().orEmpty()) }
        }, { message -> vm.update { it.copy(calculationError = message) } }) }
    }
    val pickerB = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { loadPhotometry(it, context.contentResolver, scope, { p, n ->
            updateCalculationParameters(2000L) { old -> old.copy(iesB = p, nameB = n, powerB = p.inputWatts.takeIf { it > 0.0 }?.toUi().orEmpty()) }
        }, { message -> vm.update { it.copy(calculationError = message) } }) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Bg).imePadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("COMPARAR", color = Txt, style = MaterialTheme.typography.titleLarge)
                    Text(state.nameA + "  ×  " + state.nameB, color = Muted, fontSize = 10.sp, maxLines = 1)
                    Text(state.roadConfig.summary(), color = Aqua, fontSize = 10.sp)
                }
                TextButton(onClick = onEditSimulation) { Text("Simulação", color = Aqua) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                LuminairePickerCard("A", state.nameA, state.powerA, state.mfA, state.fluxA, state.rotationA,
                    Modifier.weight(1f), { pickerA.launch(arrayOf("*/*")) },
                    { v -> updateCalculationParameters { it.copy(powerA = v) } },
                    { v -> updateCalculationParameters { it.copy(mfA = v) } },
                    { v -> updateCalculationParameters { it.copy(fluxA = v) } },
                    { updateCalculationParameters(300L) { it.copy(rotationA = (((it.rotationA.toDecimalOrNull() ?: 0.0) + 90.0) % 360.0).toInt().toString()) } })
                LuminairePickerCard("B", state.nameB, state.powerB, state.mfB, state.fluxB, state.rotationB,
                    Modifier.weight(1f), { pickerB.launch(arrayOf("*/*")) },
                    { v -> updateCalculationParameters { it.copy(powerB = v) } },
                    { v -> updateCalculationParameters { it.copy(mfB = v) } },
                    { v -> updateCalculationParameters { it.copy(fluxB = v) } },
                    { updateCalculationParameters(300L) { it.copy(rotationB = (((it.rotationB.toDecimalOrNull() ?: 0.0) + 90.0) % 360.0).toInt().toString()) } })
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { calculate(state) }, enabled = !state.calculationRunning,
                    modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Aqua, contentColor = Bg)) {
                    Text(if (state.calculationRunning) "Comparando…" else "Comparar")
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { vm.update { it.copy(geometryExpanded = !it.geometryExpanded) } }) {
                    Text(if (state.geometryExpanded) "Geometria ▲" else "Geometria ▼")
                }
            }
        }
        if (state.geometryExpanded) item {
            GeometryPanel(state.roadConfig, onChange = { next -> updateCalculationParameters(2000L) { it.copy(roadConfig = next) } },
                onUseSimulation = { updateCalculationParameters(2000L) { it.copy(roadConfig = config) } })
        }
        if (state.calculationError != null) item { Text(state.calculationError!!, color = Color(0xFFFF8A8A), fontSize = 11.sp) }
        if (state.stale && state.result != null) item {
            Text("Parâmetros alterados — resultado anterior preservado. Compare para atualizar.", color = Color(0xFFFFC66D), fontSize = 10.sp)
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val sections = CompareSection.values().toList()
                SingleChoiceSegmentedButtonRow {
                    sections.forEachIndexed { index, section ->
                        SegmentedButton(
                            selected = state.section == section,
                            onClick = { vm.update { it.copy(section = section) } },
                            shape = SegmentedButtonDefaults.itemShape(index, sections.size),
                            label = { Text(section.label(), fontSize = 12.sp, maxLines = 1) }
                        )
                    }
                }
            }
        }
        item(key = "section-content") {
            when (state.section) {
                CompareSection.RESUMO -> SummarySection(state, vm)
                CompareSection.MAPAS -> MapsSection(state, vm)
                CompareSection.CURVAS -> CurvesSection(state, vm)
                CompareSection.PERFIS -> ProfilesSection(state, vm)
                CompareSection.VAO_MAXIMO -> MaxSpanSection(state, vm, { startSpanSweep(state) }, { spanSweepJob?.cancel(); vm.update { it.copy(spanSweepRunning = false) } })
                CompareSection.METAS -> TargetsSection(state, vm)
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
    Card(modifier, colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("LUMINÁRIA $title", color = Aqua, fontSize = 10.sp)
            Text(name, color = Muted, fontSize = 9.sp, maxLines = 2, minLines = 2)
            OutlinedButton(onClick = onPick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(2.dp)) { Text("Selecionar IES", fontSize = 9.sp) }
            CompactField("Potência (W)", power, onPower)
            CompactField("Fator de fluxo", flux, onFlux)
            CompactField("MF", mf, onMf)
            if (power.toDecimalOrNull() == null || power.toDecimalOrNull() == 0.0) {
                Text("Informe a potência para calcular lm/W.", color = Color(0xFFFFC66D), fontSize = 8.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rotação $rotation°", color = Txt, fontSize = 9.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onRotate, contentPadding = PaddingValues(0.dp)) { Text("+90°", color = Aqua, fontSize = 9.sp) }
            }
        }
    }
}

@Composable
private fun CompactField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth(), label = { Text(label, fontSize = 9.sp) },
        singleLine = true, textStyle = MaterialTheme.typography.bodySmall, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
}

@Composable
private fun GeometryPanel(config: RoadConfig, onChange: (RoadConfig) -> Unit, onUseSimulation: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
        Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("CONDIÇÕES COMUNS A A E B", color = Aqua, fontSize = 10.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onUseSimulation) { Text("Usar dados da Simulação", fontSize = 9.sp) }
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
                Text("Disposição", color = Txt, fontSize = 10.sp, modifier = Modifier.weight(1f))
                PoleArrangement.values().forEach { item ->
                    FilterChip(selected = config.arrangement == item, onClick = { onChange(config.copy(arrangement = item)) },
                        label = { Text(item.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 8.sp) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Posição dos postes", color = Txt, fontSize = 10.sp, modifier = Modifier.weight(1f))
                PolePlacement.values().forEach { item ->
                    FilterChip(selected = config.polePlacement == item, onClick = { onChange(config.copy(polePlacement = item)) },
                        label = { Text(item.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 8.sp) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sentidos de tráfego", color = Txt, fontSize = 10.sp, modifier = Modifier.weight(1f))
                FilterChip(selected = config.trafficDirections == 1, onClick = { onChange(config.copy(trafficDirections = 1)) }, label = { Text("Mão única", fontSize = 8.sp) })
                FilterChip(selected = config.trafficDirections == 2, onClick = { onChange(config.copy(trafficDirections = 2)) }, label = { Text("Dupla", fontSize = 8.sp) })
            }
            Text(config.summary(), color = Aqua, fontSize = 10.sp)
        }
    }
}

@Composable
private fun GeometrySlider(label: String, value: Double, range: ClosedFloatingPointRange<Float>, unit: String, change: (Float) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Txt, fontSize = 9.sp, modifier = Modifier.weight(1f))
            Text(String.format(Locale("pt", "BR"), "%.1f %s", value, unit), color = Aqua, fontSize = 9.sp)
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
    LaunchedEffect(result, iesA, iesB, state.roadConfig, state.fluxA, state.fluxB, state.powerA, state.powerB, state.stale) {
        if (!state.stale && result != null && iesA != null && iesB != null && (state.indicatorsA == null || state.indicatorsB == null)) {
            val pair = withContext(Dispatchers.Default) {
                val a = br.com.similu.photometry.ComparisonAnalytics.indicators(result.a, iesA, state.roadConfig,
                    state.fluxA.toDecimalOrNull() ?: 1.0, state.powerA.toDecimalOrNull())
                val b = br.com.similu.photometry.ComparisonAnalytics.indicators(result.b, iesB, state.roadConfig,
                    state.fluxB.toDecimalOrNull() ?: 1.0, state.powerB.toDecimalOrNull())
                a to b
            }
            vm.update { current ->
                if (current.result === result && !current.stale) current.copy(indicatorsA = pair.first, indicatorsB = pair.second) else current
            }
        }
    }
    if (state.stale) {
        EmptySection("Comparação desatualizada", "Os parâmetros mudaram. Toque em Comparar para atualizar a tabela e os indicadores.")
        return
    }
    val indicatorsA = state.indicatorsA
    val indicatorsB = state.indicatorsB
    if (indicatorsA == null || indicatorsB == null) {
        Text("Calculando indicadores do resumo…", color = Muted, fontSize = 10.sp)
        return
    }
    val context = LocalContext.current
    val exportScope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedButton(onClick = {
                exportScope.launch {
                    val file = withContext(Dispatchers.IO) { CompareExporter.createCsv(context, state) }
                    CompareExporter.share(context, file, "text/csv")
                }
            }, modifier = Modifier.weight(1f)) { Text("Exportar CSV", fontSize = 10.sp) }
            OutlinedButton(onClick = {
                exportScope.launch {
                    val file = withContext(Dispatchers.IO) { CompareExporter.createPdf(context, state) }
                    CompareExporter.share(context, file, "application/pdf")
                }
            }, modifier = Modifier.weight(1f)) { Text("Exportar PDF", fontSize = 10.sp) }
        }
        MetricTable(state, indicatorsA, indicatorsB)
        Text("Pista: grade de análise. Calçada: estimativa adicional pela grade visual; não substitui a avaliação normativa.", color = Muted, fontSize = 9.sp)
        val sentences = br.com.similu.photometry.ComparisonNarrative.sentences(
            result.a.average, result.b.average,
            indicatorsA.inputPowerW, indicatorsB.inputPowerW,
            indicatorsA.efficacyLmW, indicatorsB.efficacyLmW,
            result.a.uniformity, result.b.uniformity
        )
        Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("LEITURA AUTOMÁTICA", color = Aqua, fontSize = 10.sp)
                sentences.forEach { Text("• " + it, color = Txt, fontSize = 11.sp) }
            }
        }
        if (indicatorsA.efficacyLmW == null || indicatorsB.efficacyLmW == null) {
            Text("Informe a potência de entrada de A e B para calcular lm/W, W/m², Dp e kW/km.",
                color = Color(0xFFFFC66D), fontSize = 10.sp)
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
    Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
        Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                Text("Métrica", color = Aqua, fontSize = 9.sp, modifier = Modifier.width(148.dp))
                listOf("A", "B", "Δ abs", "Δ %").forEach { Text(it, color = Aqua, fontSize = 9.sp, modifier = Modifier.width(66.dp)) }
            }
            rows.forEach { MetricRow(it) }
        }
    }
}

@Composable
private fun MetricRow(row: br.com.similu.photometry.MetricComparisonRow) {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        Text(row.label, color = Txt, fontSize = 9.sp, modifier = Modifier.width(148.dp))
        Text(row.valueA?.toUi() ?: "—", color = if (row.winner == "A") Aqua else Txt, fontSize = 9.sp, modifier = Modifier.width(66.dp))
        Text(row.valueB?.toUi() ?: "—", color = if (row.winner == "B") Aqua else Txt, fontSize = 9.sp, modifier = Modifier.width(66.dp))
        Text(row.deltaAbsolute?.toUi() ?: "—", color = Txt, fontSize = 9.sp, modifier = Modifier.width(66.dp))
        Text(row.deltaPercent?.let { String.format(Locale.US, "%+.1f%%", it) } ?: "—", color = Muted, fontSize = 9.sp, modifier = Modifier.width(66.dp))
    }
}

@Composable
private fun MapsSection(state: CompareTabState, vm: CompareViewModel) {
    val context = LocalContext.current
    val map3dExpandedHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.65f).coerceIn(460.dp, 760.dp)
    val result = state.result
    if (result == null) { EmptySection("Mapas", "Os mapas serão exibidos após a comparação."); return }
    val a = result.a
    val b = result.b
    val sameGrid = a.visualNx == b.visualNx && a.visualNy == b.visualNy && a.visualGrid.size == b.visualGrid.size
    if (!sameGrid) { EmptySection("Mapas", "As grades de A e B não são compatíveis para sobreposição."); return }
    val index = state.selectedMapIndex?.coerceIn(0, a.visualGrid.lastIndex)
    val roadView = remember(context) { RoadView(context).apply { setCameraState(state.cameraYaw, state.cameraPitch, state.cameraDistance) } }
    LaunchedEffect(state.cameraYaw, state.cameraPitch, state.cameraDistance) {
        roadView.setCameraState(state.cameraYaw, state.cameraPitch, state.cameraDistance)
    }
    LaunchedEffect(state.show3d) {
        if (state.show3d) roadView.onResume() else roadView.onPause()
    }
    DisposableEffect(roadView) {
        onDispose {
            val camera = roadView.getCameraState()
            vm.update { it.copy(cameraYaw = camera.first, cameraPitch = camera.second, cameraDistance = camera.third) }
            roadView.onPause()
        }
    }
    val cursorText = index?.let {
        val xIndex = it % a.visualNx
        val yIndex = it / a.visualNx
        val x = a.visualX.getOrNull(xIndex) ?: 0.0
        val y = a.visualY.getOrNull(yIndex) ?: 0.0
        val luxA = a.visualGrid[it]
        val luxB = b.visualGrid[it]
        "x=${String.format(Locale.US, "%.2f", x)} m • y=${String.format(Locale.US, "%.2f", y)} m • A=${luxA.toUi()} lx • B=${luxB.toUi()} lx • Δ=${(luxA-luxB).toUi()} lx"
    }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FilterChip(!state.show3d, { vm.update { it.copy(show3d = false) } }, label = { Text("2D", fontSize = 10.sp) })
            FilterChip(state.show3d, { vm.update { it.copy(show3d = true) } }, label = { Text("3D", fontSize = 10.sp) })
            if (state.show3d) {
                FilterChip(state.selected3dA, { vm.update { it.copy(selected3dA = true) } }, label = { Text("A", fontSize = 10.sp) })
                FilterChip(!state.selected3dA, { vm.update { it.copy(selected3dA = false) } }, label = { Text("B", fontSize = 10.sp) })
                FilterChip(!state.heat3d, { vm.update { it.copy(heat3d = false) } }, label = { Text("Cena", fontSize = 10.sp) })
                FilterChip(state.heat3d, { vm.update { it.copy(heat3d = true) } }, label = { Text("Lux", fontSize = 10.sp) })
                TextButton(onClick = { vm.update { it.copy(map3dCompact = !it.map3dCompact) } }) {
                    Text(if (state.map3dCompact) "Ampliar painel" else "Compactar", color = Aqua, fontSize = 10.sp)
                }
                TextButton(onClick = { vm.update { it.copy(map3dExpanded = !it.map3dExpanded) } }) {
                    Text(if (state.map3dExpanded) "Fechar tela cheia" else "Tela cheia", color = Aqua, fontSize = 10.sp)
                }
            }
        }
        if (state.show3d) {
            val selectedMetrics = if (state.selected3dA) a else b
            val selectedName = if (state.selected3dA) state.nameA else state.nameB
            Text("$selectedName • Em ${selectedMetrics.average.toUi()} lx • Emin ${selectedMetrics.minimum.toUi()} lx • Emax ${selectedMetrics.maximum.toUi()} lx • U₀ ${selectedMetrics.uniformity.toUi()}",
                color = Aqua, fontSize = 10.sp)
            val updateRoadView: (RoadView) -> Unit = { view ->
                view.setMetrics(selectedMetrics)
                val cfg = state.roadConfig
                view.setGeometry(cfg.roadWidth.toFloat(), cfg.spacing.toFloat(), cfg.mountingHeight.toFloat(),
                    cfg.armLength.toFloat(), cfg.poleHeight.toFloat(), cfg.outreach.toFloat(),
                    cfg.sidewalkWidth.toFloat(), cfg.curbOffset.toFloat(), cfg.medianWidth.toFloat(),
                    cfg.arrangement.ordinal, cfg.lanesPerDirection, cfg.trafficDirections, cfg.polePlacement.ordinal)
                view.setDisplayMode(false, state.heat3d)
            }
            if (state.map3dExpanded) {
                Dialog(onDismissRequest = { vm.update { it.copy(map3dExpanded = false) } }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Surface(Modifier.fillMaxSize(), color = Color(0xFF080D17)) {
                        AndroidView(factory = { roadView }, modifier = Modifier.fillMaxSize(), update = updateRoadView)
                    }
                }
            } else {
                AndroidView(factory = { roadView }, modifier = Modifier.fillMaxWidth()
                    .height(if (state.map3dCompact) 250.dp else map3dExpandedHeight), update = updateRoadView)
            }
        }
        if (!state.show3d) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(state.mapMode == CompareMapMode.LADO_A_LADO, { vm.update { it.copy(mapMode = CompareMapMode.LADO_A_LADO) } }, label = { Text("Lado a lado", fontSize = 10.sp) })
            FilterChip(state.mapMode == CompareMapMode.CORTINA, { vm.update { it.copy(mapMode = CompareMapMode.CORTINA) } }, label = { Text("Cortina", fontSize = 10.sp) })
            FilterChip(state.mapMode == CompareMapMode.DIFERENCA, { vm.update { it.copy(mapMode = CompareMapMode.DIFERENCA) } }, label = { Text("Diferença", fontSize = 10.sp) })
            FilterChip(state.mapMode == CompareMapMode.RAZAO, { vm.update { it.copy(mapMode = CompareMapMode.RAZAO) } }, label = { Text("Razão A/B", fontSize = 10.sp) })
        }
        if (!state.show3d) {
        when (state.mapMode) {
            CompareMapMode.LADO_A_LADO -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeatmapPanel("A • " + state.nameA, a.visualGrid, a.visualNx, a.visualNy, Modifier.weight(1f),
                        state.roadConfig, selectedIndex = index, dashedContours = false, onTap = { selected -> vm.update { it.copy(selectedMapIndex = selected) } })
                    HeatmapPanel("B • " + state.nameB, b.visualGrid, b.visualNx, b.visualNy, Modifier.weight(1f),
                        state.roadConfig, selectedIndex = index, dashedContours = true, onTap = { selected -> vm.update { it.copy(selectedMapIndex = selected) } })
                }
                Text("Escala fixa 0–10 lx • A isolinhas contínuas • B isolinhas tracejadas.", color = Muted, fontSize = 9.sp)
            }
            CompareMapMode.CORTINA -> {
                Slider(value = state.curtainPosition, onValueChange = { value -> vm.update { it.copy(curtainPosition = value) } }, valueRange = 0.05f..0.95f)
                ComparisonMapCanvas("Cortina A | B", a.visualGrid, b.visualGrid, a.visualNx, a.visualNy, state.roadConfig,
                    selectedIndex = index, curtain = state.curtainPosition, onTap = { selected -> vm.update { it.copy(selectedMapIndex = selected) } }, onCurtainChange = { value -> vm.update { it.copy(curtainPosition = value) } })
                Text("A à esquerda • B à direita", color = Muted, fontSize = 9.sp)
            }
            CompareMapMode.DIFERENCA, CompareMapMode.RAZAO -> {
                val limit = if (state.mapMode == CompareMapMode.RAZAO) 1.0 else state.differenceLimitLux.toDecimalOrNull()?.coerceAtLeast(0.1) ?: 5.0
                val difference = if (state.mapMode == CompareMapMode.DIFERENCA)
                    a.visualGrid.indices.map { a.visualGrid[it] - b.visualGrid[it] }
                else a.visualGrid.indices.map { if (b.visualGrid[it] > 1e-9) a.visualGrid[it] / b.visualGrid[it] else 0.0 }
                HeatmapDifferenceCanvas(difference, a.visualGrid, b.visualGrid, a.visualNx, a.visualNy, state.roadConfig, limit, state.mapMode == CompareMapMode.RAZAO, index,
                    { selected -> vm.update { it.copy(selectedMapIndex = selected) } })
                if (state.mapMode == CompareMapMode.DIFERENCA) CompactField("Limite ± lx", state.differenceLimitLux,
                    { value -> vm.update { it.copy(differenceLimitLux = value) } })
                Text(if (state.mapMode == CompareMapMode.DIFERENCA) "Azul: A < B • branco: A = B • vermelho: A > B • escala ±${limit.toUi()} lx"
                    else "Azul: A/B < 1 • branco: A/B = 1 • vermelho: A/B > 1", color = Muted, fontSize = 9.sp)
            }
        }
        if (state.mapMode == CompareMapMode.DIFERENCA || state.mapMode == CompareMapMode.RAZAO) {
            DifferenceLegend()
        } else {
            DialuxLegend()
        }
        cursorText?.let { Text(it, color = Aqua, fontSize = 10.sp) }
        Text("Toque no mapa para consultar o mesmo ponto em A e B.", color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun CurvesSection(state: CompareTabState, vm: CompareViewModel) {
    val a = state.iesA
    val b = state.iesB
    if (a == null || b == null) { EmptySection("Curvas", "Importe as duas curvas IES."); return }
    val showA0 = state.curveA0Visible
    val showA90 = state.curveA90Visible
    val showB0 = state.curveB0Visible
    val showB90 = state.curveB90Visible
    val normalized = state.curvesNormalized
    val curves by produceState<List<List<Double>>?>(null, a, b, normalized) {
        value = withContext(Dispatchers.Default) {
            (0..180).map { gamma ->
                val scaleA = if (normalized && a.effectiveFluxLumens() > 0.0) 1000.0 / a.effectiveFluxLumens() else 1.0
                val scaleB = if (normalized && b.effectiveFluxLumens() > 0.0) 1000.0 / b.effectiveFluxLumens() else 1.0
                listOf(
                    (a.intensity(0.0, gamma.toDouble()) + a.intensity(180.0, gamma.toDouble())) * 0.5 * scaleA,
                    (a.intensity(90.0, gamma.toDouble()) + a.intensity(270.0, gamma.toDouble())) * 0.5 * scaleA,
                    (b.intensity(0.0, gamma.toDouble()) + b.intensity(180.0, gamma.toDouble())) * 0.5 * scaleB,
                    (b.intensity(90.0, gamma.toDouble()) + b.intensity(270.0, gamma.toDouble())) * 0.5 * scaleB
                )
            }
        }
    }
    if (curves == null) {
        Text("Calculando curvas fotométricas…", color = Muted, fontSize = 10.sp)
        return
    }
    val curveValues = curves!!
    val colors = listOf(Color(0xFFFF3B30), Color(0xFFFFD60A), Color(0xFF0A84FF), Color(0xFF30D158))
    val visible = listOf(showA0, showA90, showB0, showB90)
    Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            PolarPhotometryChart(
                listOf(
                    PolarCurve("A C0–C180", a, 0.0, 180.0, Color(0xFFFF3B30), normalizedCdPerKlm = true),
                    PolarCurve("A C90–C270", a, 90.0, 270.0, Color(0xFFFFD60A), dashed = true, normalizedCdPerKlm = true),
                    PolarCurve("B C0–C180", b, 0.0, 180.0, Color(0xFF0A84FF), normalizedCdPerKlm = true),
                    PolarCurve("B C90–C270", b, 90.0, 270.0, Color(0xFF30D158), dashed = true, normalizedCdPerKlm = true)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Text("INTENSIDADE I × ÂNGULO γ", color = Aqua, fontSize = 10.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                FilterChip(selected = normalized, onClick = { vm.update { it.copy(curvesNormalized = true) } }, label = { Text("cd/klm", fontSize = 10.sp) })
                FilterChip(selected = !normalized, onClick = { vm.update { it.copy(curvesNormalized = false) } }, label = { Text("cd", fontSize = 10.sp) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected = showA0, onClick = { vm.update { it.copy(curveA0Visible = !it.curveA0Visible) } }, label = { Text("A C0–180", color = colors[0], fontSize = 9.sp) })
                FilterChip(selected = showA90, onClick = { vm.update { it.copy(curveA90Visible = !it.curveA90Visible) } }, label = { Text("A C90–270", color = colors[1], fontSize = 9.sp) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected = showB0, onClick = { vm.update { it.copy(curveB0Visible = !it.curveB0Visible) } }, label = { Text("B C0–180", color = colors[2], fontSize = 9.sp) })
                FilterChip(selected = showB90, onClick = { vm.update { it.copy(curveB90Visible = !it.curveB90Visible) } }, label = { Text("B C90–270", color = colors[3], fontSize = 9.sp) })
            }
            Canvas(Modifier.fillMaxWidth().height(190.dp)) {
                val peak = curveValues.flatten().maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
                val flags = listOf(showA0, showA90, showB0, showB90)
                curveValues.first().indices.forEach { curve ->
                    if (flags[curve]) {
                        val path = Path()
                        curveValues.forEachIndexed { index, values ->
                            val x = size.width * index / 180f
                            val y = size.height - (values[curve] / peak).toFloat() * size.height
                            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, colors[curve], style = Stroke(2.dp.toPx(), pathEffect = if (curve == 1 || curve == 3) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 5f)) else null))
                    }
                }
            }
            Text("A C0–C180 • vermelho sólido   A C90–C270 • amarelo tracejado", color = Muted, fontSize = 9.sp)
            Text("B C0–C180 • azul sólido   B C90–C270 • verde tracejado", color = Muted, fontSize = 9.sp)
        }
    }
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
        Text("Calculando perfis e distribuição…", color = Muted, fontSize = 10.sp)
        return
    }
    val profilesA = derived!!.a
    val profilesB = derived!!.b
    val distributionA = derived!!.distributionA
    val distributionB = derived!!.distributionB
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Faixa / posição transversal: coluna ${selectedColumn + 1} de ${r.a.nx}", color = Txt, fontSize = 9.sp)
                Slider(value = selectedColumn.toFloat(), onValueChange = { value -> vm.update { current -> current.copy(profileColumn = value.toInt()) } }, valueRange = 0f..(r.a.nx - 1).toFloat(), steps = (r.a.nx - 2).coerceAtLeast(0))
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("PERFIL LONGITUDINAL • FAIXA SELECIONADA", color = Aqua, fontSize = 10.sp)
                Text("Coluna selecionada da grade; eixo Y percorre o vão.", color = Muted, fontSize = 9.sp)
                ProfileChart(profilesA.longitudinal, profilesB.longitudinal, true)
                Text("A • vermelho     B • azul     |     postes nas extremidades do vão", color = Muted, fontSize = 9.sp)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("PERFIL TRANSVERSAL • SOB O POSTE", color = Aqua, fontSize = 10.sp)
                ProfileChart(profilesA.underPole, profilesB.underPole, false)
                Text("PERFIL TRANSVERSAL • MEIO DO VÃO", color = Aqua, fontSize = 10.sp)
                ProfileChart(profilesA.midSpan, profilesB.midSpan, false)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("DISTRIBUIÇÃO ACUMULADA", color = Aqua, fontSize = 10.sp)
                Text("% da área da pista com iluminância ≥ x lx", color = Muted, fontSize = 9.sp)
                CumulativeChart(distributionA.areaPercentAtOrAbove, distributionB.areaPercentAtOrAbove, state.targetEm.toDecimalOrNull(), distributionA.thresholds.lastOrNull() ?: 1.0)
                Text("A • vermelho     B • azul", color = Muted, fontSize = 9.sp)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("HISTOGRAMA DE ILUMINÂNCIA", color = Aqua, fontSize = 10.sp)
                HistogramChart(distributionA.histogram, distributionB.histogram)
                Text("Classes de lux com a mesma faixa para A e B.", color = Muted, fontSize = 9.sp)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("MÉTRICAS NORMALIZADAS • A = 100%", color = Aqua, fontSize = 10.sp)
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
                Text("Vermelho: A (100%) • azul: B em relação a A.", color = Muted, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun ProfileChart(a: List<Double>, b: List<Double>, markPosts: Boolean) {
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val max = (a + b).maxOrNull()?.coerceAtLeast(0.001) ?: 1.0
        if (markPosts && size.width > 0f) {
            drawLine(Color.White.copy(alpha = 0.45f), androidx.compose.ui.geometry.Offset(1f, 0f),
                androidx.compose.ui.geometry.Offset(1f, size.height), 1.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.45f), androidx.compose.ui.geometry.Offset(size.width - 1f, 0f),
                androidx.compose.ui.geometry.Offset(size.width - 1f, size.height), 1.dp.toPx())
        }
        listOf(a to Color(0xFFFF3B30), b to Color(0xFF0A84FF)).forEach { (values, color) ->
            if (values.isNotEmpty()) {
                val path = Path()
                values.forEachIndexed { i, value ->
                    val x = if (values.size <= 1) 0f else size.width * i / (values.size - 1)
                    val y = size.height - (value / max).toFloat() * size.height
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

@Composable
private fun CumulativeChart(a: List<Double>, b: List<Double>, targetLux: Double?, maxLux: Double) {
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        if (targetLux != null && targetLux >= 0.0) {
            val x = size.width * (targetLux / maxLux.coerceAtLeast(1e-9)).toFloat().coerceIn(0f, 1f)
            drawLine(Color.Yellow, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
        }
        listOf(a to Color(0xFFFF3B30), b to Color(0xFF0A84FF)).forEach { (values, color) ->
            if (values.isNotEmpty()) {
                val path = Path()
                values.forEachIndexed { i, value ->
                    val x = size.width * i / (values.size - 1).coerceAtLeast(1)
                    val y = size.height - size.height * (value / 100.0).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

@Composable
private fun NormalizedMetricsChart(metrics: List<Pair<String, Pair<Double, Double>>>) {
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val maxRatio = metrics.maxOfOrNull { if (it.second.first > 0.0) it.second.second / it.second.first * 100.0 else 0.0 }?.coerceAtLeast(100.0) ?: 100.0
        val group = size.width / metrics.size.coerceAtLeast(1)
        metrics.forEachIndexed { index, metric ->
            val aHeight = size.height * (100.0 / maxRatio).toFloat()
            val bRatio = if (metric.second.first > 0.0) metric.second.second / metric.second.first * 100.0 else 0.0
            val bHeight = size.height * (bRatio / maxRatio).toFloat()
            drawRect(Color(0xFFFF3B30), androidx.compose.ui.geometry.Offset(index * group + group * .08f, size.height - aHeight),
                androidx.compose.ui.geometry.Size(group * .34f, aHeight))
            drawRect(Color(0xFF0A84FF), androidx.compose.ui.geometry.Offset(index * group + group * .52f, size.height - bHeight),
                androidx.compose.ui.geometry.Size(group * .34f, bHeight))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        metrics.forEach { Text(it.first, color = Muted, fontSize = 8.sp) }
    }
}

@Composable
private fun HistogramChart(a: List<Int>, b: List<Int>) {
    Canvas(Modifier.fillMaxWidth().height(130.dp)) {
        val max = (a + b).maxOrNull()?.coerceAtLeast(1) ?: 1
        val n = maxOf(a.size, b.size).coerceAtLeast(1)
        val group = size.width / n
        for (i in 0 until n) {
            val av = a.getOrElse(i) { 0 }.toFloat() / max
            val bv = b.getOrElse(i) { 0 }.toFloat() / max
            drawRect(Color(0xFFFF3B30), androidx.compose.ui.geometry.Offset(i * group + group * .08f, size.height * (1f - av)),
                androidx.compose.ui.geometry.Size(group * .38f, size.height * av))
            drawRect(Color(0xFF0A84FF), androidx.compose.ui.geometry.Offset(i * group + group * .52f, size.height * (1f - bv)),
                androidx.compose.ui.geometry.Size(group * .38f, size.height * bv))
        }
    }
}

@Composable
private fun MaxSpanSection(state: CompareTabState, vm: CompareViewModel, onStart: () -> Unit, onCancel: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FilterChip(selected = !state.spanSweepByHeight, onClick = { vm.update { it.copy(spanSweepByHeight = false, spanSweep = emptyList()) } }, label = { Text("Variar vão", fontSize = 10.sp) })
            FilterChip(selected = state.spanSweepByHeight, onClick = { vm.update { it.copy(spanSweepByHeight = true, spanSweep = emptyList()) } }, label = { Text("Variar altura", fontSize = 10.sp) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onStart, enabled = !state.spanSweepRunning && !state.calculationRunning && state.iesA != null && state.iesB != null) {
                Text("Executar varredura")
            }
            Spacer(Modifier.width(8.dp))
            if (state.spanSweepRunning) OutlinedButton(onClick = onCancel) { Text("Cancelar") }
        }
        if (state.spanSweepRunning) {
            LinearProgressIndicator(progress = { state.spanSweepProgress / 100f }, modifier = Modifier.fillMaxWidth())
            Text(if (state.spanSweepByHeight) "Calculando alturas: ${state.spanSweepProgress}%" else "Calculando vãos: ${state.spanSweepProgress}%", color = Muted, fontSize = 10.sp)
        }
        if (state.spanSweep.isEmpty()) {
            EmptySection("Varredura paramétrica", if (state.spanSweepByHeight) "Varredura de 4 a 20 m de altura, em passos de 1 m." else "Varredura de 10 a 100 m de vão, em passos de 1 m. É executada somente quando solicitada.")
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
            val maxA = state.spanSweep.filter { passes(it.emA, it.eminA, it.u0A, it.udA) }.maxOfOrNull { it.spacing }
            val maxB = state.spanSweep.filter { passes(it.emB, it.eminB, it.u0B, it.udB) }.maxOfOrNull { it.spacing }
            Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(if (state.spanSweepByHeight) "EM MÉDIA × ALTURA" else "EM MÉDIA × VÃO", color = Aqua, fontSize = 10.sp)
                    SpanSweepChart(state.spanSweep, true, state.targetEm.toDecimalOrNull(), maxA, maxB)
                    Text(if (state.spanSweepByHeight) "U₀ × ALTURA" else "U₀ × VÃO", color = Aqua, fontSize = 10.sp)
                    SpanSweepChart(state.spanSweep, false, state.targetU0.toDecimalOrNull(), maxA, maxB)
                    Text((if (state.spanSweepByHeight) "Maior altura" else "Maior vão") + " conforme metas: A " + (maxA?.toInt()?.toString() ?: "—") + " m • B " + (maxB?.toInt()?.toString() ?: "—") + " m",
                        color = Txt, fontSize = 11.sp)
                    if (!state.spanSweepByHeight && maxA != null && maxB != null) {
                        val gain = (1000.0 / maxA - 1000.0 / maxB) / (1000.0 / maxB) * 100.0
                        Text("Variação de postes/km de A em relação a B: ${String.format(Locale.US, "%+.1f%%", gain)}",
                            color = Aqua, fontSize = 10.sp)
                    } else Text("Preencha pelo menos uma meta em Metas para identificar o maior vão admissível.", color = Muted, fontSize = 9.sp)
                }
            }
        }
    }
}

@Composable
private fun SpanSweepChart(points: List<br.com.similu.photometry.SpanSweepPoint>, plotEm: Boolean, target: Double?, maxA: Double?, maxB: Double?) {
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val values = points.flatMap { if (plotEm) listOf(it.emA, it.emB) else listOf(it.u0A, it.u0B) }
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull()?.coerceAtLeast(min + 0.001) ?: 1.0
        if (target != null && max > min) {
            val y = size.height - ((target - min) / (max - min)).toFloat() * size.height
            drawLine(Color.Yellow, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
        }
        listOf(maxA to Color(0xFFFF3B30), maxB to Color(0xFF0A84FF)).forEach { (limit, color) ->
            val index = limit?.let { value -> points.indexOfLast { it.spacing <= value } } ?: -1
            if (index >= 0 && points.size > 1) {
                val x = size.width * index / (points.size - 1)
                drawLine(color, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 1.2.dp.toPx())
            }
        }
        listOf(Color(0xFFFF3B30), Color(0xFF0A84FF)).forEachIndexed { index, color ->
            val path = Path()
            points.forEachIndexed { i, point ->
                val v = if (plotEm) { if (index == 0) point.emA else point.emB } else { if (index == 0) point.u0A else point.u0B }
                val x = if (points.size <= 1) 0f else size.width * i / (points.size - 1)
                val y = size.height - ((v - min) / (max - min)).toFloat() * size.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun TargetsSection(state: CompareTabState, vm: CompareViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Preencha as metas do projeto; não há valores normativos pré-configurados.", color = Muted, fontSize = 10.sp)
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
                if (target != null) Text("$label: A ${if (data.second.first >= target) "✓" else "✗"}   B ${if (data.second.second >= target) "✓" else "✗"}", color = Txt, fontSize = 11.sp)
            }
        }
        Text("Ud e os perfis de calçada serão avaliados quando a grade de análise for estendida para separar essas regiões.", color = Muted, fontSize = 9.sp)
    }
}

@Composable
private fun TargetField(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
}

@Composable
private fun EmptySection(title: String, message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) { Text(title, color = Aqua, fontSize = 12.sp); Text(message, color = Muted, fontSize = 11.sp) }
    }
}

@Composable
private fun DialuxLegend() {
    val colors = listOf(Color.Black, Color(0xFF7A00B8), Color.Blue, Color.Cyan, Color.Green, Color.Yellow, Color(0xFFFF6B00), Color.Red, Color.White)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        colors.forEachIndexed { index, color ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(8.dp).background(color))
                Text((index * 10 / (colors.size - 1)).toString(), color = Muted, fontSize = 8.sp)
            }
        }
        Text("lx", color = Muted, fontSize = 8.sp)
    }
}

@Composable
private fun DifferenceLegend() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(12.dp).background(Color(0xFF1769D2)))
        Text("A menor", color = Muted, fontSize = 8.sp)
        Box(Modifier.size(12.dp).background(Color.White))
        Text("Igual", color = Muted, fontSize = 8.sp)
        Box(Modifier.size(12.dp).background(Color(0xFFD62828)))
        Text("A maior", color = Muted, fontSize = 8.sp)
    }
}

@Composable
private fun HeatmapPanel(
    label: String, values: List<Double>, nx: Int, ny: Int, modifier: Modifier,
    config: RoadConfig, selectedIndex: Int?, dashedContours: Boolean, onTap: (Int) -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = Txt, fontSize = 9.sp, maxLines = 1)
        Canvas(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF080D17), RoundedCornerShape(8.dp))
            .pointerInput(nx, ny, config) {
                detectTapGestures { tap ->
                    val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
                    val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
                    val scale = minOf(size.width / worldW, size.height / worldL)
                    val drawW = worldW * scale
                    val drawH = worldL * scale
                    val left = (size.width - drawW) / 2f
                    val top = (size.height - drawH) / 2f
                    if (tap.x in left..(left + drawW) && tap.y in top..(top + drawH)) {
                        val ix = (((tap.x - left) / drawW) * (nx - 1)).toInt().coerceIn(0, nx - 1)
                        val iy = (((tap.y - top) / drawH) * (ny - 1)).toInt().coerceIn(0, ny - 1)
                        onTap(iy * nx + ix)
                    }
                }
            }) {
            drawPhotometricGrid(values, nx, ny, config, selectedIndex)
            drawContours(values, nx, ny, config, Color.White, dashedContours)
        }
    }
}

@Composable
private fun ComparisonMapCanvas(
    label: String, a: List<Double>, b: List<Double>, nx: Int, ny: Int, config: RoadConfig,
    selectedIndex: Int?, curtain: Float, onTap: (Int) -> Unit, onCurtainChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = Txt, fontSize = 9.sp)
        Canvas(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF080D17), RoundedCornerShape(8.dp))
            .pointerInput(nx, ny, config) {
                detectTapGestures { tap ->
                    val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
                    val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
                    val scale = minOf(size.width / worldW, size.height / worldL)
                    val drawW = worldW * scale; val drawH = worldL * scale
                    val left = (size.width - drawW) / 2f; val top = (size.height - drawH) / 2f
                    if (tap.x in left..(left + drawW) && tap.y in top..(top + drawH)) {
                        val ix = (((tap.x - left) / drawW) * (nx - 1)).toInt().coerceIn(0, nx - 1)
                        val iy = (((tap.y - top) / drawH) * (ny - 1)).toInt().coerceIn(0, ny - 1)
                        onTap(iy * nx + ix)
                    }
                }
            }
            .pointerInput(nx, ny, config) {
                detectDragGestures { change, _ ->
                    change.consume()
                    onCurtainChange((change.position.x / size.width).coerceIn(0.05f, 0.95f))
                }
            }) {
            val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
            val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
            val scale = minOf(size.width / worldW, size.height / worldL)
            val drawW = worldW * scale; val drawH = worldL * scale
            val left = (size.width - drawW) / 2f; val top = (size.height - drawH) / 2f
            drawPhotometricGrid(a, nx, ny, config, selectedIndex)
            val divider = left + drawW * curtain
            clipRect(divider, top, left + drawW, top + drawH) {
                drawPhotometricGrid(b, nx, ny, config, selectedIndex)
            }
            drawLine(Color.White, androidx.compose.ui.geometry.Offset(divider, top),
                androidx.compose.ui.geometry.Offset(divider, top + drawH), 2.dp.toPx())
            drawContours(a, nx, ny, config, Color.White, false)
            drawContours(b, nx, ny, config, Color.White, true)
        }
    }
}

@Composable
private fun HeatmapDifferenceCanvas(
    values: List<Double>, contourA: List<Double>, contourB: List<Double>, nx: Int, ny: Int, config: RoadConfig, limit: Double, ratio: Boolean,
    selectedIndex: Int?, onTap: (Int) -> Unit
) {
    Canvas(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF080D17), RoundedCornerShape(8.dp))
        .pointerInput(nx, ny, config) {
            detectTapGestures { tap ->
                val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
                val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
                val scale = minOf(size.width / worldW, size.height / worldL)
                val drawW = worldW * scale; val drawH = worldL * scale
                val left = (size.width - drawW) / 2f; val top = (size.height - drawH) / 2f
                if (tap.x in left..(left + drawW) && tap.y in top..(top + drawH)) {
                    val ix = (((tap.x - left) / drawW) * (nx - 1)).toInt().coerceIn(0, nx - 1)
                    val iy = (((tap.y - top) / drawH) * (ny - 1)).toInt().coerceIn(0, ny - 1)
                    onTap(iy * nx + ix)
                }
            }
        }) {
        val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
        val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
        val scale = minOf(size.width / worldW, size.height / worldL)
        val drawW = worldW * scale; val drawH = worldL * scale
        val cw = drawW / nx; val ch = drawH / ny
        val left = (size.width - drawW) / 2f; val top = (size.height - drawH) / 2f
        values.take(nx * ny).forEachIndexed { index, value ->
            val normalized = if (ratio) ((value - 1.0) / (limit.coerceAtLeast(0.01))).coerceIn(-1.0, 1.0)
                else (value / limit.coerceAtLeast(0.01)).coerceIn(-1.0, 1.0)
            val color = if (normalized < 0.0)
                androidx.compose.ui.graphics.lerp(Color(0xFF1769D2), Color.White, (normalized + 1.0).toFloat())
            else androidx.compose.ui.graphics.lerp(Color.White, Color(0xFFD62828), normalized.toFloat())
            drawRect(color, androidx.compose.ui.geometry.Offset(left + (index % nx) * cw, top + (index / nx) * ch),
                androidx.compose.ui.geometry.Size(cw + 0.5f, ch + 0.5f))
        }
        drawContours(contourA, nx, ny, config, Color.White, false)
        drawContours(contourB, nx, ny, config, Color.White, true)
        selectedIndex?.let { idx ->
            val x = left + ((idx % nx) + .5f) * cw
            val y = top + ((idx / nx) + .5f) * ch
            drawCircle(Color.Black, 5.dp.toPx(), androidx.compose.ui.geometry.Offset(x, y), style = Stroke(2.dp.toPx()))
        }
    }
}

private fun DrawScope.drawPhotometricGrid(values: List<Double>, nx: Int, ny: Int, config: RoadConfig, selectedIndex: Int?) {
    if (nx <= 1 || ny <= 1 || values.size < nx * ny) return
    val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
    val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
    val scale = minOf(size.width / worldW, size.height / worldL)
    val drawW = worldW * scale; val drawH = worldL * scale
    val cw = drawW / nx; val ch = drawH / ny
    val left = (size.width - drawW) / 2f; val top = (size.height - drawH) / 2f
    val stops = listOf(Color.Black, Color(0xFF7A00B8), Color.Blue, Color.Cyan, Color.Green, Color.Yellow, Color(0xFFFF6B00), Color.Red, Color.White)
    for (y in 0 until ny) for (x in 0 until nx) {
        val v = values[y * nx + x].coerceIn(0.0, 10.0)
        val t = (v / 10.0 * (stops.size - 1)).toFloat()
        val i = t.toInt().coerceIn(0, stops.lastIndex - 1)
        drawRect(androidx.compose.ui.graphics.lerp(stops[i], stops[i + 1], t - i),
            androidx.compose.ui.geometry.Offset(left + x * cw, top + y * ch),
            androidx.compose.ui.geometry.Size(cw + 0.5f, ch + 0.5f))
    }
    selectedIndex?.takeIf { it in values.indices }?.let { idx ->
        drawCircle(Color.White, 5.dp.toPx(), androidx.compose.ui.geometry.Offset(left + ((idx % nx) + .5f) * cw, top + ((idx / nx) + .5f) * ch), style = Stroke(2.dp.toPx()))
    }
}

private fun DrawScope.drawContours(values: List<Double>, nx: Int, ny: Int, config: RoadConfig, color: Color, dashed: Boolean) {
    if (nx < 2 || ny < 2 || values.size < nx * ny) return
    val worldW = (config.roadWidth + 2.0 * config.sidewalkWidth).coerceAtLeast(0.1).toFloat()
    val worldL = (4.0 * config.spacing).coerceAtLeast(0.1).toFloat()
    val scale = minOf(size.width / worldW, size.height / worldL)
    val drawW = worldW * scale; val drawH = worldL * scale
    val cw = drawW / (nx - 1); val ch = drawH / (ny - 1)
    val left = (size.width - drawW) / 2f; val top = (size.height - drawH) / 2f
    val effect = if (dashed) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5f, 4f)) else null
    for (threshold in listOf(1.0, 2.0, 3.0, 5.0, 7.0, 10.0)) {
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
    CompareSection.MAPAS -> "Mapas"
    CompareSection.CURVAS -> "Curvas"
    CompareSection.PERFIS -> "Perfis"
    CompareSection.VAO_MAXIMO -> "Vão máx."
    CompareSection.METAS -> "Metas"
}
private fun String.toDecimalOrNull(): Double? = replace(",", ".").toDoubleOrNull()
private fun Double.toUi() = String.format(Locale.US, "%.2f", this)
private fun percent(delta: Double, base: Double) = String.format(Locale.US, "%+.1f%%", delta / kotlin.math.abs(base) * 100.0)
