package br.com.similu.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val NavCard = Color(0xFF121D31)
private val NavAqua = Color(0xFF42D9D0)
private val NavMuted = Color(0xFF9AA9C2)
private val NavText = Color(0xFFF3F6FF)

enum class SimIluTab(val label: String, val glyph: Int) {
    SIMULACAO("Simulação", 0),
    COMPARAR("Comparar", 1),
    MEDICAO("Medição", 2),
    AJUSTES("Ajustes", 3)
}

/**
 * Navegação adaptativa. O conteúdo é mantido no mesmo host e a tela 3D deve
 * receber active=false fora da aba Simulação para chamar onPause().
 */
@Composable
fun SimIluNavigationLayout(
    selected: SimIluTab,
    imeVisible: Boolean,
    onSelected: (SimIluTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val stateHolder = rememberSaveableStateHolder()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                if (!imeVisible) NavigationRail(selected, onSelected)
                Box(Modifier.weight(1f).fillMaxHeight()) { stateHolder.SaveableStateProvider(selected.name) { content() } }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { stateHolder.SaveableStateProvider(selected.name) { content() } }
                if (!imeVisible) FloatingNavigationBar(selected, onSelected)
            }
        }
    }
}

@Composable
private fun FloatingNavigationBar(selected: SimIluTab, onSelected: (SimIluTab) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
        color = NavCard,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 12.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 7.dp),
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
    Surface(color = NavCard, modifier = Modifier.fillMaxHeight().width(92.dp), shadowElevation = 8.dp) {
        Column(
            Modifier.fillMaxHeight().padding(vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SimIluTab.entries.forEach { tab ->
                NavigationItem(tab, selected == tab, Modifier.fillMaxWidth().padding(horizontal = 5.dp)) { onSelected(tab) }
            }
        }
    }
}

@Composable
private fun NavigationItem(tab: SimIluTab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) NavAqua else NavMuted
    Column(
        modifier.clipForNav().clickable(onClick = onClick).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Canvas(Modifier.size(23.dp)) {
            val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            val c = color
            when (tab.glyph) {
                0 -> {
                    drawLine(c, Offset(size.width * .12f, size.height * .82f), Offset(size.width * .88f, size.height * .82f), 1.8.dp.toPx())
                    drawLine(c, Offset(size.width * .22f, size.height * .78f), Offset(size.width * .22f, size.height * .28f), 1.8.dp.toPx())
                    drawLine(c, Offset(size.width * .78f, size.height * .78f), Offset(size.width * .78f, size.height * .28f), 1.8.dp.toPx())
                    drawLine(c, Offset(size.width * .22f, size.height * .28f), Offset(size.width * .78f, size.height * .28f), 1.8.dp.toPx())
                    drawLine(c, Offset(size.width * .5f, size.height * .28f), Offset(size.width * .5f, size.height * .08f), 1.8.dp.toPx())
                }
                1 -> {
                    drawRoundRect(c, topLeft = Offset(size.width*.05f,size.height*.2f), size = androidx.compose.ui.geometry.Size(size.width*.39f,size.height*.62f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = stroke)
                    drawRoundRect(c, topLeft = Offset(size.width*.56f,size.height*.2f), size = androidx.compose.ui.geometry.Size(size.width*.39f,size.height*.62f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = stroke)
                    drawLine(c, Offset(size.width*.5f,size.height*.1f), Offset(size.width*.5f,size.height*.9f), 1.5.dp.toPx())
                }
                2 -> {
                    drawCircle(c, radius = size.minDimension*.38f, style = stroke)
                    drawLine(c, Offset(size.width*.5f,size.height*.5f), Offset(size.width*.5f,size.height*.22f), 1.8.dp.toPx())
                    drawLine(c, Offset(size.width*.5f,size.height*.5f), Offset(size.width*.73f,size.height*.62f), 1.8.dp.toPx())
                }
                else -> {
                    drawCircle(c, radius = size.minDimension*.16f, center = Offset(size.width*.5f,size.height*.5f), style = stroke)
                    for (i in 0..7) {
                        val a = Math.PI * i / 4.0
                        val p1 = Offset(size.width*.5f + kotlin.math.cos(a).toFloat()*size.width*.25f, size.height*.5f + kotlin.math.sin(a).toFloat()*size.height*.25f)
                        val p2 = Offset(size.width*.5f + kotlin.math.cos(a).toFloat()*size.width*.43f, size.height*.5f + kotlin.math.sin(a).toFloat()*size.height*.43f)
                        drawLine(c,p1,p2,1.8.dp.toPx(),StrokeCap.Round)
                    }
                }
            }
        }
        Text(tab.label, color = color, fontSize = 9.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        if (selected) Box(Modifier.width(20.dp).height(2.dp).background(NavAqua, RoundedCornerShape(2.dp)))
    }
}

private fun Modifier.clipForNav(): Modifier = this.then(Modifier)

@Composable
fun SimIluGlyph(glyph: Int, tint: Color, modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
        val s = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round)
        when (glyph) {
            0 -> { drawLine(tint, Offset(size.width*.12f,size.height*.82f),Offset(size.width*.88f,size.height*.82f),2.dp.toPx()); drawLine(tint,Offset(size.width*.22f,size.height*.78f),Offset(size.width*.22f,size.height*.25f),2.dp.toPx()); drawLine(tint,Offset(size.width*.78f,size.height*.78f),Offset(size.width*.78f,size.height*.25f),2.dp.toPx()); drawLine(tint,Offset(size.width*.22f,size.height*.25f),Offset(size.width*.78f,size.height*.25f),2.dp.toPx()) }
            1 -> { drawRoundRect(tint,Offset(size.width*.04f,size.height*.18f),androidx.compose.ui.geometry.Size(size.width*.42f,size.height*.64f),androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),style=s); drawRoundRect(tint,Offset(size.width*.54f,size.height*.18f),androidx.compose.ui.geometry.Size(size.width*.42f,size.height*.64f),androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),style=s) }
            2 -> { drawCircle(tint,size.minDimension*.4f,style=s); drawLine(tint,Offset(size.width*.5f,size.height*.5f),Offset(size.width*.5f,size.height*.22f),2.dp.toPx()); drawLine(tint,Offset(size.width*.5f,size.height*.5f),Offset(size.width*.72f,size.height*.62f),2.dp.toPx()) }
            else -> { drawCircle(tint,size.minDimension*.18f,style=s); for(i in 0..7){ val a=Math.PI*i/4.0; drawLine(tint,Offset(size.width*.5f+kotlin.math.cos(a).toFloat()*size.width*.25f,size.height*.5f+kotlin.math.sin(a).toFloat()*size.height*.25f),Offset(size.width*.5f+kotlin.math.cos(a).toFloat()*size.width*.43f,size.height*.5f+kotlin.math.sin(a).toFloat()*size.height*.43f),2.dp.toPx()) } }
        }
    }
}
