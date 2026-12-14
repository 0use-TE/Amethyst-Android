package net.kdt.pojavlaunch.fragments

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile

class ProfileUi {
    var version by mutableStateOf("")
    var cropped by mutableStateOf<Bitmap?>(null)

    fun create(f: ProfileEditorFragment, profile: MinecraftProfile, icon: Drawable): android.view.View {
        version = profile.lastVersionId.orEmpty()
        val renderers = Tools.getCompatibleRenderers(f.requireContext())
        val runtimes = MultiRTUtils.getInstalledRuntimes().filter { it.name != "<Default>" && it.versionString != null }
        val prefix = Tools.LAUNCHERPROFILES_RTPREFIX
        return f.screen {
            val default = tr("全局默认", "Global default")
            var confirm by remember { mutableStateOf(false) }
            var name by remember { mutableStateOf(profile.name.orEmpty()) }
            var args by remember { mutableStateOf(profile.javaArgs.orEmpty()) }
            var angle by remember { mutableStateOf(profile.useANGLE) }
            var java by remember { mutableIntStateOf(runtimes.indexOfFirst { prefix + it.name == profile.javaDir } + 1) }
            var renderer by remember { mutableIntStateOf(renderers.rendererIds.indexOf(profile.pojavRendererName) + 1) }
            val game: @Composable () -> Unit = {
                Panel(tr("游戏", "Game")) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val change = tr("更换图标", "Change icon")
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(palette.secondaryContainer)
                            .clickable(onClickLabel = change) { f.chooseIcon() }, contentAlignment = Alignment.Center) {
                            AndroidView(factory = { ImageView(it) }, modifier = Modifier.size(36.dp), update = { image ->
                                val bitmap = cropped
                                if (bitmap == null) image.setImageDrawable(icon) else image.setImageBitmap(bitmap)
                            })
                            Icon(Icons.Default.Edit, change, Modifier.align(Alignment.BottomEnd).size(16.dp), tint = palette.primary)
                        }
                        Field(tr("配置名称", "Profile name"), name) { name = it; profile.name = it }
                    }
                    Choice(tr("游戏版本", "Game version"), versionLabel(version)) { f.chooseVersion() }
                    val loader = listOf("NeoForge", "Forge", "Fabric", "Quilt", "OptiFine").firstOrNull {
                        version.contains(it, ignoreCase = true)
                    } ?: if (version.matches(Regex("[0-9.]+")) || version.startsWith("latest-"))
                        tr("原版", "Vanilla") else tr("未识别", "Unknown")
                    Row(Modifier.fillMaxWidth().background(palette.secondaryContainer, RoundedCornerShape(14.dp))
                        .clickable { f.go(ProfileTypeSelectFragment::class.java, ProfileTypeSelectFragment.TAG) }
                        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("模组加载器", "Mod loader"), style = MaterialTheme.typography.labelMedium)
                            Text(loader, fontWeight = FontWeight.Bold)
                        }
                        Text(tr("新建模组版本", "New modded profile"), color = palette.primary)
                        Icon(Icons.Default.KeyboardArrowRight, null, tint = palette.primary)
                    }
                    Choice(tr("游戏目录", "Game directory"), profile.gameDir.orEmpty().ifBlank { ".minecraft" }) { f.chooseDirectory() }
                    Choice(tr("按键布局", "Controls"), profile.controlFile.orEmpty().ifBlank { default }) { f.chooseControls() }
                }
            }
            val runtime: @Composable () -> Unit = {
                Panel(tr("运行设置", "Runtime")) {
                    Picker(tr("Java 运行环境", "Java runtime"), listOf(default) + runtimes.map { it.name + " · " + it.versionString }, java) {
                        java = it
                        profile.javaDir = runtimes.getOrNull(it - 1)?.let { rt -> prefix + rt.name }
                    }
                    Picker(tr("渲染器", "Renderer"), listOf(default) + renderers.rendererDisplayNames.toList(), renderer) {
                        renderer = it
                        profile.pojavRendererName = renderers.rendererIds.getOrNull(it - 1)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("使用 ANGLE", "Use ANGLE"), Modifier.weight(1f))
                        Switch(angle, { angle = it; profile.useANGLE = it })
                    }
                    Field(tr("JVM 参数", "JVM arguments"), args, default) { args = it; profile.javaArgs = it }
                }
            }
            Box(Modifier.fillMaxSize().background(palette.background).imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 980.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (f.arguments == null) tr("编辑配置", "Edit profile") else tr("新建配置", "New profile"),
                            Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (f.arguments == null && LauncherProfiles.mainProfileJson.profiles.size > 1)
                            IconButton(onClick = { confirm = true }) {
                                Icon(Icons.Default.Delete, tr("删除配置", "Delete profile"), tint = palette.error)
                            }
                        Button(onClick = { f.saveProfile() }) { Text(tr("保存", "Save")) }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                        val scroll = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)
                        if (maxWidth >= 720.dp) Row(scroll, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Box(Modifier.weight(1f)) { game() }
                            Box(Modifier.weight(1f)) { runtime() }
                        } else Column(scroll, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            game()
                            runtime()
                        }
                    }
                }
            }
            if (confirm) AlertDialog(onDismissRequest = { confirm = false },
                title = { Text(tr("删除此配置？", "Delete this profile?")) },
                confirmButton = { TextButton(onClick = { confirm = false; f.deleteProfile() }) { Text(tr("删除", "Delete"), color = palette.error) } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("取消", "Cancel")) } })
        }
    }
}

@Composable private fun Panel(title: String, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(palette.surface, shape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.primary)
        body()
    }
}

@Composable private fun Field(title: String, value: String, hint: String = "", change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = hint.isEmpty(), maxLines = if (hint.isEmpty()) 1 else 5,
        label = { Text(title) }, placeholder = { Text(hint) }, shape = RoundedCornerShape(12.dp))
}

@Composable private fun Choice(title: String, value: String, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = click).heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Text(value, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.KeyboardArrowRight, null, tint = palette.onSurfaceVariant)
    }
}

@Composable private fun Picker(title: String, options: List<String>, selected: Int, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Choice(title, options[selected]) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { index, text ->
                DropdownMenuItem(text = { Text(text) }, onClick = { open = false; pick(index) })
            }
        }
    }
}
