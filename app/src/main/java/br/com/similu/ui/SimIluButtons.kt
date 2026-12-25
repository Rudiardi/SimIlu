package br.com.similu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import br.com.similu.navigation.SimIluGlyph
import br.com.similu.ui.theme.SimIluSpacing

@Immutable
data class SimIluSegmentOption(val glyph: Int, val label: String, val value: String = label)

enum class SimIluEmphasis { Primary, Secondary, Danger }

@Composable
fun SimIluButtonContainer(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Surface(modifier, color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().padding(horizontal = SimIluSpacing.x1, vertical = SimIluSpacing.x1),
            horizontalArrangement = Arrangement.spacedBy(SimIluSpacing.x1), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
fun SimIluTabButton(
    glyph: Int, label: String, selected: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, labelFontSize: TextUnit = 12.sp
) {
    val c = MaterialTheme.colorScheme
    val tint = if (!enabled) c.onSurfaceVariant.copy(alpha = .38f) else if (selected) c.primary else c.onSurfaceVariant
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(if (selected) c.primary.copy(alpha = .10f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(enabled, onClick = onClick)
            .heightIn(min = SimIluSpacing.controlHeight).defaultMinSize(minWidth = SimIluSpacing.controlHeight)
            .padding(horizontal = 3.dp, vertical = 3.dp)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        SimIluGlyph(glyph, tint, selected && enabled, Modifier.size(24.dp))
        Text(label, color = tint, fontSize = labelFontSize,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SimIluSegmentedBar(
    options: List<SimIluSegmentOption>, selected: String, onSelect: (String) -> Unit,
    scrollable: Boolean = false, modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    val idx = options.indexOfFirst { it.value == selected }
    LaunchedEffect(selected, idx, scrollable) { if (scrollable && idx >= 0) scroll.animateScrollTo(idx * 92) }
    SimIluButtonContainer(modifier) {
        Row(if (scrollable) Modifier.horizontalScroll(scroll) else Modifier.fillMaxWidth(),
            horizontalArrangement = if (scrollable) Arrangement.spacedBy(3.dp) else Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            options.forEach { option ->
                SimIluTabButton(option.glyph, option.label, option.value == selected,
                    { onSelect(option.value) }, if (scrollable) Modifier else Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun SimIluActionButton(
    glyph: Int, label: String, onClick: () -> Unit,
    emphasis: SimIluEmphasis = SimIluEmphasis.Secondary,
    modifier: Modifier = Modifier, enabled: Boolean = true
) {
    val c = MaterialTheme.colorScheme
    val danger = emphasis == SimIluEmphasis.Danger
    val primary = emphasis == SimIluEmphasis.Primary
    val tint = if (danger) c.error else c.primary
    val foreground = when {
        primary -> c.onPrimaryContainer
        else -> tint
    }
    Surface(
        onClick = onClick, enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp).defaultMinSize(minWidth = 48.dp)
            .semantics { contentDescription = label },
        color = if (primary) c.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        contentColor = foreground, shape = RoundedCornerShape(12.dp),
        border = if (primary) null else BorderStroke(1.dp, tint.copy(alpha = if (enabled) 0.65f else 0.22f))
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = SimIluSpacing.x3, vertical = SimIluSpacing.x2),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SimIluGlyph(glyph, foreground.copy(alpha = if (enabled) 1f else .38f), false, Modifier.size(24.dp))
            Text(label, color = foreground.copy(alpha = if (enabled) 1f else .38f),
                fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1,
                softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SimIluIconButton(
    glyph: Int, description: String, onClick: () -> Unit, selected: Boolean = false,
    modifier: Modifier = Modifier, enabled: Boolean = true
) {
    val c = MaterialTheme.colorScheme
    val tint = if (selected) c.primary else c.onSurfaceVariant
    Surface(
        onClick = onClick, enabled = enabled,
        modifier = modifier.size(48.dp).semantics { contentDescription = description },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) c.primary.copy(alpha = .10f) else androidx.compose.ui.graphics.Color.Transparent,
        border = BorderStroke(1.dp, tint.copy(alpha = if (enabled) .45f else .2f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            SimIluGlyph(glyph, tint.copy(alpha = if (enabled) 1f else .38f), selected, Modifier.size(22.dp))
        }
    }
}

@Composable
fun SimIluChip(
    label: String, selected: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true
) {
    val c = MaterialTheme.colorScheme
    val tint = if (selected) c.primary else c.onSurfaceVariant
    Surface(
        onClick = onClick, enabled = enabled,
        modifier = modifier.height(48.dp).semantics { contentDescription = label },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) c.primary.copy(alpha = .10f) else androidx.compose.ui.graphics.Color.Transparent,
        border = BorderStroke(1.dp, tint.copy(alpha = if (enabled) .45f else .18f))
    ) {
        Box(Modifier.fillMaxHeight().padding(horizontal = 11.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center) {
            Text(label, color = tint.copy(alpha = if (enabled) 1f else .38f),
                fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}
