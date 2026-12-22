package br.com.similu.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import br.com.similu.BuildConfig
import br.com.similu.settings.SettingsRepository
import kotlinx.coroutines.launch

private val Aqua = Color(0xFF42D9D0)

@Composable
fun SettingsScreen() {
    val context=LocalContext.current
    val colors = MaterialTheme.colorScheme
    val bg = colors.background
    val cardBg = colors.surface
    val txt = colors.onSurface
    val muted = colors.onSurfaceVariant
    val repository= remember(context){SettingsRepository(context)}
    val settings by repository.settings.collectAsState(initial=br.com.similu.settings.PersistedSettings())
    val scope= rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(bg).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Ajustes",color=txt,style=MaterialTheme.typography.headlineSmall)
        Card(colors=CardDefaults.cardColors(containerColor=cardBg),shape=RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("Tema do aplicativo",color=Aqua,fontSize=12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("Sistema", "Claro", "Escuro").forEach { mode ->
                        FilterChip(selected = settings.themeMode == mode, onClick = { scope.launch { repository.update { it.copy(themeMode = mode) } } }, label = { Text(mode) })
                    }
                }
                Text("Unidades e apresentação",color=Aqua,fontSize=12.sp)
                Text("Unidade de comprimento: metros (m)",color=Txt,fontSize=13.sp)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("Separador decimal",color=Txt)
                    TextButton(onClick={scope.launch{repository.update{it.copy(decimalSeparator=if(it.decimalSeparator=="Vírgula")"Ponto" else "Vírgula")}}}) { Text(settings.decimalSeparator,color=Aqua) }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) { Text("Escala DIALux fixa",color=Txt); Text("Paleta fixa de 0 a 10 lux",color=muted,fontSize=10.sp) }
                    Switch(settings.fixedDialuxScale,{v->scope.launch{repository.update{it.copy(fixedDialuxScale=v)}}})
                }
                if(!settings.fixedDialuxScale) OutlinedTextField(settings.customMaximumLux.toString(),{v->v.replace(",",".").toFloatOrNull()?.let{n->scope.launch{repository.update{it.copy(customMaximumLux=n.coerceIn(0.1f,10000f))}}}},label={Text("Máximo personalizado (lux)")},singleLine=true)
            }
        }
        Card(colors=CardDefaults.cardColors(containerColor=CardBg),shape=RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                Text("Valores padrão",color=Aqua,fontSize=12.sp)
                OutlinedTextField(settings.defaultMf.toString(),{v->v.replace(",",".").toFloatOrNull()?.let{n->scope.launch{repository.update{it.copy(defaultMf=n.coerceIn(0.01f,1.5f))}}}},label={Text("Fator de manutenção (MF)")},singleLine=true)
                OutlinedTextField(settings.defaultFlux.toString(),{v->v.replace(",",".").toFloatOrNull()?.let{n->scope.launch{repository.update{it.copy(defaultFlux=n.coerceIn(0.01f,3f))}}}},label={Text("Escala de fluxo")},singleLine=true)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text("Malha refinada por padrão",color=Txt); Switch(settings.refinedGrid,{v->scope.launch{repository.update{it.copy(refinedGrid=v)}}}) }
            }
        }
        Card(colors=CardDefaults.cardColors(containerColor=CardBg),shape=RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Tempos de recálculo",color=Aqua,fontSize=12.sp)
                Text("Alterações comuns: ${settings.normalDelayMs} ms",color=Txt,fontSize=12.sp)
                Slider(settings.normalDelayMs.toFloat(),{v->scope.launch{repository.update{it.copy(normalDelayMs=v.toInt().coerceIn(200,10000))}}},valueRange=200f..10000f)
                Text("Giro de 90°: ${settings.rotationDelayMs} ms",color=Txt,fontSize=12.sp)
                Slider(settings.rotationDelayMs.toFloat(),{v->scope.launch{repository.update{it.copy(rotationDelayMs=v.toInt().coerceIn(100,2000))}}},valueRange=100f..2000f)
            }
        }
        Text("SimIlu • versão ${BuildConfig.VERSION_NAME}",color=Muted,fontSize=11.sp)
    }
}
