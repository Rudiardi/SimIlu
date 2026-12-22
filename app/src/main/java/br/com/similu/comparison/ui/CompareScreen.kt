package br.com.similu.comparison.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.similu.ies.IesParser
import br.com.similu.navigation.CompareViewModel
import br.com.similu.photometry.LuminaireComparisonEngine
import br.com.similu.photometry.RoadConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF0A1020)
private val CardBg = Color(0xFF121D31)
private val Aqua = Color(0xFF42D9D0)
private val Muted = Color(0xFF9AA9C2)
private val Txt = Color(0xFFF3F6FF)

@Composable
fun CompareScreen(config: RoadConfig, tilt: Double, refined: Boolean, onEditSimulation: () -> Unit, vm: CompareViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val pickerA = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { loadIes(it, context.contentResolver, scope, { p, n -> vm.update { it.copy(iesA=p,nameA=n,stale=true) } }, { error=it }) } }
    val pickerB = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let { loadIes(it, context.contentResolver, scope, { p, n -> vm.update { it.copy(iesB=p,nameB=n,stale=true) } }, { error=it }) } }
    fun calculate() {
        val a=state.iesA; val b=state.iesB
        if (a == null || b == null) { error="Selecione os arquivos IES de A e B."; return }
        scope.launch {
            loading=true; error=null
            try {
                val result=withContext(Dispatchers.Default) {
                    LuminaireComparisonEngine.calculate(
                        a,b,config,
                        state.mfA.replace(",",".").toDouble(),state.fluxA.replace(",",".").toDouble(),state.rotationA.toDouble(),
                        state.mfB.replace(",",".").toDouble(),state.fluxB.replace(",",".").toDouble(),state.rotationB.toDouble(),
                        tilt,refined
                    )
                }
                vm.update { it.copy(result=result,stale=false) }
            } catch(e:Exception) { error=e.message ?: "Falha na comparação." }
            finally { loading=false }
        }
    }
    LaunchedEffect(state.iesA,state.iesB) {
        if (state.iesA != null && state.iesB != null) { delay(2000); calculate() }
    }
    LaunchedEffect(state.rotationA,state.rotationB) {
        if (state.iesA != null && state.iesB != null) { delay(300); calculate() }
    }
    Column(Modifier.fillMaxSize().background(Bg).padding(12.dp), verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Comparar luminárias",color=Txt,style=MaterialTheme.typography.headlineSmall); Text("Mesma geometria e escala fotométrica",color=Muted,fontSize=11.sp) }
            TextButton(onClick=onEditSimulation) { Text("Editar na Simulação",color=Aqua) }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            CompareSide("A",state.nameA,state.mfA,state.fluxA,state.rotationA,Modifier.weight(1f),
                { pickerA.launch(arrayOf("*/*")) },
                { v -> vm.update { it.copy(mfA=v,stale=true) } },
                { v -> vm.update { it.copy(fluxA=v,stale=true) } },
                { vm.update { it.copy(rotationA=((it.rotationA.toDoubleOrNull() ?: 0.0)+90.0).rem(360.0).toInt().toString()) } })
            CompareSide("B",state.nameB,state.mfB,state.fluxB,state.rotationB,Modifier.weight(1f),
                { pickerB.launch(arrayOf("*/*")) },
                { v -> vm.update { it.copy(mfB=v,stale=true) } },
                { v -> vm.update { it.copy(fluxB=v,stale=true) } },
                { vm.update { it.copy(rotationB=((it.rotationB.toDoubleOrNull() ?: 0.0)+90.0).rem(360.0).toInt().toString()) } })
        }
        Button(onClick={calculate()},enabled=!loading,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Aqua,contentColor=Bg)) {
            Text(if(loading) "Comparando…" else "Comparar")
        }
        error?.let { Text(it,color=Color(0xFFFF8A8A),fontSize=11.sp) }
        state.result?.let { result ->
            if(state.stale) Text("Parâmetros alterados — toque em Comparar.",color=Color(0xFFFFC66D),fontSize=11.sp)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                HeatmapPanel("A",result.a.visualGrid,result.a.visualNx,result.a.visualNy,Modifier.weight(1f))
                HeatmapPanel("B",result.b.visualGrid,result.b.visualNx,result.b.visualNy,Modifier.weight(1f))
            }
            Text("Escala fixa: 0–10 lx • mesma paleta DIALux para A e B.",color=Muted,fontSize=10.sp)
            Card(colors=CardDefaults.cardColors(containerColor=CardBg)) {
                Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("MÉTRICAS • A × B",color=Aqua,fontSize=11.sp)
                    CompareRow("Em",result.a.average,result.b.average,result.averageDifference)
                    CompareRow("Emin",result.a.minimum,result.b.minimum,result.minimumDifference)
                    CompareRow("Emax",result.a.maximum,result.b.maximum,result.maximumDifference)
                    CompareRow("U₀",result.a.uniformity,result.b.uniformity,result.uniformityDifference)
                }
            }
            Text("Diferença absoluta entre os resultados de A e B. A escala do mapa permanece fixa.",color=Muted,fontSize=10.sp)
        }
    }
}

private fun loadIes(uri: Uri, resolver: android.content.ContentResolver, scope: kotlinx.coroutines.CoroutineScope, onLoaded:(br.com.similu.ies.Photometry,String)->Unit, onError:(String)->Unit) {
    scope.launch {
        try {
            val raw=withContext(Dispatchers.IO){resolver.openInputStream(uri)?.bufferedReader()?.use{it.readText()} ?: error("Não foi possível ler o IES.")}
            val parsed=withContext(Dispatchers.Default){IesParser.parse(raw)}
            onLoaded(parsed,uri.lastPathSegment?.substringAfterLast("/") ?: "curva.ies")
        } catch(e:Exception){onError(e.message ?: "Falha ao importar IES.")}
    }
}

@Composable
private fun CompareSide(title:String,name:String,mf:String,flux:String,rotation:String,modifier:Modifier,onPick:()->Unit,onMf:(String)->Unit,onFlux:(String)->Unit,onRotate:()->Unit) {
    Card(modifier,colors=CardDefaults.cardColors(containerColor=CardBg),shape=RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text("LUMINÁRIA $title",color=Aqua,fontSize=11.sp)
            Text(name,color=Muted,fontSize=9.sp,maxLines=2,minLines=2)
            OutlinedButton(onClick=onPick,modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(3.dp)) { Text("IES",fontSize=10.sp) }
            OutlinedTextField(mf,onMf,modifier=Modifier.fillMaxWidth(),label={Text("MF",fontSize=9.sp)},singleLine=true)
            OutlinedTextField(flux,onFlux,modifier=Modifier.fillMaxWidth(),label={Text("Fluxo ×",fontSize=9.sp)},singleLine=true)
            Text("Rotação: $rotation°",color=Txt,fontSize=10.sp)
            OutlinedButton(onClick=onRotate,modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(3.dp)) { Text("Girar 90°",fontSize=10.sp) }
        }
    }
}

@Composable
private fun HeatmapPanel(label:String,values:List<Double>,nx:Int,ny:Int,modifier:Modifier) {
    Column(modifier,verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Text(label,color=Txt,fontSize=10.sp)
        Canvas(Modifier.fillMaxWidth().height(170.dp).background(Color(0xFF080D17),RoundedCornerShape(8.dp))) {
            if(nx>1&&ny>1&&values.size>=nx*ny) {
                val cw=size.width/nx; val ch=size.height/ny
                for(y in 0 until ny) for(x in 0 until nx) {
                    val v=values[y*nx+x].coerceIn(0.0,10.0)
                    val stops=listOf(Color.Black,Color(0xFF7A00B8),Color.Blue,Color.Cyan,Color.Green,Color.Yellow,Color(0xFFFF6B00),Color.Red,Color.White)
                    val t=(v/10.0*(stops.size-1)).toFloat(); val i=t.toInt().coerceIn(0,stops.lastIndex-1)
                    drawRect(androidx.compose.ui.graphics.lerp(stops[i],stops[i+1],t-i),androidx.compose.ui.geometry.Offset(x*cw,y*ch),androidx.compose.ui.geometry.Size(cw+0.5f,ch+0.5f))
                }
            }
        }
    }
}

@Composable
private fun CompareRow(label:String,a:Double,b:Double,difference:Double) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(label,color=Txt,fontSize=11.sp,modifier=Modifier.weight(1f))
        Text("%.2f".format(a),color=Txt,fontSize=11.sp,modifier=Modifier.weight(1f))
        Text("%.2f".format(b),color=Txt,fontSize=11.sp,modifier=Modifier.weight(1f))
        Text("Δ %.2f (%.1f%%)".format(difference, if (a != 0.0) difference / kotlin.math.abs(a) * 100.0 else 0.0),color=Aqua,fontSize=10.sp,modifier=Modifier.weight(1.2f))
    }
}
