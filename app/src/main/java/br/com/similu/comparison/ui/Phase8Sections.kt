package br.com.similu.comparison.ui

import br.com.similu.ui.theme.SimIluSeriesA
import br.com.similu.ui.theme.SimIluSeriesB

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.similu.navigation.CompareTabState
import br.com.similu.navigation.CompareViewModel
import br.com.similu.photometry.ComparisonAnalytics
import br.com.similu.photometry.LightingEngine
import java.util.Locale


private fun p8Number(value: String): Double? =
    value.trim().replace(",", ".").toDoubleOrNull()?.takeIf { it.isFinite() }

private fun p8Fmt(value: Double?, digits: Int = 2): String =
    value?.let { String.format(Locale("pt", "BR"), "%." + digits + "f", it) } ?: "—"

@Composable
fun Phase8EquivalenceSection(state: CompareTabState, vm: CompareViewModel) {
    val result = state.result
    if (state.iesA == null || state.iesB == null) {
        P8CardSection("Equivalência", "Importe as luminárias A e B para calcular os fatores de substituição.")
        return
    }
    if (result == null || state.stale) {
        P8CardSection("Equivalência fotométrica", "Execute Comparar para atualizar Em de A e B. A equivalência usa os resultados da mesma geometria, MF, fator de fluxo e rotação.")
        return
    }

    val emA = result.a.average
    val emB = result.b.average
    val fluxFactorA = p8Number(state.fluxA)
    val fluxFactorB = p8Number(state.fluxB)
    val powerA = p8Number(state.powerA)?.takeIf { it > 0.0 }
    val powerB = p8Number(state.powerB)?.takeIf { it > 0.0 }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("A equivalência estima quanto o fluxo luminoso de uma luminária precisa ser ajustado para que ela produza a mesma iluminância média da outra, mantendo a mesma geometria e os fatores informados. O cálculo compara Em(A) e Em(B) e aplica uma relação proporcional de fluxo; não representa equivalência completa de luminância, uniformidade ou ofuscamento.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.bodySmall.fontSize)
        P8CardSection("SUBSTITUIÇÃO B NO LUGAR DE A") {
            Text("Fator de fluxo necessário para B = Em(A) ÷ Em(B).", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            EquivalenceDirection(
                sourceLabel = "A → B",
                targetLabel = "B",
                sourceEm = emA,
                targetEm = emB,
                baseFlux = fluxFactorB?.let { state.iesB.effectiveFluxLumens() * it },
                basePower = powerB
            )
        }
        P8CardSection("SUBSTITUIÇÃO A NO LUGAR DE B") {
            Text("Fator de fluxo necessário para A = Em(B) ÷ Em(A).", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            EquivalenceDirection(
                sourceLabel = "B → A",
                targetLabel = "A",
                sourceEm = emB,
                targetEm = emA,
                baseFlux = fluxFactorA?.let { state.iesA.effectiveFluxLumens() * it },
                basePower = powerA
            )
        }
        P8CardSection("PREMISSAS DO CÁLCULO") {
            Text("A iluminância é tratada como linear em relação ao fluxo luminoso. A potência estimada varia na mesma proporção, mantendo a eficácia da luminária substituta constante. O resultado não altera a distribuição angular, U₀, ofuscamento, temperatura ou vida útil.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            Text("Em A: ${p8Fmt(emA)} lx • Em B: ${p8Fmt(emB)} lx", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
        }
        P8CardSection("ENERGIA E CUSTO POR QUILÔMETRO") {
            Text("Horas anuais de operação (suposição)", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            OutlinedTextField(
                value = state.energyHoursPerYear,
                onValueChange = { vm.update { s -> s.copy(energyHoursPerYear = it) } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("h/ano · padrão 4.200") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            OutlinedTextField(
                value = state.energyTariff,
                onValueChange = { vm.update { s -> s.copy(energyTariff = it) } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Tarifa (R$/kWh) · opcional") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            val hours = p8Number(state.energyHoursPerYear)?.takeIf { it >= 0.0 }
            val tariff = p8Number(state.energyTariff)?.takeIf { it >= 0.0 }
            val config = state.roadConfig
            val luminairesPerSpan = ComparisonAnalytics.luminairesPerSpan(config)
            val spacing = config.spacing.coerceAtLeast(0.1)
            val polesPerKm = ComparisonAnalytics.poleCountPerKm(config, spacing)
            val kwA = powerA?.let { it * luminairesPerSpan / spacing }
            val kwB = powerB?.let { it * luminairesPerSpan / spacing }
            val kwhA = kwA?.let { k -> hours?.let { k * it } }
            val kwhB = kwB?.let { k -> hours?.let { k * it } }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Indicador", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                Text("A", color = SimIluSeriesA, fontSize = 12.sp)
                Text("B", color = SimIluSeriesB, fontSize = 12.sp)
            }
            EnergyLine("Postes/km", polesPerKm, polesPerKm, "unid.")
            EnergyLine("Luminárias/km", luminairesPerSpan * 1000.0 / spacing, luminairesPerSpan * 1000.0 / spacing, "unid.")
            EnergyLine("Potência", kwA, kwB, "kW/km")
            EnergyLine("Consumo anual", kwhA, kwhB, "kWh/km·ano")
            if (tariff != null && kwhA != null && kwhB != null) {
                EnergyLine("Custo anual", kwhA * tariff, kwhB * tariff, "R$/km·ano")
            } else {
                Text("Informe a tarifa para exibir o custo anual. Sem tarifa, nenhum custo é estimado.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            Text("Cálculo: potência de entrada por luminária × luminárias por vão × 1.000 / espaçamento. O número de postes considera o arranjo e a posição configurados.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            if (powerA == null || powerB == null) {
                Text("Informe a potência de entrada de A e B nos cartões das luminárias para calcular kW/km e consumo.", color = MaterialTheme.colorScheme.tertiary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun EquivalenceDirection(
    sourceLabel: String,
    targetLabel: String,
    sourceEm: Double,
    targetEm: Double,
    baseFlux: Double?,
    basePower: Double?
) {
    val factor = if (targetEm > 0.0 && sourceEm >= 0.0) sourceEm / targetEm else null
    val flux = factor?.let { f -> baseFlux?.times(f) }
    val power = factor?.let { f -> basePower?.let { it * f } }
    val efficacy = if (flux != null && power != null && power > 0.0) flux / power else null
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        MetricPill("Em $sourceLabel", p8Fmt(sourceEm) + " lx")
        MetricPill("Em $targetLabel", p8Fmt(targetEm) + " lx")
    }
    EquivalenceLine("Fator de fluxo requerido", factor, "×")
    EquivalenceLine("Fluxo resultante de $targetLabel", flux, "lm")
    EquivalenceLine("Potência estimada de $targetLabel", power, "W")
    EquivalenceLine("Nova eficácia de $targetLabel", efficacy, "lm/W")
    if (factor == null) Text("Não é possível calcular: a iluminância da luminária substituta é zero ou inválida.", color = Color(0xFFFFC66D), fontSize = 12.sp)
    else if (basePower == null) Text("Potência não informada para $targetLabel; fluxo calculado, potência e eficácia ficam indisponíveis.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
}

@Composable
private fun MetricPill(label: String, value: String) {
    Column(Modifier.widthIn(max = 160.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Text(value, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
    }
}

@Composable
private fun EquivalenceLine(label: String, value: Double?, unit: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Text(if (value == null) "—" else p8Fmt(value, 3) + " " + unit, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
    }
}

@Composable
private fun EnergyLine(label: String, a: Double?, b: Double?, unit: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(if (a == null) "—" else p8Fmt(a) + " " + unit, color = SimIluSeriesA, fontSize = 12.sp)
        Spacer(Modifier.width(8.dp))
        Text(if (b == null) "—" else p8Fmt(b) + " " + unit, color = SimIluSeriesB, fontSize = 12.sp)
    }
}

@Composable
private fun P8CardSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = SimIluSeriesA, fontSize = 12.sp)
            content()
        }
    }
}

@Composable
private fun P8CardSection(title: String, message: String) {
    P8CardSection(title) { Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
}
