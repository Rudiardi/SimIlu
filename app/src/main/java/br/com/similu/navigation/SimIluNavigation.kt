package br.com.similu.navigation

import br.com.similu.ui.SimIluTabButton
import br.com.similu.ui.theme.SimIluSpacing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class SimIluTab(val label: String, val glyph: Int, val description: String) {
    SIMULACAO("Simulação", 0, "Aba Simulação"),
    DESEMPENHO("Desempenho", 21, "Análise de desempenho luminotécnico"),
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
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Use equal weights when labels fit; enable horizontal scrolling on compact or enlarged-text layouts.
        val scrollable = maxWidth < 390.dp || fontScale > 1.05f
        val scrollState = androidx.compose.foundation.rememberScrollState()
        Surface(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(start = SimIluSpacing.x3, end = SimIluSpacing.x3, bottom = SimIluSpacing.x1).height(68.dp),
            color = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.medium,
            shadowElevation = 0.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                Modifier.fillMaxSize()
                    .then(if (scrollable) Modifier.horizontalScroll(scrollState) else Modifier)
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(if (scrollable) 2.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SimIluTab.entries.forEach { tab ->
                    val itemModifier = if (scrollable) Modifier.width(if (fontScale > 1.05f) 96.dp else 76.dp) else Modifier.weight(1f)
                    SimIluTabButton(tab.glyph, tab.label, selected == tab, { onSelected(tab) }, itemModifier)
                }
            }
        }
    }
}

@Composable
private fun NavigationRail(selected: SimIluTab, onSelected: (SimIluTab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxHeight().width(92.dp)) {
        Column(Modifier.fillMaxHeight().padding(vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SimIluTab.entries.forEach { tab ->
                SimIluTabButton(tab.glyph, tab.label, selected == tab, { onSelected(tab) }, Modifier.fillMaxWidth().padding(horizontal = 5.dp))
            }
        }
    }
}

@Composable
fun SimIluGlyph(glyph: Int, tint: Color, filled: Boolean = false, modifier: Modifier = Modifier.size(24.dp)) {
    val outlined: ImageVector
    val selected: ImageVector
    when (glyph) {
        0 -> { outlined = Icons.Outlined.Lightbulb; selected = Icons.Filled.Lightbulb }
        1 -> { outlined = Icons.Outlined.CompareArrows; selected = Icons.Filled.CompareArrows }
        2 -> { outlined = Icons.Outlined.Straighten; selected = Icons.Filled.Straighten }
        3 -> { outlined = Icons.Outlined.Settings; selected = Icons.Filled.Settings }
        4 -> { outlined = Icons.Outlined.Tune; selected = Icons.Filled.Tune }
        5 -> { outlined = Icons.Outlined.GridView; selected = Icons.Filled.GridView }
        in 6..9, 21 -> { outlined = Icons.Outlined.ShowChart; selected = Icons.Filled.ShowChart }
        10 -> { outlined = Icons.Outlined.SwapHoriz; selected = Icons.Filled.SwapHoriz }
        11, 13 -> { outlined = Icons.Outlined.ViewInAr; selected = Icons.Filled.ViewInAr }
        12 -> { outlined = Icons.Outlined.GridOn; selected = Icons.Filled.GridOn }
        14 -> { outlined = Icons.Outlined.CenterFocusStrong; selected = Icons.Filled.CenterFocusStrong }
        15 -> { outlined = Icons.Outlined.Close; selected = Icons.Filled.Close }
        16 -> { outlined = Icons.Outlined.RotateRight; selected = Icons.Filled.RotateRight }
        17, 18 -> { outlined = Icons.Outlined.FileOpen; selected = Icons.Filled.FileOpen }
        19 -> { outlined = Icons.Outlined.CompareArrows; selected = Icons.Filled.CompareArrows }
        20 -> { outlined = Icons.Outlined.PlayArrow; selected = Icons.Filled.PlayArrow }
        else -> { outlined = Icons.Outlined.Info; selected = Icons.Filled.Info }
    }
    Icon(
        imageVector = if (filled) selected else outlined,
        contentDescription = null,
        tint = tint,
        modifier = modifier
    )
}
