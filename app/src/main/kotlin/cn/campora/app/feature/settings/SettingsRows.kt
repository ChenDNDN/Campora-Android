package cn.campora.app.feature.settings

import cn.campora.app.feature.home.SchoolProviders

import cn.campora.app.feature.academic.MobileAcademicPage
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import cn.campora.app.BuildConfig
import cn.campora.app.data.*
import cn.campora.app.design.*
import cn.campora.app.feature.account.*
import cn.campora.app.feature.home.*
import cn.campora.app.feature.scanner.*
import cn.campora.app.motion.*
import cn.campora.app.navigation.*
import cn.campora.app.reminder.*
import cn.campora.app.school.*

@Composable internal fun AboutMenuRow(label:String,ink:Color,muted:Color,external:Boolean=false,subtitle:String="",onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().settingsRowHeight(large=subtitle.isNotEmpty()).campusClickable(onClick=onClick)
        .padding(horizontal=SettingsCapsule.horizontal,vertical=SettingsCapsule.vertical),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label,fontSize=16.sp,color=ink)
            if(subtitle.isNotEmpty()) Text(subtitle,fontSize=13.sp,color=muted,modifier=Modifier.padding(top=3.dp))
        }
        Spacer(Modifier.width(8.dp))
        if(external) Icon(CampusVectorIcons.externalArrow,"外部链接",tint=muted,modifier=Modifier.size(16.dp))
        else Icon(Icons.Default.KeyboardArrowRight,"进入",tint=muted,modifier=Modifier.size(22.dp))
    }
}

@Composable internal fun SettingsGroup(entries:List<SettingEntry>,panel:Color,outline:Color,ink:Color,muted:Color) {
    Column(Modifier.fillMaxWidth().settingsCapsule(panel)) {
        entries.forEachIndexed { i,e ->
            if(i>0) SettingsCapsuleDivider(startIndent=if(e.icon!=null) 56.dp else SettingsCapsule.horizontal)
            val actionModifier=if(e.checked!=null) Modifier.toggleable(
                value=e.checked,role=Role.Switch,interactionSource=rememberCampusPressSource(),
                indication=LocalIndication.current,onValueChange={e.action()}
            ) else Modifier.campusClickable(onClick=e.action)
            Row(Modifier.fillMaxWidth().settingsRowHeight(large=e.sub.isNotEmpty()).then(actionModifier).padding(horizontal=SettingsCapsule.horizontal,vertical=SettingsCapsule.vertical),verticalAlignment=Alignment.CenterVertically) {
                if(e.icon!=null) {
                    Icon(e.icon,null,tint=ink,modifier=Modifier.size(24.dp))
                    Spacer(Modifier.width(16.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(e.title,fontSize=16.sp,color=ink)
                    if(e.sub.isNotEmpty()) Text(e.sub,fontSize=13.sp,color=muted,modifier=Modifier.padding(top=3.dp))
                }
                if(e.trailing.isNotEmpty()) Text(e.trailing,fontSize=14.sp,color=muted,modifier=Modifier.padding(start=6.dp))
                Spacer(Modifier.width(7.dp))
                if(e.checked!=null) CampusToggle(e.checked)
                else Icon(Icons.Default.KeyboardArrowRight,"进入",tint=muted,modifier=Modifier.size(20.dp))
            }
        }
    }
}


/** Shared single-choice row for grouped Settings/School cards (without outer capsule). */
@Composable internal fun GeneralChoiceRow(label:String,selected:String,options:List<Pair<String,String>>,
    ink:Color,muted:Color,enabled:Boolean=true,emptyLabel:String="未选择",onSelect:(String)->Unit) {
    val selectable=enabled && options.isNotEmpty()
    val menu=remember { MutableTransitionState(false) }
    LaunchedEffect(selectable) { if(!selectable) menu.targetState=false }
    val triggerSource=rememberCampusPressSource()
    val triggerPressed by triggerSource.collectIsPressedAsState()
    val shade=(if(LocalCampusDark.current) Color.White else Color.Black).copy(alpha=.10f)
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().settingsRowHeight()
            .background(if(triggerPressed && selectable) shade else Color.Transparent)
            .clickable(enabled=selectable,role=Role.Button,interactionSource=triggerSource,indication=null) { menu.targetState=!menu.targetState }
            .padding(horizontal=SettingsCapsule.horizontal,vertical=SettingsCapsule.vertical),
            verticalAlignment=Alignment.CenterVertically) {
            Text(label,Modifier.weight(1f),fontSize=16.sp,color=ink)
            Text(options.firstOrNull { it.first==selected }?.second ?: emptyLabel,
                fontSize=14.sp,color=muted)
            Spacer(Modifier.width(7.dp))
            CampusAnimatedMorphIcon(CampusMorphPair.ChevronFlip,menu.targetState,muted,Modifier.size(20.dp),
                if(menu.targetState) "收起" else "展开")
        }
        CampusOverflowMenu(menu,belowTrigger=true,menuWidth=196.dp) {
            Column(Modifier.fillMaxWidth()) {
                options.forEachIndexed { index,(id,title) ->
                    val source=rememberCampusPressSource()
                    val pressed by source.collectIsPressedAsState()
                    val top=if(index==0) 6.dp else 0.dp
                    val bottom=if(index==options.lastIndex) 6.dp else 0.dp
                    val interactive=selectable && menu.targetState && menu.isIdle
                    Row(Modifier.fillMaxWidth().heightIn(min=46.dp+top+bottom)
                        .background(if(pressed && interactive) shade else Color.Transparent)
                        .clickable(enabled=interactive,role=Role.Button,interactionSource=source,indication=null) {
                            menu.targetState=false
                            if(id!=selected) onSelect(id)
                        }.padding(top=top,bottom=bottom).padding(horizontal=20.dp,vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Text(title,Modifier.weight(1f),fontSize=16.sp,color=ink)
                        if(id==selected) Icon(Icons.Default.Check,"已选中",tint=ink,modifier=Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

/** Shared single-choice control wrapped in a standalone 27dp small capsule. */
@Composable internal fun GeneralChoiceCapsule(label:String,selected:String,options:List<Pair<String,String>>,
    panel:Color,outline:Color,ink:Color,muted:Color,enabled:Boolean=true,emptyLabel:String="未选择",onSelect:(String)->Unit) {
    Box(Modifier.fillMaxWidth().settingsCapsule(panel)) {
        GeneralChoiceRow(label,selected,options,ink,muted,enabled,emptyLabel,onSelect)
    }
}
