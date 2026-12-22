package br.com.similu.navigation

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
    AJUSTES("Ajustes", 3, "Aba Ajustes")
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
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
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
                Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = if (imeVisible) 0.dp else 76.dp)) {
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
                NavigationItem(tab, selected == tab, Modifier.weight(1f)) { onSelected(tab) }
            }
        }
    }
}

@Composable
private fun NavigationRail(selected: SimIluTab, onSelected: (SimIluTab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxHeight().width(92.dp), shadowElevation = 8.dp) {
        Column(Modifier.fillMaxHeight().padding(vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SimIluTab.entries.forEach { tab -> NavigationItem(tab, selected == tab, Modifier.fillMaxWidth().padding(horizontal = 5.dp)) { onSelected(tab) } }
        }
    }
}

@Composable
private fun NavigationItem(tab: SimIluTab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.clip(RoundedCornerShape(16.dp))
            .background(if (selected) color.copy(alpha = 0.13f) else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 3.dp, vertical = 3.dp)
            .semantics { contentDescription = tab.description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SimIluGlyph(tab.glyph, color, selected, Modifier.size(24.dp))
        Text(tab.label, color = color, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

@Composable
fun SimIluGlyph(glyph: Int, tint: Color, filled: Boolean = false, modifier: Modifier = Modifier.size(24.dp)) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    Canvas(modifier.semantics { contentDescription = when (glyph) { 0 -> "Poste de iluminação"; 1 -> "Comparação de colunas"; 2 -> "Régua de medição"; else -> "Engrenagem de ajustes" } }) {
        val sw = 1.8.dp.toPx()
        val stroke = Stroke(sw, cap = StrokeCap.Round)
        val cx = size.width / 2f
        val cy = size.height / 2f
        when (glyph) {
            0 -> {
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
            else -> {
                val outer=Path()
                for(i in 0 until 32){ val a=Math.PI*i/16.0; val r=if(i%4==0||i%4==1) 0.46f else 0.37f; val x=cx+kotlin.math.cos(a).toFloat()*size.width*r; val y=cy+kotlin.math.sin(a).toFloat()*size.height*r; if(i==0)outer.moveTo(x,y) else outer.lineTo(x,y) }
                outer.close()
                if(filled) drawPath(outer,tint) else drawPath(outer,tint,style=stroke)
                drawCircle(if(filled) surfaceColor else tint, size.minDimension*.14f, style=if(filled) androidx.compose.ui.graphics.drawscope.Fill else stroke)
            }
        }
    }
}
