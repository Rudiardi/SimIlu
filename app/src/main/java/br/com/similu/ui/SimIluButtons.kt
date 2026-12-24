package br.com.similu.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import br.com.similu.navigation.SimIluGlyph
@Immutable data class SimIluSegmentOption(val glyph:Int,val label:String,val value:String=label)
enum class SimIluEmphasis { Primary, Secondary, Danger }
@Composable fun SimIluButtonContainer(modifier:Modifier=Modifier,content:@Composable RowScope.()->Unit){Surface(modifier,color=MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(22.dp),shadowElevation=8.dp){Row(Modifier.fillMaxWidth().padding(horizontal=5.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.CenterVertically,content=content)}}
@Composable fun SimIluTabButton(glyph:Int,label:String,selected:Boolean,onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,labelFontSize:TextUnit=11.sp){val c=MaterialTheme.colorScheme;val tint=if(!enabled)c.onSurfaceVariant.copy(alpha=.38f) else if(selected)c.secondary else c.onSurfaceVariant;Column(modifier.clip(RoundedCornerShape(16.dp)).background(if(selected)c.secondary.copy(alpha=.13f) else androidx.compose.ui.graphics.Color.Transparent).clickable(enabled,onClick=onClick).heightIn(min=48.dp).defaultMinSize(minWidth=48.dp).padding(horizontal=3.dp,vertical=3.dp).semantics{contentDescription=label},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){SimIluGlyph(glyph,tint,selected&&enabled,Modifier.size(24.dp));Text(label,color=tint,fontSize=labelFontSize,fontWeight=if(selected)FontWeight.Bold else FontWeight.Medium,maxLines=1,softWrap=false)}}
@Composable fun SimIluSegmentedBar(options:List<SimIluSegmentOption>,selected:String,onSelect:(String)->Unit,scrollable:Boolean=false,modifier:Modifier=Modifier){val scroll= rememberScrollState();val idx=options.indexOfFirst{it.value==selected};LaunchedEffect(selected,idx,scrollable){if(scrollable&&idx>=0)scroll.animateScrollTo(idx*92)};SimIluButtonContainer(modifier){Row(if(scrollable)Modifier.horizontalScroll(scroll)else Modifier.fillMaxWidth(),horizontalArrangement=if(scrollable)Arrangement.spacedBy(3.dp)else Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){options.forEach{o->SimIluTabButton(o.glyph,o.label,o.value==selected,{onSelect(o.value)},if(scrollable)Modifier else Modifier.weight(1f),labelFontSize=12.sp)}}}}
@Composable fun SimIluActionButton(glyph:Int,label:String,onClick:()->Unit,emphasis:SimIluEmphasis=SimIluEmphasis.Secondary,modifier:Modifier=Modifier,enabled:Boolean=true){val c=MaterialTheme.colorScheme;val tint=if(emphasis==SimIluEmphasis.Danger)c.error else c.secondary;val fg=if(emphasis==SimIluEmphasis.Primary)c.onSecondary else tint;Surface(onClick=onClick,enabled=enabled,modifier=modifier.heightIn(min=48.dp).defaultMinSize(minWidth=48.dp).semantics{contentDescription=label},color=if(emphasis==SimIluEmphasis.Primary)tint else androidx.compose.ui.graphics.Color.Transparent,contentColor=fg,shape=RoundedCornerShape(16.dp),border=if(emphasis==SimIluEmphasis.Primary)null else BorderStroke(1.dp,tint.copy(alpha=if(enabled)1f else .38f))){Row(Modifier.padding(horizontal=14.dp,vertical=9.dp),horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.CenterVertically){SimIluGlyph(glyph,fg.copy(alpha=if(enabled)1f else .38f),false,Modifier.size(20.dp));Text(label,color=fg.copy(alpha=if(enabled)1f else .38f),fontWeight=FontWeight.SemiBold,fontSize=13.sp)}}}
@Composable fun SimIluIconButton(glyph:Int,description:String,onClick:()->Unit,selected:Boolean=false,modifier:Modifier=Modifier,enabled:Boolean=true){val c=MaterialTheme.colorScheme;val tint=if(selected)c.secondary else c.onSurfaceVariant;Surface(onClick=onClick,enabled=enabled,modifier=modifier.size(48.dp).semantics{contentDescription=description},shape=CircleShape,color=if(selected)c.secondary.copy(alpha=.13f)else androidx.compose.ui.graphics.Color.Transparent,border=BorderStroke(1.dp,tint.copy(alpha=if (enabled) .55f else .2f))){Box(contentAlignment=Alignment.Center){SimIluGlyph(glyph,tint.copy(alpha=if(enabled)1f else .38f),selected,Modifier.size(24.dp))}}}
@Composable fun SimIluChip(label:String,selected:Boolean,onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true){val c=MaterialTheme.colorScheme;val tint=if(selected)c.secondary else c.onSurfaceVariant;Surface(onClick=onClick,enabled=enabled,modifier=modifier.heightIn(min=32.dp).semantics{contentDescription=label},shape=RoundedCornerShape(16.dp),color=if(selected)c.secondary.copy(alpha=.13f)else androidx.compose.ui.graphics.Color.Transparent,border=BorderStroke(1.dp,tint.copy(alpha=if (enabled) .45f else .18f))){Box(Modifier.padding(horizontal=11.dp,vertical=6.dp),contentAlignment=Alignment.Center){Text(label,color=tint.copy(alpha=if(enabled)1f else .38f),fontSize=11.sp,fontWeight=if(selected)FontWeight.Bold else FontWeight.Medium,maxLines=1)}}}
