package br.com.similu.settings.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.similu.BuildConfig
import br.com.similu.settings.PersistedSettings
import br.com.similu.settings.SettingsRepository
import br.com.similu.ui.SimIluActionButton
import br.com.similu.ui.SimIluChip
import br.com.similu.ui.SimIluEmphasis
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val repository = remember(context) { SettingsRepository(context) }
    val settings by repository.settings.collectAsState(initial = PersistedSettings())
    val scope = rememberCoroutineScope()
    val accent = colors.primary
    val bg = colors.background
    val cardBg = colors.surface
    val txt = colors.onSurface
    val muted = colors.onSurfaceVariant

    Column(
        Modifier.fillMaxSize()
            .background(bg)
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .statusBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("AJUSTES", color = txt, fontSize = 22.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Card(colors = CardDefaults.cardColors(containerColor = cardBg), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tema do aplicativo", color = accent, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Sistema", "Claro", "Escuro").forEach { mode ->
                        SimIluChip(mode, settings.themeMode == mode, {
                            scope.launch { repository.update { it.copy(themeMode = mode) } }
                        })
                    }
                }
                Text("Unidades e apresentação", color = accent, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                Text("Unidade de comprimento: metros (m)", color = txt, fontSize = MaterialTheme.typography.bodySmall.fontSize)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Separador decimal", color = txt)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.decimalSeparator == "Vírgula",
                            onClick = { scope.launch { repository.update { it.copy(decimalSeparator = "Vírgula") } } },
                            label = { Text("Vírgula") }
                        )
                        FilterChip(
                            selected = settings.decimalSeparator == "Ponto",
                            onClick = { scope.launch { repository.update { it.copy(decimalSeparator = "Ponto") } } },
                            label = { Text("Ponto") }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Escala DIALux fixa", color = txt)
                        Text("Paleta fixa de 0 a 10 lx", color = muted, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                    }
                    Switch(settings.fixedDialuxScale, { v -> scope.launch { repository.update { it.copy(fixedDialuxScale = v) } } })
                }
                if (!settings.fixedDialuxScale) {
                    OutlinedTextField(
                        settings.customMaximumLux.toPtBr(),
                        { v -> v.replace(",", ".").toFloatOrNull()?.let { n -> scope.launch { repository.update { it.copy(customMaximumLux = n.coerceIn(0.1f, 10000f)) } } } },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Máximo personalizado (lx)") },
                        singleLine = true
                    )
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = cardBg), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Valores padrão", color = accent, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                OutlinedTextField(
                    settings.defaultMf.toPtBr(),
                    { v -> v.replace(",", ".").toFloatOrNull()?.let { n -> scope.launch { repository.update { it.copy(defaultMf = n.coerceIn(0.01f, 1.5f)) } } } },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Fator de manutenção (MF)") }, singleLine = true
                )
                OutlinedTextField(
                    settings.defaultFlux.toPtBr(),
                    { v -> v.replace(",", ".").toFloatOrNull()?.let { n -> scope.launch { repository.update { it.copy(defaultFlux = n.coerceIn(0.01f, 3f)) } } } },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Escala de fluxo") }, singleLine = true
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Malha refinada por padrão", color = txt)
                    Switch(settings.refinedGrid, { v -> scope.launch { repository.update { it.copy(refinedGrid = v) } } })
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = cardBg), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Tempos de recálculo", color = accent, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                DelaySetting(
                    label = "Alterações comuns",
                    value = settings.normalDelayMs,
                    range = 200..10000,
                    onChange = { v -> scope.launch { repository.update { it.copy(normalDelayMs = v) } } }
                )
                DelaySetting(
                    label = "Giro de 90°",
                    value = settings.rotationDelayMs,
                    range = 100..2000,
                    onChange = { v -> scope.launch { repository.update { it.copy(rotationDelayMs = v) } } }
                )
                Text("Os tempos são aplicados automaticamente aos recálculos da Simulação e do Comparar.", color = muted, fontSize = MaterialTheme.typography.labelSmall.fontSize)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = cardBg), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Sobre", color = accent, fontSize = MaterialTheme.typography.labelSmall.fontSize)
                Text("SimIlu", color = txt, fontSize = MaterialTheme.typography.bodyMedium.fontSize)
                Text("Versão ${BuildConfig.VERSION_NAME}", color = muted, fontSize = MaterialTheme.typography.bodySmall.fontSize)
            }
        }
    }
}

@Composable
private fun DelaySetting(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // O rótulo ocupa sua própria linha: não disputa largura com o campo em telas estreitas.
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.labelSmall.fontSize)
        OutlinedTextField(
            value = text,
            onValueChange = { next ->
                val digits = next.filter(Char::isDigit).take(5)
                text = digits
                digits.toIntOrNull()?.let { onChange(it.coerceIn(range)) }
            },
            modifier = Modifier.fillMaxWidth(),
            suffix = { Text("ms") },
            supportingText = { Text("Faixa: ${range.first}–${range.last} ms") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt().coerceIn(range)) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        )
    }
}

private fun Float.toPtBr(): String = DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale("pt", "BR"))).format(this)
