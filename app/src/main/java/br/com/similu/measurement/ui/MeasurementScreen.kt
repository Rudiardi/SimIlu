package br.com.similu.measurement.ui
import br.com.similu.ui.SimIluActionButton
import br.com.similu.ui.SimIluEmphasis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.similu.ui.theme.SimIluNumericTextStyle
import br.com.similu.measurement.MeasurementEngine
import br.com.similu.navigation.MeasurementViewModel

@Composable
fun MeasurementScreen(vm: MeasurementViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val clipboard = LocalClipboardManager.current
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("Medição real", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall)
        Text("Informe a malha e registre a iluminância em lux.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberSetting("Linhas", state.rows.toString(), Modifier.weight(1f)) { v -> v.toIntOrNull()?.let { n -> vm.update { old -> old.copy(rows = n.coerceIn(1,50), cells = emptyMap(), generated = false, result = null) } } }
            NumberSetting("Colunas", state.columns.toString(), Modifier.weight(1f)) { v -> v.toIntOrNull()?.let { n -> vm.update { old -> old.copy(columns = n.coerceIn(1,50), cells = emptyMap(), generated = false, result = null) } } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberSetting("Comprimento (m)", state.lengthMeters, Modifier.weight(1f)) { v -> vm.update { it.copy(lengthMeters = v, generated = false) } }
            NumberSetting("Largura (m)", state.widthMeters, Modifier.weight(1f)) { v -> vm.update { it.copy(widthMeters = v, generated = false) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberSetting("Origem X (m)", state.originX, Modifier.weight(1f)) { v -> vm.update { it.copy(originX = v, generated = false) } }
            NumberSetting("Origem Y (m)", state.originY, Modifier.weight(1f)) { v -> vm.update { it.copy(originY = v, generated = false) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SimIluActionButton(17,"Colar",{
                try {
                    val parsed = MeasurementEngine.parseClipboard(clipboard.getText()?.text.orEmpty())
                    val values = buildMap {
                        parsed.take(50).forEachIndexed { r, row ->
                            row.take(state.columns).forEachIndexed { c, v -> if (v != null) put(r * state.columns + c, v.toString()) }
                        }
                    }
                    vm.update { it.copy(cells = values, generated = false, result = null) }
                    error = null
                } catch (e: Exception) { error = e.message }
            },SimIluEmphasis.Secondary)
            SimIluActionButton(15,"Limpar",{vm.update{it.copy(cells=emptyMap(),generated=false,result=null)};error=null},SimIluEmphasis.Secondary)
            SimIluActionButton(4,"Gerar",{
                try {
                    val values = (0 until state.rows * state.columns).map { state.cells[it]?.replace(",", ".")?.toDoubleOrNull() }
                    val result = MeasurementEngine.calculate(state.rows, state.columns, values)
                    vm.update { it.copy(generated = true, result = result) }
                    error = if (result.emptyCount > 0) "Atenção: ${result.emptyCount} célula(s) vazia(s) foram ignoradas." else null
                } catch (e: Exception) { error = e.message }
            },SimIluEmphasis.Primary)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(state.rows, key = { it }) { row ->
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("L${row+1}", Modifier.width(30.dp).align(Alignment.CenterVertically), color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    repeat(state.columns) { col ->
                        val index = row * state.columns + col
                        OutlinedTextField(
                            value = state.cells[index].orEmpty(),
                            onValueChange = { value -> vm.update { old -> old.copy(cells = old.cells + (index to value), generated = false, result = null) } },
                            modifier = Modifier.width(76.dp),
                            singleLine = true,
                            label = { Text("C${col+1}", fontSize = MaterialTheme.typography.labelSmall.fontSize) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = SimIluNumericTextStyle,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }
        }
        state.result?.let { result ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("RESULTADO DA MEDIÇÃO", color = MaterialTheme.colorScheme.primary, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    Text("Em ${"%.2f".format(result.average)} lx • Emin ${"%.2f".format(result.minimum)} lx • Emax ${"%.2f".format(result.maximum)} lx • U₀ ${"%.3f".format(result.uniformity)}", color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    MeasurementHeatmap(result.values, result.rows, result.columns)
                }
            }
        }
    }
}

@Composable
private fun NumberSetting(label: String, value: String, modifier: Modifier, change: (String) -> Unit) {
    OutlinedTextField(value, change, modifier, label = { Text(label, fontSize = MaterialTheme.typography.labelSmall.fontSize) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), textStyle = SimIluNumericTextStyle, shape = RoundedCornerShape(12.dp))
}

@Composable
private fun MeasurementHeatmap(values: List<Double?>, rows: Int, columns: Int) {
    val maxValue = 10.0
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val cw = size.width / columns
        val ch = size.height / rows
        val stops = listOf(Color.Black, Color(0xFF7A00B8), Color.Blue, Color.Cyan, Color.Green, Color.Yellow, Color(0xFFFF6B00), Color.Red, Color.White)
        for (r in 0 until rows) for (c in 0 until columns) {
            val v = values[r*columns+c] ?: 0.0
            val t = (v/maxValue).toFloat().coerceIn(0f,1f)
            val segment = t * (stops.size-1)
            val i = segment.toInt().coerceIn(0, stops.lastIndex-1)
            drawRect(lerp(stops[i], stops[i+1], segment-i), androidx.compose.ui.geometry.Offset(c*cw,r*ch), androidx.compose.ui.geometry.Size(cw-1f,ch-1f))
        }
    }
}
