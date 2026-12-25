package br.com.similu.navigation
import br.com.similu.ui.SimIluTabButton

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class SimIluTab(val label: String, val glyph: Int, val description: String) {
    SIMULACAO("Simulação", 0, "Aba Simulação"),
    COMPARAR("Comparar", 1, "Aba Comparar"),
    MEDICAO("Medição", 2, "Aba Medição"),
    AJUSTES("Ajustes", 3, "Aba Ajustes"),
    DESEMPENHO("Desempenho 📊", 21, "Análise de desempenho luminotécnico")
}

@Composable
fun SimIluNavigationLayout(
    selected: SimIluTab,
    imeVisible: Boolean,
    onSelected: (SimIluTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val stateHolder = rememberSaveableStateHolder()
    BoxWithConstraints(modifier.fillMaxSize().statusBarsPadding().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 840.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                if (!imeVisible) NavigationRail(selected, onSelected)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    stateHolder.SaveableStateProvider(selected.name) { content() }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    stateHolder.SaveableStateProvider(selected.name) { content() }
                }
                if (!imeVisible) FloatingNavigationBar(selected, onSelected)
            }
        }
    }
}

@Composable
private fun FloatingNavigationBar(selected: SimIluTab, onSelected: (SimIluTab) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 4.dp).height(68.dp),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 8.dp
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SimIluTab.entries.forEach { tab ->
                SimIluTabButton(tab.glyph, tab.label, selected == tab, { onSelected(tab) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun NavigationRail(selected: SimIluTab, onSelected: (SimIluTab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxHeight().width(92.dp), shadowElevation = 8.dp) {
        Column(Modifier.fillMaxHeight().padding(vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SimIluTab.entries.forEach { tab -> SimIluTabButton(tab.glyph, tab.label, selected == tab, { onSelected(tab) }, Modifier.fillMaxWidth().padding(horizontal = 5.dp)) }
        }
    }
}

@Composable
fun SimIluGlyph(glyph: Int, tint: Color, filled: Boolean = false, modifier: Modifier = Modifier.size(24.dp)) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    Canvas(modifier.semantics { contentDescription = when (glyph) { 0 -> "Poste de iluminação"; 1 -> "Comparação de colunas"; 2 -> "Régua de medição"; 21 -> "Gráfico de desempenho"; else -> "Engrenagem de ajustes" } }) {
        val sw = 1.8.dp.toPx()
        val stroke = Stroke(sw, cap = StrokeCap.Round)
        val cx = size.width / 2f
        val cy = size.height / 2f
        when (glyph) {
            21 -> {\n                drawLine(tint, Offset(size.width*.12f,size.height*.88f), Offset(size.width*.12f,size.height*.12f), sw, StrokeCap.Round)\n                drawLine(tint, Offset(size.width*.12f,size.height*.88f), Offset(size.width*.92f,size.height*.88f), sw, StrokeCap.Round)\n                drawLine(tint, Offset(size.width*.22f,size.height*.72f), Offset(size.width*.43f,size.height*.52f), sw, StrokeCap.Round)\n                drawLine(tint, Offset(size.width*.43f,size.height*.52f), Offset(size.width*.62f,size.height*.62f), sw, StrokeCap.Round)\n                drawLine(tint, Offset(size.width*.62f,size.height*.62f), Offset(size.width*.88f,size.height*.22f), sw, StrokeCap.Round)\n            }\n            0 -> {
                val pole = Path().apply { moveTo(size.width*.25f,size.height*.91f); lineTo(size.width*.25f,size.height*.28f); lineTo(size.width*.55f,size.height*.28f); lineTo(size.width*.70f,size.height*.18f) }
                drawPath(pole, tint, style = stroke)
                val head = Path().apply { moveTo(size.width*.55f,size.height*.28f); lineTo(size.width*.87f,size.height*.28f); lineTo(size.width*.91f,size.height*.35f); lineTo(size.width*.67f,size.height*.35f); close() }
                if (filled) drawPath(head, tint) else drawPath(head, tint, style = stroke)
                val beam = Path().apply { moveTo(size.width*.70f,size.height*.40f); lineTo(size.width*.48f,size.height*.82f); lineTo(size.width*.94f,size.height*.82f); close() }
                drawPath(beam, tint.copy(alpha = if (filled) .22f else .6f), style = if (filled) androidx.compose.ui.graphics.drawscope.Fill else stroke)
            }
            1 -> {
                val w=size.width*.30f
                if (filled) { drawRoundRect(tint, Offset(size.width*.08f,size.height*.20f), Size(w,size.height*.60f), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())); drawRoundRect(tint, Offset(size.width*.62f,size.height*.20f), Size(w,size.height*.60f), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())) }
                else { drawRoundRect(tint, Offset(size.width*.08f,size.height*.20f), Size(w,size.height*.60f), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style=stroke); drawRoundRect(tint, Offset(size.width*.62f,size.height*.20f), Size(w,size.height*.60f), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style=stroke) }
                drawLine(tint,Offset(size.width*.43f,size.height*.40f),Offset(size.width*.57f,size.height*.40f),sw,StrokeCap.Round)
                drawLine(tint,Offset(size.width*.57f,size.height*.40f),Offset(size.width*.52f,size.height*.35f),sw,StrokeCap.Round)
                drawLine(tint,Offset(size.width*.43f,size.height*.62f),Offset(size.width*.57f,size.height*.62f),sw,StrokeCap.Round)
                drawLine(tint,Offset(size.width*.43f,size.height*.62f),Offset(size.width*.48f,size.height*.67f),sw,StrokeCap.Round)
            }
            2 -> {
                drawLine(tint,Offset(size.width*.10f,cy),Offset(size.width*.90f,cy),sw,StrokeCap.Round)
                for(i in 0..8){ val x=size.width*(.12f+i*.095f); val h=if(i%2==0).32f else .20f; drawLine(tint,Offset(x,cy-size.height*h),Offset(x,cy+size.height*h),sw,StrokeCap.Round) }
                if(filled) drawRoundRect(tint,Offset(size.width*.08f,cy-size.height*.07f),Size(size.width*.84f,size.height*.14f),androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
            }
            3 -> {
                val outer=Path()
                for(i in 0 until 32){ val a=Math.PI*i/16.0; val r=if(i%4==0||i%4==1) 0.46f else 0.37f; val x=cx+kotlin.math.cos(a).toFloat()*size.width*r; val y=cy+kotlin.math.sin(a).toFloat()*size.height*r; if(i==0)outer.moveTo(x,y) else outer.lineTo(x,y) }
                outer.close()
                if(filled) drawPath(outer,tint) else drawPath(outer,tint,style=stroke)
                drawCircle(if(filled) surfaceColor else tint, size.minDimension*.14f, style=if(filled) androidx.compose.ui.graphics.drawscope.Fill else stroke)
            }
            else -> {
                val p=Path()
                when(glyph){
                    4->{for(i in 0..2){val y=size.height*(.25f+i*.25f);drawCircle(tint,size.minDimension*.045f,Offset(size.width*.18f,y));drawLine(tint,Offset(size.width*.34f,y),Offset(size.width*.86f,y),sw)}}
                    5->{for(r in 0..1)for(c in 0..2)drawRoundRect(tint,Offset(size.width*(.1f+c*.28f),size.height*(.12f+r*.4f)),Size(size.width*.22f,size.height*.3f),androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),style=stroke)}
                    6,7,8,9->{drawArc(tint,180f,180f,false,Offset(size.width*.1f,size.height*.15f),Size(size.width*.8f,size.height*.7f),style=stroke);drawLine(tint,Offset(size.width*.5f,size.height*.5f),Offset(size.width*.8f,size.height*.28f),sw)}
                    10->{drawLine(tint,Offset(size.width*.2f,size.height*.5f),Offset(size.width*.8f,size.height*.5f),sw);drawLine(tint,Offset(size.width*.2f,size.height*.5f),Offset(size.width*.32f,size.height*.38f),sw);drawLine(tint,Offset(size.width*.2f,size.height*.5f),Offset(size.width*.32f,size.height*.62f),sw);drawLine(tint,Offset(size.width*.8f,size.height*.5f),Offset(size.width*.68f,size.height*.38f),sw);drawLine(tint,Offset(size.width*.8f,size.height*.5f),Offset(size.width*.68f,size.height*.62f),sw)}
                    11->{drawCircle(tint,size.minDimension*.34f,style=stroke);drawCircle(tint,size.minDimension*.17f,style=stroke);drawCircle(tint,size.minDimension*.04f)}
                    12->{drawRect(tint,Offset(size.width*.12f,size.height*.12f),Size(size.width*.76f,size.height*.76f),style=stroke);for(i in 1..2){drawLine(tint,Offset(size.width*(.12f+i*.253f),size.height*.12f),Offset(size.width*(.12f+i*.253f),size.height*.88f),sw);drawLine(tint,Offset(size.width*.12f,size.height*(.12f+i*.253f)),Offset(size.width*.88f,size.height*(.12f+i*.253f)),sw)}}
                    13->{p.moveTo(size.width*.5f,size.height*.08f);p.lineTo(size.width*.9f,size.height*.35f);p.lineTo(size.width*.9f,size.height*.72f);p.lineTo(size.width*.5f,size.height*.94f);p.lineTo(size.width*.1f,size.height*.72f);p.lineTo(size.width*.1f,size.height*.35f);p.close();drawPath(p,tint,style=stroke)}
                    14->{for((a,b) in listOf(Offset(.12f,.12f) to Offset(.38f,.38f),Offset(.88f,.12f) to Offset(.62f,.38f),Offset(.12f,.88f) to Offset(.38f,.62f),Offset(.88f,.88f) to Offset(.62f,.62f)))drawLine(tint,Offset(size.width*a.x,size.height*a.y),Offset(size.width*b.x,size.height*b.y),sw)}
                    15->{drawLine(tint,Offset(size.width*.2f,size.height*.2f),Offset(size.width*.8f,size.height*.8f),sw,StrokeCap.Round);drawLine(tint,Offset(size.width*.8f,size.height*.2f),Offset(size.width*.2f,size.height*.8f),sw,StrokeCap.Round)}
                    16->{drawArc(tint,210f,300f,false,Offset(size.width*.12f,size.height*.12f),Size(size.width*.76f,size.height*.76f),style=stroke)}
                    17,18->{drawRoundRect(tint,Offset(size.width*.12f,size.height*.5f),Size(size.width*.76f,size.height*.36f),androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),style=stroke);drawLine(tint,Offset(size.width*.5f,size.height*.68f),Offset(size.width*.5f,size.height*.12f),sw,StrokeCap.Round);drawLine(tint,Offset(size.width*.5f,size.height*.12f),Offset(size.width*.32f,size.height*.3f),sw);drawLine(tint,Offset(size.width*.5f,size.height*.12f),Offset(size.width*.68f,size.height*.3f),sw)}
                    19->{drawCircle(tint,size.minDimension*.11f,Offset(size.width*.2f,size.height*.5f));drawCircle(tint,size.minDimension*.11f,Offset(size.width*.8f,size.height*.2f));drawCircle(tint,size.minDimension*.11f,Offset(size.width*.8f,size.height*.8f));drawLine(tint,Offset(size.width*.2f,size.height*.5f),Offset(size.width*.8f,size.height*.2f),sw);drawLine(tint,Offset(size.width*.2f,size.height*.5f),Offset(size.width*.8f,size.height*.8f),sw)}
                    20->{p.moveTo(size.width*.5f,size.height*.08f);p.lineTo(size.width*.92f,size.height*.88f);p.lineTo(size.width*.08f,size.height*.88f);p.close();drawPath(p,tint,style=stroke);drawLine(tint,Offset(size.width*.5f,size.height*.32f),Offset(size.width*.5f,size.height*.58f),sw)}
                    else->{drawLine(tint,Offset(size.width*.25f,size.height*.9f),Offset(size.width*.25f,size.height*.2f),sw);drawLine(tint,Offset(size.width*.25f,size.height*.2f),Offset(size.width*.85f,size.height*.2f),sw);drawCircle(tint,size.minDimension*.1f,Offset(size.width*.5f,size.height*.65f))}
                }
            }
        }
    }
}
