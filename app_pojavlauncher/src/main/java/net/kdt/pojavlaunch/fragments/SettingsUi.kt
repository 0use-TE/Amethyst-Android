package net.kdt.pojavlaunch.fragments

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import net.kdt.pojavlaunch.customcontrols.gamepad.*
import net.kdt.pojavlaunch.EfficientAndroidLWJGLKeycode
import android.os.Bundle
import android.view.*
import android.widget.ExpandableListAdapter
import android.widget.TextView
import android.widget.FrameLayout
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import kotlinx.coroutines.*
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.extra.*
import net.kdt.pojavlaunch.modloaders.*
import net.kdt.pojavlaunch.modloaders.modpacks.api.CommonApi
import net.kdt.pojavlaunch.modloaders.modpacks.models.*
import net.kdt.pojavlaunch.profiles.*
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.io.File

import androidx.preference.*
import androidx.recyclerview.widget.RecyclerView
import net.kdt.pojavlaunch.prefs.CustomSeekBarPreference
import net.kdt.pojavlaunch.prefs.screens.*
import net.kdt.pojavlaunch.customcontrols.ControlLayout
import net.kdt.pojavlaunch.CustomControlsActivity
import net.kdt.pojavlaunch.ImportControlActivity

// Keep PreferenceFragmentCompat's persistence, dependency rules and validated input dialogs.
internal fun attachSettings(f: LauncherPreferenceFragment) {
    val list=f.listView
    list.visibility=View.GONE
    val root=list.parent as ViewGroup
    val screen=f.preferenceScreen
    val view=f.screen {
        var revision by remember { mutableIntStateOf(0) }
        DisposableEffect(list) {
            val observer=object:RecyclerView.AdapterDataObserver() {
                override fun onChanged() { revision++ }
                override fun onItemRangeChanged(positionStart:Int,itemCount:Int) { revision++ }
                override fun onItemRangeInserted(positionStart:Int,itemCount:Int) { revision++ }
                override fun onItemRangeRemoved(positionStart:Int,itemCount:Int) { revision++ }
            }
            var adapter:RecyclerView.Adapter<*>?=null
            val attach=Runnable {
                adapter=list.adapter
                adapter?.registerAdapterDataObserver(observer)
                revision++
            }
            list.post(attach)
            onDispose { list.removeCallbacks(attach);adapter?.unregisterAdapterDataObserver(observer) }
        }
        val prefs=remember(revision) {
            val rows=mutableListOf<Preference>()
            fun walk(group:PreferenceGroup) {
                for(i in 0 until group.preferenceCount) {
                    val p=group.getPreference(i)
                    if(!p.isVisible || p is net.kdt.pojavlaunch.prefs.BackButtonPreference) continue
                    rows.add(p)
                    if(p is PreferenceCategory) walk(p)
                }
            }
            walk(screen)
            rows
        }
        val title=when(f) {
            is LauncherPreferenceVideoFragment -> tr("视频","Video")
            is LauncherPreferenceJavaFragment -> tr("Java 与内存","Java & memory")
            is LauncherPreferenceMiscellaneousFragment -> tr("其他设置","Miscellaneous")
            is LauncherPreferenceExperimentalFragment -> tr("实验性设置","Experimental")
            is LauncherPreferenceRendererSettingsFragment -> tr("渲染器","Renderer")
            is LauncherPreferenceControlFragment -> tr("控制","Controls")
            else -> tr("设置","Settings")
        }
        ListPage(title) {
            if (f is LauncherPreferenceControlFragment)
                item { Entry(Icons.Default.Edit,tr("触控布局","Touch layout"),click={
                    f.go(TouchSettingsFragment::class.java,"TOUCH_SETTINGS")
                }) }
            items(prefs) { p ->
                key(p,revision) { PreferenceRow(p) {revision++} }
            }
        }
    }
    root.addView(view,ViewGroup.LayoutParams(-1,-1))
}

@Composable private fun PreferenceRow(p:Preference, changed:()->Unit) {
    val title=p.title?.toString().orEmpty()
    val summary=p.summary?.toString().orEmpty()
    if(p is PreferenceCategory) {
        if(title.isNotEmpty()) Text(title,Modifier.padding(top=10.dp),color=palette.primary,fontWeight=FontWeight.Bold)
        return
    }
    if (p is SeekBarPreference && p.key=="resolutionRatio") {
        val dm=LocalContext.current.resources.displayMetrics
        var ratio by remember { mutableIntStateOf(p.value) }
        Surface(shape=shape,color=palette.surface,modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                ResolutionPicker(ratio,maxOf(dm.widthPixels,dm.heightPixels),minOf(dm.widthPixels,dm.heightPixels)) {
                    if(p.callChangeListener(it)) { ratio=it; p.value=it }
                }
            }
        }
        return
    }
    val enabled=p.isEnabled && p.isSelectable
    var options by remember { mutableStateOf(false) }
    val click={
        if(p is ListPreference || p is EditTextPreference) options=true
        else {p.performClick();changed()}
    }
    Surface(shape=shape,color=palette.surface,modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.clickable(enabled=enabled && p !is SeekBarPreference,onClick=click).padding(16.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(title,color=palette.onSurface.copy(alpha=if(p.isEnabled)1f else .45f),fontWeight=FontWeight.Medium)
                    if(summary.isNotEmpty()) Text(summary,style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
                    else if(p is ListPreference) Text(p.entry?.toString().orEmpty(),color=palette.primary)
                }
                if(p is TwoStatePreference) Switch(p.isChecked,null,enabled=enabled)
                else if(p !is SeekBarPreference && enabled) Icon(Icons.Default.KeyboardArrowRight,null)
            }
            if(p is SeekBarPreference && p.max>p.min) {
                val step=p.seekBarIncrement.coerceAtLeast(1)
                var value by remember { mutableIntStateOf(p.value) }
                Text(value.toString()+((p as? CustomSeekBarPreference)?.suffix ?: ""),color=palette.primary)
                Slider(value.toFloat(),{ value=((it.toInt()+step/2)/step*step).coerceIn(p.min,p.max) },
                    enabled=p.isEnabled,valueRange=p.min.toFloat()..p.max.toFloat(),onValueChangeFinished={
                        if(p.callChangeListener(value)) p.value=value
                        changed()
                    })
            }
        }
    }
    if(options && p is EditTextPreference) {
        var value by remember { mutableStateOf(p.text.orEmpty()) }
        val numeric=p.key=="mg_renderer_setting_glsl_cache_size"
        val valid=!numeric || (value.toIntOrNull() ?: -1)>=0
        AlertDialog(onDismissRequest={options=false},title={Text(title)},text={
            OutlinedTextField(value,{value=it},singleLine=true,isError=!valid,shape=shape,
                keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType=if(numeric) androidx.compose.ui.text.input.KeyboardType.Number else androidx.compose.ui.text.input.KeyboardType.Text))
        },confirmButton={Button(enabled=valid,onClick={
            if(p.callChangeListener(value)) p.text=value
            options=false
            changed()
        }) {Text(tr("保存","Save"))}},dismissButton={TextButton(onClick={options=false}) {Text(tr("取消","Cancel"))}})
    }
    if(options && p is ListPreference) AlertDialog(onDismissRequest={options=false},title={Text(title)},
        text={LazyColumn(Modifier.heightIn(max=360.dp)) {
            items(p.entries.size) { i ->
                TextButton(onClick={
                    val value=p.entryValues[i].toString()
                    if(p.callChangeListener(value))p.value=value
                    options=false;changed()
                }) {
                    Text(p.entries[i].toString(),Modifier.weight(1f))
                    if(p.value==p.entryValues[i].toString()) Icon(Icons.Default.Check,null)
                }
            }
        }},confirmButton={TextButton(onClick={options=false}) {Text(tr("取消","Cancel"))}})
}

object ControlUi {
    @JvmStatic fun gamepad(f:GamepadMapperFragment)=f.screen {
        var selected by remember { mutableIntStateOf(0) }
        Box(Modifier.fillMaxSize().background(palette.background),contentAlignment=Alignment.TopCenter) {
            Column(Modifier.widthIn(max=780.dp).fillMaxSize().padding(16.dp)) {
                Text(tr("手柄映射","Gamepad mapping"),style=MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    listOf(R.string.customctrl_visibility_in_menus,R.string.customctrl_visibility_ingame).forEachIndexed { i,res ->
                        FilterChip(selected==i,{selected=i;f.mode(i)},{Text(f.getString(res))})
                    }
                }
                Surface(Modifier.fillMaxWidth().weight(1f),shape=shape,color=palette.surface) {
                    AndroidView(factory={context->RecyclerView(context).also { f.bindController(it);f.mode(selected) }},
                        modifier=Modifier.fillMaxSize())
                }
            }
        }
    }

    @JvmStatic fun controls(host:CustomControlsActivity,canvas:ControlLayout)=ComposeView(host).apply {
        setContent { Theme {
            var menu by remember { mutableStateOf(false) }
            var bounds by remember { mutableStateOf(IntSize.Zero) }
            var size by remember { mutableStateOf(IntSize.Zero) }
            var offset by remember { mutableStateOf(IntOffset.Zero) }
            Box(Modifier.fillMaxSize().background(palette.background).onSizeChanged {bounds=it;offset=IntOffset.Zero}) {
                AndroidView(factory={canvas},modifier=Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.TopCenter).offset {offset}.onSizeChanged {size=it}
                    .pointerInput(bounds,size) {
                        detectDragGestures { event,delta ->
                            event.consume()
                            val limit=((bounds.width-size.width)/2).coerceAtLeast(0)
                            offset=IntOffset((offset.x+delta.x).toInt().coerceIn(-limit,limit),
                                (offset.y+delta.y).toInt().coerceIn(0,(bounds.height-size.height).coerceAtLeast(0)))
                        }
                    }) {
                    FilledTonalButton(onClick={menu=true}) {Icon(Icons.Default.Menu,null);Text(tr("按键布局","Controls"))}
                    DropdownMenu(menu,{menu=false}) {
                        host.resources.getStringArray(R.array.menu_customcontrol_customactivity).forEachIndexed { i,t ->
                            DropdownMenuItem(text={Text(t)},onClick={menu=false;host.action(i)})
                        }
                    }
                }
            }
        } }
    }
}

class ControlImportUi {
    var name by mutableStateOf("")
    fun content(host:ImportControlActivity)=ComposeView(host).apply {
        setContent { Theme {
            ListPage(tr("导入按键布局","Import controls"),{
                OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),label={Text(tr("名称","Name"))},singleLine=true,shape=shape)
                Button(onClick={host.startImport(this@apply)},enabled=name.isNotBlank() && name==File(name).name) {Text(tr("导入","Import"))}
            }){}
        } }
    }
}

class PadRow(private val view:ComposeView) {
    var pressed by mutableStateOf(false)
    fun bind(icon:Int,label:Int,button:GamepadEmulatedButton,adapter:android.widget.ArrayAdapter<String>,special:Int) {
        view.setContent { Theme {
            key(button,label) {
                var expanded by remember {mutableStateOf(false)}
                var changed by remember {mutableIntStateOf(0)}
                val choices=remember {List(adapter.count) {adapter.getItem(it).orEmpty()}}
                val keys=remember(changed) {
                    button.keycodes.map { code ->
                        val index=if(code<0) code.toInt() else EfficientAndroidLWJGLKeycode.getIndexByValue(code.toInt())
                        choices.getOrElse(index+special) { "?" }
                    }
                }
                fun save() {
                    try {GamepadMapStore.save()} catch(e:Exception) {Tools.showError(view.context,e)}
                    changed++
                }
                Column(Modifier.fillMaxWidth().background(if(pressed) palette.secondaryContainer else palette.surface)) {
                    Row(Modifier.fillMaxWidth().clickable {expanded=!expanded}.padding(14.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        AndroidView(factory={android.widget.ImageView(it)},modifier=Modifier.size(34.dp),update={it.setImageResource(icon)})
                        Column(Modifier.weight(1f)) {
                            Text(view.context.getString(label),fontWeight=FontWeight.Medium)
                            Text(keys.filter {it!=choices.first()}.joinToString(" + ").ifEmpty {choices.first()},color=palette.primary)
                        }
                        Icon(if(expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,null)
                    }
                    if(expanded) {
                        keys.forEachIndexed { pos,key ->
                            OptionList(tr("按键 ","Key ")+(pos+1),choices,key) { selected ->
                                val value=choices.indexOf(selected)-special
                                button.keycodes[pos]=if(value<=0)value.toShort() else EfficientAndroidLWJGLKeycode.getValueByIndex(value)
                                save()
                            }
                        }
                        if(button is GamepadButton) Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text(tr("切换模式","Toggle"),Modifier.weight(1f))
                            Switch(button.isToggleable,{button.isToggleable=it;save()})
                        }
                    }
                    HorizontalDivider(color=palette.background)
                }
            }
        } }
    }
}
