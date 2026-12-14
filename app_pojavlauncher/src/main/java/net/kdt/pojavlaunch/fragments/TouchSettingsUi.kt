package net.kdt.pojavlaunch.fragments

import android.content.Intent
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import net.kdt.pojavlaunch.CustomControlsActivity
import net.kdt.pojavlaunch.MainActivity
import net.kdt.pojavlaunch.prefs.LauncherPreferences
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
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf(TouchPresets.JOYSTICK to tr("摇杆","Joystick"), TouchPresets.DPAD to tr("方向键","D-pad"),
            TouchPresets.CUSTOM to tr("自定义","Custom")).forEach { (id,name) ->
            FilterChip(settings.mode == id, { change(settings.copy(mode=id)) }, { Text(name) })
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
                .background(palette.secondaryContainer.copy(alpha=settings.opacity/100f),CircleShape),
                contentAlignment=Alignment.Center) {
                Icon(painterResource(TouchPresets.drawable(slot.icon)),null,
                    Modifier.size((slot.size*scale*.52f*factor).dp),tint=palette.onSurface)
            }
        }
    }
}

object TouchQuickSettings {
    @JvmStatic fun open(host: MainActivity, profileId: String, state: TouchPresets.Settings) = modal(host) { dialog ->
        var current by remember { mutableStateOf(state) }
        ListPage(tr("触控","Touch controls"),{
            ModePicker(current) { current=it }
            if(current.mode!=TouchPresets.CUSTOM)
                TouchSlider(tr("不透明度","Opacity"),current.opacity,30..100) {current=current.copy(opacity=it)}
            TouchSlider(tr("视角灵敏度","Look sensitivity"),current.sensitivity,50..175) {
                current=current.copy(sensitivity=it)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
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
                    TouchPresets.save(host,profileId.ifBlank { null },current)
                    dialog.dismiss()
                    host.refreshTouchLayout()
                }) {
                    Icon(Icons.Default.Check,tr("应用","Apply"))
                }
            }
        }) {}
    }
}
