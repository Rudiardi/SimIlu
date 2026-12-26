package br.com.similu.comparison.ui

import br.com.similu.ui.theme.SimIluSeriesA
import br.com.similu.ui.theme.SimIluSeriesB
import br.com.similu.ui.theme.SimIluNumericTextStyle

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.similu.navigation.CompareTabState
import br.com.similu.photometry.LightingEngine
import br.com.similu.photometry.analysis.PhotometricAnalysis
import br.com.similu.photometry.analysis.PhotometricSummary
import br.com.similu.photometry.analysis.UtilizationAnalysis
import br.com.similu.photometry.analysis.LuminaireUtilization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs


private fun p7Number(value: String, fallback: Double = 0.0): Double = value.trim().replace(",", ".").toDoubleOrNull() ?: fallback
private fun p7Format(value: Double?, digits: Int = 2): String =
    value?.let { String.format(Locale("pt", "BR"), "%." + digits + "f", it) } ?: "—"

@Composable
fun Phase7ClassificationSection(state: CompareTabState) {
    val a = state.iesA
    val b = state.iesB
    if (a == null || b == null) { Phase7Empty("Classificação", "Importe as fotometrias A e B para calcular as métricas."); return }
    val height = state.roadConfig.mountingHeight
    val fluxA = p7Number(state.fluxA, 1.0); val fluxB = p7Number(state.fluxB, 1.0)
    val rotationA = p7Number(state.rotationA); val rotationB = p7Number(state.rotationB)
    val summaries by produceState<Pair<PhotometricSummary, PhotometricSummary>?>(null, a, b, height, fluxA, fluxB, rotationA, rotationB) {
        value = withContext(Dispatchers.Default) {
            PhotometricAnalysis.analyze(a, fluxA, height, rotationA) to PhotometricAnalysis.analyze(b, fluxB, height, rotationB)
        }
    }
    if (summaries == null) { Text("Calculando métricas fotométricas…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize); return }
    val sa = summaries!!.first; val sb = summaries!!.second
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Medições calculadas a partir da distribuição angular do IES. A classificação BUG não é presumida.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        Phase7Card("FLUXO POR ZONAS DE 10°") {
            Text("Fluxo zonal (lm) e percentual acumulado do fluxo integrado.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { LegendDot(SimIluSeriesA, "A"); LegendDot(SimIluSeriesB, "B") }
            ZoneBars(sa, sb); ZoneCumulative(sa, sb); ZoneTable(sa, sb)
        }
        Phase7Card("LCS / ZONAS TM-15") {
            Text("Frente = C0–C180; traseira = C180–C360. Uplight integrado em todos os planos C.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            LcsTable(sa, sb)
            Divider(color = MaterialTheme.colorScheme.outline)
            Text("Zonas laterais auxiliares (não são classes BUG):", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            ComparisonLine("Lateral esquerda · C45–135°", sa.lateralLeftLumens, sb.lateralLeftLumens, "lm")
            ComparisonLine("Lateral direita · C225–315°", sa.lateralRightLumens, sb.lateralRightLumens, "lm")
            Text(if (sa.upperHemisphereComplete && sb.upperHemisphereComplete) "Hemisfera superior disponível nos dois arquivos."
                else "Pelo menos um IES não contém dados suficientes acima do horizonte; UL/UH e BUG não podem ser inferidos.",
                color = if (sa.upperHemisphereComplete && sb.upperHemisphereComplete) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            Text("BUG: não classificado. A classificação só será habilitada quando a tabela oficial de limiares estiver implementada em BugThresholds.kt (R7).", color = MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        }
        Phase7Card("TIPO IES, ALCANCE, CORTE E CÓDIGO CIE") {
            InfoMetric("Tipo IES I–V", sa.iesType ?: "N/A", sb.iesType ?: "N/A",
                "Estimado pelo traço de meia intensidade (50% de Imax), relativo à altura de montagem. Tipos I–IV usam limites transversais 1,00 / 1,75 / 2,75 MH; Tipo V requer simetria radial. Orientação C0 considerada frente.")
            InfoMetric("Alcance longitudinal", reachText(sa), reachText(sb),
                "Projeção no piso da direção de máxima candela, dividida pela altura de montagem (MH). Curto: 1,00–2,25 MH; médio: 2,25–3,75 MH; longo: 3,75–6,00 MH. Também são mostrados muito curto e muito longo.")
            Text("Critério medido — A: " + sa.iesTypeMeasured, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            Text("Critério medido — B: " + sb.iesTypeMeasured, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            Text("Alcance — A: " + p7Format(sa.longitudinalReachMeasured) + " MH · B: " + p7Format(sb.longitudinalReachMeasured) + " MH", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            Divider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoMetric("Classe de corte (legada)", sa.cutoffClass, sb.cutoffClass,
                "Critérios legados IES: Full cutoff = 0 cd acima de 90° e ≤100 cd/klm acima de 80°; Cutoff = ≤25 e ≤100; Semi-cutoff = ≤50 e ≤200; demais = Non-cutoff. Exige fluxo nominal das lâmpadas e hemisfera superior completa. O sistema foi substituído pelo LCS/BUG.")
            Text("A: " + sa.cutoffNote, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize); Text("B: " + sb.cutoffNote, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            Divider(color = MaterialTheme.colorScheme.outlineVariant)
            InfoMetric("Código de fluxo CIE", sa.cieFluxCode, sb.cieFluxCode,
                "N1=FC1/FC4 (cone 41,4°); N2=FC2/FC4 (60°); N3=FC3/FC4 (75,5°); N4=FC4/F (fluxo descendente/total); N5=F/fluxo nominal das lâmpadas (LOR). N5 fica indisponível em fotometria absoluta.")
        }
        Phase7Card("INTENSIDADE EM ALTOS ÂNGULOS") {
            Text("Máxima intensidade por plano horizontal, normalizada para cd/klm.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            listOf(70, 80, 88, 90).forEach { ComparisonLine("I" + it, sa.glareCandelaPerKlm[it], sb.glareCandelaPerKlm[it], "cd/klm") }
            Divider(color = MaterialTheme.colorScheme.outlineVariant); GlareClassEditor(sa, sb)
        }
    }
}
private fun reachText(s: PhotometricSummary): String =
    s.longitudinalReach?.let { it + " · " + p7Format(s.longitudinalReachMeasured) + " MH" } ?: "N/A"

@Composable
private fun GlareClassEditor(a: PhotometricSummary, b: PhotometricSummary) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("similu_glare_intensity_classes", Context.MODE_PRIVATE) }
    val classes = remember(context) {
        mutableStateListOf<GlareClassLimit>().apply {
            val stored = runCatching { JSONArray(prefs.getString("classes", "[]")) }.getOrNull()
            if (stored != null) for (i in 0 until stored.length()) {
                val item = stored.optJSONObject(i) ?: continue
                add(GlareClassLimit(item.optString("name"), item.optString("limit")))
            }
        }
    }
    LaunchedEffect(classes.toList()) {
        val json = JSONArray()
        classes.forEach { json.put(JSONObject().put("name", it.name).put("limit", it.limit)) }
        prefs.edit().putString("classes", json.toString()).apply()
    }
    Text("Classes de intensidade definidas pelo usuário", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.titleSmall.fontSize)
    Text("Tabela vazia por padrão. Informe o limite superior em cd/klm; a primeira faixa que cobre a medição será aplicada.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
    classes.forEachIndexed { index, item ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            OutlinedTextField(item.name, { classes[index] = classes[index].copy(name = it) }, Modifier.weight(1f),
                label = { Text("Classe") }, singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(fontSize = MaterialTheme.typography.labelSmall.fontSize))
            OutlinedTextField(item.limit, { classes[index] = classes[index].copy(limit = it) }, Modifier.weight(1f),
                label = { Text("Até cd/klm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = MaterialTheme.typography.labelSmall.fontSize))
            TextButton(onClick = { classes.removeAt(index) }) { Text("×", color = MaterialTheme.colorScheme.error) }
        }
    }
    TextButton(onClick = { classes.add(GlareClassLimit("Classe " + (classes.size + 1), "")) }) { Text("+ Adicionar classe", color = SimIluSeriesA) }
    val sorted = classes.mapNotNull { item ->
        val limit = p7Number(item.limit, Double.NaN)
        if (item.name.isNotBlank() && limit.isFinite() && limit >= 0.0) item.name to limit else null
    }.sortedBy { it.second }
    if (sorted.isEmpty()) Text("Sem classes configuradas — nenhuma classificação de intensidade será exibida.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
    else {
        listOf("I70" to a.glareCandelaPerKlm[70], "I80" to a.glareCandelaPerKlm[80], "I88" to a.glareCandelaPerKlm[88], "I90" to a.glareCandelaPerKlm[90]).forEach { Text(it.first + " A: " + glareClass(it.second, sorted), color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodySmall.fontSize) }
        listOf("I70" to b.glareCandelaPerKlm[70], "I80" to b.glareCandelaPerKlm[80], "I88" to b.glareCandelaPerKlm[88], "I90" to b.glareCandelaPerKlm[90]).forEach { Text(it.first + " B: " + glareClass(it.second, sorted), color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodySmall.fontSize) }
    }
}
private data class GlareClassLimit(val name: String, val limit: String)
private fun glareClass(value: Double?, limits: List<Pair<String, Double>>): String =
    if (value == null) "N/A" else limits.firstOrNull { value <= it.second }?.first ?: "Acima da última faixa"

@Composable
fun Phase7UtilizationSection(state: CompareTabState) {
    val a = state.iesA; val b = state.iesB
    if (a == null || b == null) { Phase7Empty("Utilização", "Importe as fotometrias A e B para calcular UF(w)."); return }
    val config = state.roadConfig
    val luminaire = remember(config) { LightingEngine.luminaireLayout(config, 0, 0).firstOrNull() }
    val widths = remember(config, luminaire) {
        if (luminaire == null) config.roadWidth.coerceAtLeast(0.0) to config.sidewalkWidth.coerceAtLeast(0.0)
        else {
            val roadEdge = if (luminaire.toward > 0.0) config.roadWidth / 2.0 else -config.roadWidth / 2.0
            val outerWalkEdge = if (luminaire.toward > 0.0) -config.roadWidth / 2.0 - config.sidewalkWidth
                else config.roadWidth / 2.0 + config.sidewalkWidth
            abs(roadEdge - luminaire.x) to abs(outerWalkEdge - luminaire.x)
        }
    }
    val height = config.mountingHeight
    val rotationA = p7Number(state.rotationA); val rotationB = p7Number(state.rotationB)
    val results by produceState<Pair<LuminaireUtilization, LuminaireUtilization>?>(null, a, b, height, rotationA, rotationB, widths) {
        value = withContext(Dispatchers.Default) {
            UtilizationAnalysis.calculate(a, height, rotationA, widths.first, widths.second) to UtilizationAnalysis.calculate(b, height, rotationB, widths.first, widths.second)
        }
    }
    if (results == null) { Text("Integrando a iluminância no plano…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize); return }
    val ua = results!!.first; val ub = results!!.second
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("UF(w) = (1/Φ) · ∫₀ʷ ∫₋₂₀ʰ⁺²⁰ʰ E(x,y) dy dx. Integração numérica no plano horizontal, para uma luminária isolada.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        Phase7Card("CURVA UF × w/h") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { LegendDot(SimIluSeriesA, "Rua A"); LegendDot(SimIluSeriesB, "Rua B") }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { LegendDot(SimIluSeriesA, "Calçada A"); LegendDot(SimIluSeriesB, "Calçada B") }
            UtilizationChart(ua, ub)
            Text("Eixo horizontal: largura integrada em múltiplos da altura de montagem (w/h).", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        }
        Phase7Card("TABELA UF POR LARGURA") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("w/h", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize); Text("Rua A / B", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize); Text("Calçada A / B", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            }
            for (i in ua.points.indices) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(p7Format(ua.points[i], 0) + "h", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    Text(p7Format(ua.streetValues[i], 4) + " / " + p7Format(ub.streetValues[i], 4), color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    Text(p7Format(ua.sidewalkValues[i], 4) + " / " + p7Format(ub.sidewalkValues[i], 4), color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                }
                if (i != ua.points.lastIndex) Divider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        Phase7Card("FATOR DE UTILIZAÇÃO DA VIA CONFIGURADA") {
            Text("Largura da pista desde a projeção da luminária: " + p7Format(widths.first) + " m (" + p7Format(widths.first / height) + "h).", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            ComparisonLine("UF rua · A × B", ua.configuredStreetFactor, ub.configuredStreetFactor, "UF")
            Text("Largura do lado calçada desde a projeção da luminária: " + p7Format(widths.second) + " m.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            ComparisonLine("UF calçada · A × B", ua.configuredSidewalkFactor, ub.configuredSidewalkFactor, "UF")
        }
        Text("Ymax = 20h; malha de pontos médios. UF é adimensional e não varia com MF/fator de fluxo, pois esses fatores escalam E e Φ igualmente.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
    }
}

@Composable
private fun UtilizationChart(a: LuminaireUtilization, b: LuminaireUtilization) {
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val left = 42.dp.toPx(); val top = 10.dp.toPx()
        val width = size.width - left - 8.dp.toPx(); val height = size.height - top - 48.dp.toPx()
        val maxValue = (a.streetValues + b.streetValues + a.sidewalkValues + b.sidewalkValues).maxOrNull()?.coerceAtLeast(.01) ?: 1.0
        val tickIndexes = listOf(0, 2, 4, 6, 9)
        val xLabels = tickIndexes.map { ChartAnnotations.formatPtBr(a.points.getOrElse(it) { (it + 1).toDouble() }) }
        drawAxisTicks(left, top, width, height, xLabels,
            (0..4).map { ChartAnnotations.formatPtBr(maxValue * it / 4.0) },
            "largura / altura (w/h)", "fator de utilização (UF)")
        fun series(values: List<Double>, color: Color) {
            if (values.isEmpty()) return
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = left + width * i / (values.size - 1).coerceAtLeast(1)
                val y = top + height - height * (v / maxValue).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(2.2f))
        }
        series(a.streetValues, SimIluSeriesA); series(b.streetValues, SimIluSeriesB)
        series(a.sidewalkValues, SimIluSeriesA); series(b.sidewalkValues, SimIluSeriesB)
        drawColorLegend(left + 4.dp.toPx(), top + 2.dp.toPx(), width - 8.dp.toPx(),
            listOf(SimIluSeriesA, SimIluSeriesB, SimIluSeriesA, SimIluSeriesB),
            listOf("Pista A", "Pista B", "Calçada A", "Calçada B"), "UF")
    }
}

@Composable
private fun ZoneBars(a: PhotometricSummary, b: PhotometricSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Canvas(Modifier.fillMaxWidth().height(164.dp)) {
            val maxValue = (a.zones + b.zones).maxOfOrNull { it.fluxLumens }?.coerceAtLeast(1.0) ?: 1.0
            val left = 42.dp.toPx(); val top = 12.dp.toPx()
            val width = size.width - left - 6.dp.toPx(); val height = size.height - top - 48.dp.toPx()
            val group = width / 18f; val bar = group * .32f
            drawAxisTicks(left, top, width, height, listOf("0°", "40°", "80°", "120°", "160°", "180°"),
                (0..4).map { ChartAnnotations.formatPtBr(maxValue * it / 4.0) }, "ângulo γ (°)", "fluxo por zona (lm)")
            for (i in 0 until minOf(18, a.zones.size, b.zones.size)) {
                val av = a.zones[i].fluxLumens; val bv = b.zones[i].fluxLumens; val x = left + i * group
                val ah = (av / maxValue * height).toFloat(); val bh = (bv / maxValue * height).toFloat()
                val xa = x + group * .12f; val xb = x + group * .54f
                drawRect(SimIluSeriesA, Offset(xa, top + height - ah), androidx.compose.ui.geometry.Size(bar, ah))
                drawRect(SimIluSeriesB, Offset(xb, top + height - bh), androidx.compose.ui.geometry.Size(bar, bh))
                if (av > 0.0) drawValueLabel(ChartAnnotations.formatPtBr(av), xa + bar / 2f, top + height - ah - 2.dp.toPx(), SimIluSeriesA.toArgb(), 6f)
                if (bv > 0.0) drawValueLabel(ChartAnnotations.formatPtBr(bv), xb + bar / 2f, top + height - bh - 2.dp.toPx(), SimIluSeriesB.toArgb(), 6f)
            }
            drawColorLegend(left + width - 95.dp.toPx(), top + 2.dp.toPx(), 88.dp.toPx(),
                listOf(SimIluSeriesA, SimIluSeriesB), listOf("A", "B"), "lm")
        }
        Text((0 until 18).joinToString("  •  ") { "${it * 10}–${(it + 1) * 10}°" },
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
    }
}

@Composable
private fun ZoneCumulative(a: PhotometricSummary, b: PhotometricSummary) {
    Canvas(Modifier.fillMaxWidth().height(125.dp)) {
        val left=38.dp.toPx();val top=8.dp.toPx();val width=size.width-left-6.dp.toPx();val height=size.height-top-32.dp.toPx()
        drawAxisTicks(left,top,width,height,listOf("0°","45°","90°","135°","180°"),listOf("0","25","50","75","100"),
            "ângulo γ (°)","fluxo acumulado (%)")
        fun series(values:List<Double>,color:Color){
            if(values.isEmpty())return
            val path=Path()
            values.forEachIndexed{i,v->
                val x=left+width*i/(values.size-1).coerceAtLeast(1)
                val y=top+height-height*(v/100.0).toFloat()
                if(i==0)path.moveTo(x,y)else path.lineTo(x,y)
            }
            drawPath(path,color,style=Stroke(2f))
        }
        series(a.zones.map{it.percentOfLuminaireFlux}.runningFold(0.0){acc,v->acc+v}.drop(1),SimIluSeriesA)
        series(b.zones.map{it.percentOfLuminaireFlux}.runningFold(0.0){acc,v->acc+v}.drop(1),SimIluSeriesB)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("A • fluxo acumulado", color = SimIluSeriesA, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        Text("B • fluxo acumulado", color = SimIluSeriesB, fontSize = MaterialTheme.typography.labelSmall.fontSize)
    }
}
@Composable
private fun ZoneTable(a: PhotometricSummary, b: PhotometricSummary) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("γ", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize); Text("A · lm", color = SimIluSeriesA, fontSize = MaterialTheme.typography.labelSmall.fontSize); Text("A acum.", color = SimIluSeriesA, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        Text("B · lm", color = SimIluSeriesB, fontSize = MaterialTheme.typography.labelSmall.fontSize); Text("B acum.", color = SimIluSeriesB, fontSize = MaterialTheme.typography.labelSmall.fontSize)
    }
    a.zones.forEachIndexed { index, za ->
        val zb = b.zones[index]
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(za.gammaStartDeg.toString() + "–" + za.gammaEndDeg + "°", color = MaterialTheme.colorScheme.onSurface, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
            Text(if (za.available) p7Format(za.fluxLumens, 1) else "—", color = SimIluSeriesA, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
            Text(p7Format(za.cumulativeFluxLumens / a.integratedFluxLumens.coerceAtLeast(1e-12) * 100.0, 1) + "%", color = SimIluSeriesA, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
            Text(if (zb.available) p7Format(zb.fluxLumens, 1) else "—", color = SimIluSeriesB, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
            Text(p7Format(zb.cumulativeFluxLumens / b.integratedFluxLumens.coerceAtLeast(1e-12) * 100.0, 1) + "%", color = SimIluSeriesB, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
        }
    }
}
@Composable
private fun LcsTable(a: PhotometricSummary, b: PhotometricSummary) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Zona", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize); Text("A · lm / %", color = SimIluSeriesA, fontSize = MaterialTheme.typography.labelSmall.fontSize); Text("B · lm / %", color = SimIluSeriesB, fontSize = MaterialTheme.typography.labelSmall.fontSize)
    }
    a.lcsZones.forEachIndexed { i, za ->
        val zb = b.lcsZones[i]
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(za.code, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            Text(if (za.fluxLumens != null) p7Format(za.fluxLumens, 1) + " / " + p7Format(za.percentOfLuminaireFlux, 1) + "%" else "—", color = SimIluSeriesA, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
            Text(if (zb.fluxLumens != null) p7Format(zb.fluxLumens, 1) + " / " + p7Format(zb.percentOfLuminaireFlux, 1) + "%" else "—", color = SimIluSeriesB, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
        }
    }
}
@Composable
private fun InfoMetric(label: String, a: String, b: String, explanation: String) {
    var show by remember(label) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.weight(1f))
        Text(a, color = SimIluSeriesA, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize)); Text("×", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize); Text(b, color = SimIluSeriesB, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
        TextButton(onClick = { show = true }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) { Text("ⓘ", color = SimIluSeriesA, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
    }
    if (show) AlertDialog(onDismissRequest = { show = false }, confirmButton = { TextButton(onClick = { show = false }) { Text("Fechar") } },
        title = { Text(label) }, text = { Text(explanation) })
}
@Composable
private fun ComparisonLine(label: String, a: Double?, b: Double?, unit: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize, modifier = Modifier.weight(1f))
        Text(p7Format(a, 2) + " " + unit, color = SimIluSeriesA, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize)); Spacer(Modifier.width(8.dp))
        Text(p7Format(b, 2) + " " + unit, color = SimIluSeriesB, style = SimIluNumericTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
    }
}
@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(50))); Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
    }
}
@Composable
private fun Phase7Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = SimIluSeriesA, fontSize = MaterialTheme.typography.titleSmall.fontSize, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold); content()
        }
    }
}
@Composable
private fun Phase7Empty(title: String, message: String) { Phase7Card(title) { Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize) } }
