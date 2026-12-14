package net.kdt.pojavlaunch.fragments

import android.content.Intent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.io.File
import android.widget.Toast
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import net.kdt.pojavlaunch.fragments.TouchInput.Source
import net.kdt.pojavlaunch.fragments.TouchInput.Style
import net.kdt.pojavlaunch.fragments.TouchInput.Status
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import net.kdt.pojavlaunch.CustomControlsActivity
import net.kdt.pojavlaunch.MainActivity
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.prefs.LauncherPreferences.*
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles
import kotlin.math.roundToInt

class TouchSettingsFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) = screen {
        val ctx = requireContext()
        val id = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, "").orEmpty()
        val profile = LauncherProfiles.mainProfileJson?.profiles?.get(id)
        var instance by remember { mutableStateOf(false) }
        var settings by remember { mutableStateOf(TouchPresets.global(ctx)) }
        var scoped by remember { mutableStateOf(TouchPresets.hasOverride(ctx, id)) }
        fun change(next: TouchPresets.Settings) {
            settings = next
            TouchPresets.save(ctx, if (instance) id else null, next)
            if (instance) scoped = true
        }
        ListPage(tr("触控","Touch controls"), {
            if (profile != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!instance, { instance = false; settings = TouchPresets.global(ctx) },
                        { Text(tr("全局","Global")) })
                    FilterChip(instance, { instance = true; settings = TouchPresets.resolved(ctx,id,profile) },
                        { Text(tr("当前实例","Current profile")) })
                }
                if (instance && scoped) TextButton(onClick = {
                    TouchPresets.inherit(ctx,id)
                    scoped = false
                    settings = TouchPresets.resolved(ctx,id,profile)
                }) { Text(tr("恢复继承","Reset override")) }
            }
            TouchSupport(profile?.lastVersionId)
            ModePicker(settings, ::change)
            if (settings.mode != TouchPresets.CUSTOM) {
                TouchPreview(settings)
                TouchSlider(tr("按键大小","Button size"), settings.size, 75..125) { change(settings.copy(size=it)) }
                TouchSlider(tr("不透明度","Opacity"), settings.opacity, 30..100) { change(settings.copy(opacity=it)) }
                TouchSlider(tr("距侧边","Side margin"), settings.inset, 4..40, " dp") { change(settings.copy(inset=it)) }
                TouchSlider(tr("距底边","Bottom margin"), settings.lift, 6..80, " dp") { change(settings.copy(lift=it)) }
            }
            TouchSlider(tr("视角灵敏度","Look sensitivity"), settings.sensitivity, 50..175) {
                change(settings.copy(sensitivity=it))
            }
            Text(tr("自动跳跃 · Java 1.10+","Auto-jump · Java 1.10+"))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to tr("自动","Auto"), true to tr("开","On"), false to tr("关","Off")).forEach { (v, label) ->
                    FilterChip(settings.autoJump == v, { change(settings.copy(autoJump = v)) }, { Text(label) })
                }
            }
            Entry(Icons.Default.Edit,tr("编辑按键","Edit controls"),click={
                startActivity(Intent(ctx,CustomControlsActivity::class.java)
                    .putExtra("touch_editor_scope", if(instance) id else ""))
            })
        }) {}
    }
}

@Composable private fun ModePicker(settings: TouchPresets.Settings, change: (TouchPresets.Settings) -> Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf(Triple(TouchPresets.DPAD,"up",tr("方向键","D-pad")),
            Triple(TouchPresets.JOYSTICK,"stick",tr("摇杆","Joystick")),
            Triple(TouchPresets.CUSTOM,"settings",tr("自定义","Custom"))).forEach { (id,icon,name) ->
            val active = settings.mode == id
            Surface(onClick={change(settings.copy(mode=id))},modifier=Modifier.weight(1f),shape=shape,
                color=if(active) palette.primaryContainer else palette.surfaceVariant) {
                Column(Modifier.padding(vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Icon(painterResource(TouchPresets.drawable(icon)),null, Modifier.size(22.dp))
                    Text(name,style=MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (settings.mode == TouchPresets.CUSTOM) return
    ChoiceRow(tr("输入模式","Input mode"), settings.source, listOf(
        Source.AUTO to tr("自动","Auto"), Source.BUILTIN to tr("内置","Built-in"),
        Source.CONTROLLER to "TouchController"
    )) { change(settings.copy(source=it)) }
    if (settings.source == Source.AUTO)
        ToggleRow(tr("自动安装 TouchController","Auto-install TouchController"),settings.autoInstall) {
            change(settings.copy(autoInstall=it))
        }
    if (settings.source != Source.BUILTIN) {
        ChoiceRow(tr("模组交互","Mod interaction"),settings.style,listOf(
            Style.DEFAULT to tr("默认","Default"),Style.TAP to tr("点触","Tap"),
            Style.AIM to tr("准星","Crosshair"),Style.BUTTONS to tr("独立按键","Buttons")
        )) { change(settings.copy(style=it)) }
    }
}

@Composable private fun <T> ChoiceRow(name:String,value:T,choices:List<Pair<T,String>>,set:(T)->Unit) {
    Text(name,style=MaterialTheme.typography.labelLarge,color=palette.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        choices.forEach { (key,label) -> FilterChip(value==key,{set(key)},{Text(label)}) }
    }
}

@Composable internal fun TouchSupport(version:String?) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val info = versionInfo(version)
    if (info == null) {
        Text(tr("选择版本后查看 TouchController 支持情况","Select a version to check TouchController support"),
            style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
        return
    }
    val supported = remember(info) { TouchInstaller.supported(ctx,info) }
    val label = when(supported) {
        true -> tr("支持自动安装","Auto-install supported")
        false -> tr("不支持自动安装","Auto-install unavailable")
        null -> tr("支持情况未知","Support unknown")
    }
    val color = if (supported == true) palette.primary else palette.onSurfaceVariant
    Row(Modifier.fillMaxWidth().background(color.copy(alpha=.08f),shape).padding(10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text("TouchController",style=MaterialTheme.typography.labelLarge)
            Text(versionLabel(version)+" · "+info.loaderBadge(),style=MaterialTheme.typography.bodySmall,
                color=palette.onSurfaceVariant)
        }
        Text(label,style=MaterialTheme.typography.labelLarge,color=color)
    }
}

@Composable private fun InputStatus(status:Status) {
    val (color,text) = when(status) {
        Status.CONNECTED -> Color(0xff21ad77) to tr("TouchController 已启用","TouchController active")
        Status.WAITING -> Color(0xffed982b) to tr("TouchController 未连接 · 使用内置触控","TouchController offline · Built-in controls")
        Status.BUILTIN -> Color(0xff478fe8) to tr("内置触控","Built-in controls")
    }
    Row(Modifier.fillMaxWidth().background(color.copy(alpha=.12f),shape).padding(10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(9.dp).background(color,CircleShape))
        Text(text,style=MaterialTheme.typography.labelLarge)
    }
}

@Composable private fun ToggleRow(name:String, checked:Boolean, set:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        Text(name,Modifier.weight(1f))
        Switch(checked,set)
    }
}

@Composable internal fun ResolutionPicker(value:Int, width:Int, height:Int, change:(Int)->Unit) {
    val w=Tools.getDisplayFriendlyRes(width,value/100f)
    val h=Tools.getDisplayFriendlyRes(height,value/100f)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(tr("分辨率","Resolution"))
        Text("$w × $h  ·  $value%",color=palette.primary)
    }
    Slider(value.toFloat(),{change((it/5).roundToInt()*5)},valueRange=25f..100f,steps=14)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf(50,65,75,85,100).forEach { pct ->
            FilterChip(value==pct,{change(pct)},{Text("$pct%")})
        }
    }
}

@Composable private fun TouchSlider(title:String, value:Int, range:IntRange, unit:String="%", set:(Int)->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(title)
        Text(value.toString()+unit,color=palette.onSurfaceVariant)
    }
    Slider(value.toFloat(),{set(it.roundToInt())},Modifier.fillMaxWidth(),
        valueRange=range.first.toFloat()..range.last.toFloat())
}

@Composable private fun TouchPreview(settings: TouchPresets.Settings) {
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val w = maxOf(config.screenWidthDp, config.screenHeightDp).toFloat()
    val h = minOf(config.screenWidthDp, config.screenHeightDp).toFloat()
    val scale = TouchSizing.scale(w, h, settings.size, settings.inset, settings.lift)
    BoxWithConstraints(Modifier.fillMaxWidth().height(188.dp).background(palette.surface,shape)) {
        val factor = minOf(maxWidth.value / (240f*scale+2*settings.inset),maxHeight.value / (150f*scale+settings.lift+12),1f)
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom=3.dp)) {
            repeat(10) { i ->
                Box(Modifier.size(13.dp).border(1.dp,palette.outline),contentAlignment=Alignment.Center) {
                    if (i==9) Icon(painterResource(TouchPresets.drawable("bag")),null,Modifier.size(11.dp))
                }
            }
        }
        Text("+",Modifier.align(Alignment.Center),color=palette.onSurfaceVariant)
        for(slot in TouchPresets.slots(settings.mode)) {
            val x = (settings.inset + slot.x*scale)*factor
            val y = (if(slot.top) 10f else settings.lift + slot.y*scale)*factor
            val anchor = when {
                slot.right && slot.top -> Alignment.TopEnd
                slot.right -> Alignment.BottomEnd
                else -> Alignment.BottomStart
            }
            val horizontal = if(slot.right) -x else x
            val vertical = if(slot.top) y else -y
            Box(Modifier.align(anchor).offset(horizontal.dp,vertical.dp).size((slot.size*scale*factor).dp)
                .background(palette.secondaryContainer.copy(alpha=settings.opacity/100f),if(slot.icon=="stick") CircleShape else androidx.compose.foundation.shape.RoundedCornerShape(2.dp)),
                contentAlignment=Alignment.Center) {
                Icon(painterResource(TouchPresets.drawable(slot.icon)),null,
                    Modifier.size((slot.size*scale*.52f*factor).dp),tint=palette.onSurface)
            }
        }
    }
}

object TouchQuickSettings {
    private var reloadJob: Job? = null

    @JvmStatic fun reload(host:MainActivity, id:String, profile:MinecraftProfile, width:Int, height:Int) {
        reloadJob?.cancel()
        reloadJob = host.lifecycleScope.launch {
            val zh = host.resources.configuration.locale.language == "zh"
            val result = withContext(Dispatchers.IO) {
                if (!TouchPresets.configureTouchController(host,id,profile,width,height)) return@withContext 0
                val folder = File(Tools.DIR_DATA,"MioLibPatcher")
                val token = android.os.SystemClock.elapsedRealtimeNanos().toString()+":"+TouchPresets.resolved(host,id,profile).mode
                try {
                    val tmp = File.createTempFile("touch",".tmp",folder)
                    try {
                        tmp.writeText(token)
                        if (!tmp.renameTo(File(folder,"touch.request"))) return@withContext 1
                    } finally { tmp.delete() }
                    val response = File(folder,"touch.response")
                    repeat(30) {
                        delay(100)
                        if (response.isFile && response.readText()==token) return@withContext 2
                    }
                } catch (e: java.io.IOException) {
                    android.util.Log.w("TouchController","Live reload failed",e)
                }
                1
            }
            if (result != 2) Toast.makeText(host, when {
                result==0 && zh -> "未覆盖模组配置，请在 TouchController 内切换"
                result==0 -> "Change the layout in TouchController settings"
                zh -> "未确认布局切换，请重启游戏"
                else -> "Layout change unconfirmed. Restart the game."
            },Toast.LENGTH_LONG).show()
        }
    }

    @JvmStatic fun open(host: MainActivity, profileId: String, state: TouchPresets.Settings, video:Boolean) = modal(host) { dialog ->
        var current by remember { mutableStateOf(state) }
        var tab by remember { mutableIntStateOf(if(video) 1 else 0) }
        var resolution by remember { mutableIntStateOf((PREF_SCALE_FACTOR*100).roundToInt()) }
        var speed by remember { mutableIntStateOf((PREF_MOUSESPEED*100).roundToInt()) }
        var sensitivity by remember { mutableIntStateOf((PREF_GYRO_SENSITIVITY*100).roundToInt()) }
        var delay by remember { mutableIntStateOf(PREF_LONGPRESS_TRIGGER) }
        var gyro by remember { mutableStateOf(PREF_ENABLE_GYRO) }
        var invertX by remember { mutableStateOf(PREF_GYRO_INVERT_X) }
        var invertY by remember { mutableStateOf(PREF_GYRO_INVERT_Y) }
        var gestures by remember { mutableStateOf(!PREF_DISABLE_GESTURES) }
        var grab by remember { mutableStateOf(PREF_MOUSE_GRAB_FORCE) }
        var pan by remember { mutableStateOf(PREF_KEYBOARD_PANNING) }
        val status by TouchInput.status.collectAsState()
        val mod = status == Status.CONNECTED
        Column(Modifier.fillMaxSize().padding(horizontal=16.dp,vertical=6.dp)) {
            TabRow(tab) {
                listOf(tr("按键","Controls"),tr("画面","Video"),tr("输入","Input")).forEachIndexed { index,label ->
                    Tab(tab==index,{tab=index},text={Text(label)})
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical=10.dp),
                verticalArrangement=Arrangement.spacedBy(6.dp)) {
                when(tab) {
                    0 -> {
                        InputStatus(status)
                        TouchSupport(host.intent.getStringExtra(MainActivity.INTENT_MINECRAFT_VERSION)
                            ?: LauncherProfiles.mainProfileJson?.profiles?.get(profileId)?.lastVersionId)
                        ModePicker(current) { current=it }
                        if (state.source != current.source || state.autoInstall != current.autoInstall ||
                            (state.mode != current.mode && TouchPresets.CUSTOM in listOf(state.mode,current.mode)))
                            Text(tr("重启游戏后切换模组设置","Restart the game to apply mod changes"),color=palette.primary)
                        if(current.mode!=TouchPresets.CUSTOM) {
                            TouchSlider(tr("按键大小","Button size"),current.size,75..125) {current=current.copy(size=it)}
                            TouchSlider(tr("不透明度","Opacity"),current.opacity,30..100) {current=current.copy(opacity=it)}
                            if (!mod) {
                                TouchSlider(tr("距侧边","Side margin"),current.inset,4..40," dp") {current=current.copy(inset=it)}
                                TouchSlider(tr("距底边","Bottom margin"),current.lift,6..80," dp") {current=current.copy(lift=it)}
                            }
                        }
                    }
                    1 -> ResolutionPicker(resolution,host.window.decorView.width,host.window.decorView.height) { resolution=it }
                    2 -> {
                        TouchSlider(tr("视角灵敏度","Look sensitivity"),current.sensitivity,50..175) {current=current.copy(sensitivity=it)}
                        TouchSlider(tr("鼠标速度","Mouse speed"),speed,25..300) {speed=it}
                        ToggleRow(tr("捕获鼠标","Grab mouse"),grab) {grab=it}
                        ToggleRow(tr("键盘平移","Keyboard panning"),pan) {pan=it}
                        ToggleRow(tr("手势","Gestures"),gestures) {gestures=it}
                        if(gestures) TouchSlider(tr("长按","Long press"),delay,100..1000," ms") {delay=it}
                        if(Tools.deviceSupportsGyro(host)) {
                            ToggleRow(tr("陀螺仪","Gyroscope"),gyro) {gyro=it}
                            if(gyro) {
                                TouchSlider(tr("灵敏度","Sensitivity"),sensitivity,25..300) {sensitivity=it}
                                ToggleRow(tr("反转 X","Invert X"),invertX) {invertX=it}
                                ToggleRow(tr("反转 Y","Invert Y"),invertY) {invertY=it}
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                FilledTonalIconButton(onClick={dialog.dismiss();host.onClickedMenu()}) {
                    Icon(Icons.Default.Menu,tr("更多设置","More settings"))
                }
                FilledTonalIconButton(onClick={
                    dialog.dismiss()
                    host.window.decorView.postDelayed({
                        org.lwjgl.glfw.CallbackBridge.sendKeyPress(net.kdt.pojavlaunch.LwjglGlfwKeycode.GLFW_KEY_T.toInt())
                    }, 120)
                }, enabled = org.lwjgl.glfw.CallbackBridge.isGrabbing()) {
                    Icon(Icons.Default.Email,tr("聊天","Chat"))
                }
                FilledTonalIconButton(onClick={
                    dialog.dismiss()
                    host.window.decorView.postDelayed({MainActivity.switchKeyboardState()},120)
                }) {
                    Icon(painterResource(net.kdt.pojavlaunch.R.drawable.touch_keyboard),tr("键盘","Keyboard"))
                }
                FilledTonalIconButton(onClick={dialog.dismiss()}) {
                    Icon(Icons.Default.Close,tr("取消","Cancel"))
                }
                FilledIconButton(onClick={
                    if(current!=state) TouchPresets.save(host,profileId.ifBlank { null },current)
                    val resize = PREF_SCALE_FACTOR != resolution/100f
                    val gyroChanged = gyro != PREF_ENABLE_GYRO
                    PREF_SCALE_FACTOR=resolution/100f
                    PREF_MOUSESPEED=speed/100f
                    PREF_ENABLE_GYRO=gyro
                    PREF_GYRO_SENSITIVITY=sensitivity/100f
                    PREF_GYRO_INVERT_X=invertX
                    PREF_GYRO_INVERT_Y=invertY
                    PREF_LONGPRESS_TRIGGER=delay
                    PREF_DISABLE_GESTURES=!gestures
                    PREF_MOUSE_GRAB_FORCE=grab
                    PREF_KEYBOARD_PANNING=pan
                    DEFAULT_PREF.edit().putInt("resolutionRatio",resolution).putInt("mousespeed",speed)
                        .putBoolean("enableGyro",gyro).putInt("gyroSensitivity",sensitivity)
                        .putBoolean("gyroInvertX",invertX).putBoolean("gyroInvertY",invertY)
                        .putInt("timeLongPressTrigger",delay).putBoolean("disableGestures",!gestures)
                        .putBoolean("always_grab_mouse",grab).putBoolean("keyboardPanning",pan).apply()
                    dialog.dismiss()
                    host.applyGameSettings(resize,gyroChanged,
                        current.mode!=TouchPresets.CUSTOM && current.source!=Source.BUILTIN &&
                            (current.mode!=state.mode || current.style!=state.style ||
                                current.size!=state.size || current.opacity!=state.opacity))
                }) {
                    Icon(Icons.Default.Check,tr("应用","Apply"))
                }
            }
        }
    }
}
