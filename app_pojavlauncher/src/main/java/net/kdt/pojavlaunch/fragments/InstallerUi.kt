package net.kdt.pojavlaunch.fragments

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
import androidx.compose.runtime.saveable.rememberSaveable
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

@Composable internal fun ListPage(title:String, header:@Composable ColumnScope.()->Unit={}, rows:LazyListScope.()->Unit) {
    Box(Modifier.fillMaxSize().background(palette.background).imePadding(),contentAlignment=Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max=780.dp).fillMaxSize(),contentPadding=PaddingValues(16.dp),
            verticalArrangement=Arrangement.spacedBy(9.dp)) {
            item {
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                    header()
                }
            }
            rows()
        }
    }
}

@Composable private fun VersionRows(title:String,adapter:ExpandableListAdapter,disabled:Boolean=false,choose:(Int,Int)->Unit) {
    val ctx=LocalContext.current
    val parent=remember(ctx) { FrameLayout(ctx) }
    val groups=remember(adapter) { List(adapter.groupCount) {
        (adapter.getGroupView(it,false,null,parent) as TextView).text.toString()
    } }
    var expanded by remember(adapter) { mutableIntStateOf(-1) }
    var query by remember { mutableStateOf("") }
    ListPage(title,{
        OutlinedTextField(query,{query=it;expanded=-1},Modifier.fillMaxWidth(),shape=shape,singleLine=true,
            label={Text(tr("搜索版本","Search versions"))})
        if(disabled) LinearProgressIndicator(Modifier.fillMaxWidth())
    }) {
        groups.forEachIndexed { i,name ->
            val all=(0 until adapter.getChildrenCount(i))
            val shown=if(query.isBlank() || name.contains(query,true)) all.toList()
                else all.filter { adapter.getChild(i,it).toString().contains(query,true) }
            if(shown.isNotEmpty()) {
                val open=if(query.isBlank()) expanded==i else expanded!=i
                item {
                    Entry(if(open) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                        name,click={expanded=if(expanded==i) -1 else i},action={Text(shown.size.toString(),Modifier.padding(10.dp))})
                }
                if(open) items(shown) { j ->
                    val text=remember(adapter,i,j) { (adapter.getChildView(i,j,false,null,parent) as TextView).text.toString() }
                    TextButton(onClick={choose(i,j)},enabled=!disabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                        val info = if (adapter is VersionListAdapter) versionInfo(text) else null
                        Text(info?.minecraft ?: text, Modifier.weight(1f).padding(start = 18.dp))
                        info?.loader?.let { VersionBadge(it) }
                        Icon(Icons.Default.KeyboardArrowRight,null)
                    }
                }
            }
        }
    }
}

class InstallerUi {
    var adapter by mutableStateOf<ExpandableListAdapter?>(null)
    var failed by mutableStateOf(false)
    var downloading by mutableStateOf(false)
    fun versions(f:ModVersionListFragment<*>) = f.screen {
        val title=androidx.compose.ui.res.stringResource(f.titleText)
        val data=adapter
        if(data==null) ListPage(title,{
            if(failed) Button(onClick={failed=false;Thread(f).start()}) {Text(tr("重试","Retry"))}
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }) {} else if (f is NeoForgeInstallFragment) {
            NeoForgePicker(data, downloading) { version -> f.install(version) }
        } else VersionRows(title,data,downloading) { i,j -> f.install(data.getChild(i,j)) }
    }

    fun fabric(f:FabriclikeInstallFragment,api:FabriclikeUtils) = f.screen {
        var games by remember { mutableStateOf(emptyList<FabricVersion>()) }
        var versions by remember { mutableStateOf(emptyList<FabricVersion>()) }
        var game by remember { mutableStateOf("") }
        var version by remember { mutableStateOf("") }
        var stable by remember { mutableStateOf(true) }
        var retry by remember { mutableIntStateOf(0) }
        var waiting by remember { mutableStateOf(false) }
        LaunchedEffect(retry,stable) {
            waiting=true;failed=false;game="";version=""
            try {
                val raw=withContext(Dispatchers.IO) { api.downloadGameVersions() }
                games=raw.orEmpty().filter { !stable || it.stable }
                game=games.firstOrNull()?.version.orEmpty()
                failed=game.isEmpty()
            } catch(e:Exception) { if(e is CancellationException) throw e;failed=true }
            finally { waiting=false }
        }
        LaunchedEffect(game,retry) {
            versions=emptyList();version=""
            if(game.isEmpty()) return@LaunchedEffect
            waiting=true;failed=false
            try {
                val raw=withContext(Dispatchers.IO) { api.downloadLoaderVersions(game) }
                versions=raw.orEmpty().filter { !stable || it.stable }
                version=versions.firstOrNull()?.version.orEmpty()
                failed=version.isEmpty()
            } catch(e:Exception) { if(e is CancellationException) throw e;failed=true }
            finally { waiting=false }
        }
        ListPage(api.name,{
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(tr("仅稳定版","Stable only"),Modifier.weight(1f))
                Switch(stable,{stable=it},enabled=!downloading)
            }
            if(!downloading) {
                OptionList("Minecraft",games.map { it.version },game) { game=it;version="" }
                OptionList(api.name,versions.map { it.version },version) { version=it }
            }
            if(waiting || downloading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(failed) TextButton(onClick={retry++}) { Text(tr("没有匹配版本 · 重试","No match · Retry")) }
            Button(onClick={f.install(game,version)},enabled=!downloading && !waiting && version.isNotBlank(),modifier=Modifier.fillMaxWidth()) {
                Text(tr("安装","Install"))
            }
        }) {}
    }
}

@Composable private fun NeoForgePicker(
    adapter: ExpandableListAdapter, downloading: Boolean, install: (String) -> Unit
) {
    val games = remember(adapter) { List(adapter.groupCount) { adapter.getGroup(it).toString() } }
    var game by rememberSaveable { mutableStateOf("") }
    var loader by rememberSaveable { mutableStateOf("") }
    val group = games.indexOf(game)
    val loaders = remember(adapter, group) {
        if (group < 0) emptyList() else List(adapter.getChildrenCount(group)) {
            adapter.getChild(group, it).toString()
        }
    }
    ListPage("NeoForge", {
        if (downloading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (games.isEmpty()) Text(tr("没有可用版本", "No versions available"))
        if (!downloading && games.isNotEmpty()) {
            OptionList(tr("Minecraft 版本", "Minecraft version"), games, game) { game = it; loader = "" }
            if (group >= 0) {
                OptionList("NeoForge", loaders, loader, dialogTitle = "Minecraft $game · NeoForge") { loader = it }
            }
        }
        Button(onClick = { install(loader) }, enabled = !downloading && loader in loaders,
            modifier = Modifier.fillMaxWidth()) { Text(tr("安装", "Install")) }
    }) {}
}

@Composable internal fun OptionList(title:String, options:List<String>, value:String,
                                    dialogTitle:String = title, select:(String)->Unit) {
    var open by remember { mutableStateOf(false) }
    Entry(Icons.Default.List,title,value,click={if(options.isNotEmpty()) open=true})
    if(open) {
        var filter by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest={open=false},title={Text(dialogTitle)},text={
            Column {
                if(options.size>10) OutlinedTextField(filter,{filter=it},singleLine=true,label={Text(tr("搜索","Search"))})
                LazyColumn(Modifier.heightIn(max=360.dp)) {
                    items(options.filter { it.contains(filter,true) }) { option ->
                        TextButton(onClick={select(option);open=false},modifier=Modifier.fillMaxWidth()) {
                            Text(option,Modifier.weight(1f))
                            if(option==value) Icon(Icons.Default.Check,null)
                        }
                    }
                }
            }
        },confirmButton={TextButton(onClick={open=false}) {Text(tr("取消","Cancel"))}})
    }
}

object VersionPicker {
    @JvmStatic fun open(ctx:android.content.Context, adapter:VersionListAdapter, listener:VersionSelectorListener) {
        modal(ctx) { dialog ->
            VersionRows(tr("选择版本","Select version"),adapter) { i,j ->
                listener.onVersionSelected(adapter.getChild(i,j),adapter.isSnapshotSelected(i))
                dialog.dismiss()
            }
        }
    }
}

class FileSelectorFragment:Fragment() {
    companion object {
        const val TAG="FileSelectorFragment"
        const val BUNDLE_SELECT_FOLDER="select_folder"
        const val BUNDLE_SELECT_FILE="select_file"
        const val BUNDLE_SHOW_FILE="show_file"
        const val BUNDLE_SHOW_FOLDER="show_folder"
        const val BUNDLE_ROOT_PATH="root_path"
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?)=screen {
        val root=remember { File(arguments?.getString(BUNDLE_ROOT_PATH) ?: Tools.DIR_GAME_NEW).canonicalFile }
        val folders=arguments?.getBoolean(BUNDLE_SELECT_FOLDER,true) ?: true
        var dir by remember { mutableStateOf(root) }
        var create by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf(false) }
        var files by remember { mutableStateOf(emptyList<File>()) }
        LaunchedEffect(dir) {
            files=emptyList()
            val target=dir
            val showDirs=arguments?.getBoolean(BUNDLE_SHOW_FOLDER,true) ?: true
            val showFiles=arguments?.getBoolean(BUNDLE_SHOW_FILE,true) ?: true
            files=withContext(Dispatchers.IO) {
                target.listFiles().orEmpty().filter { file ->
                    (if(file.isDirectory) showDirs else showFiles) && runCatching { file.canonicalFile.parentFile==target }.getOrDefault(false)
                }.sortedWith(compareBy({!it.isDirectory},{it.name.lowercase()}))
            }
        }
        fun choose(file:File) {
            ExtraCore.setValue(ExtraConstants.FILE_SELECTOR,"."+file.path.removePrefix(root.path))
            Tools.removeCurrentFragment(requireActivity())
        }
        androidx.activity.compose.BackHandler(dir!=root) {dir=dir.parentFile!!}
        ListPage(if(folders) tr("游戏目录","Game directory") else tr("选择文件","Choose file"),{
            Text("."+dir.path.removePrefix(root.path),color=palette.onSurfaceVariant)
            Row {
                if(dir!=root) IconButton(onClick={dir=dir.parentFile!!}) {Icon(Icons.Default.KeyboardArrowUp,"上级")}
                if(folders) {
                    TextButton(onClick={create=true;error=false}) {Text(tr("新建文件夹","New folder"))}
                    Button(onClick={choose(dir)}) {Text(tr("选此目录","Select"))}
                }
            }
        }) {
            items(files) { file ->
                Entry(if(file.isDirectory) Icons.Default.List else Icons.Default.Edit,file.name,click={
                    if(file.isDirectory) dir=file else choose(file)
                })
            }
        }
        if(create) {
            var name by remember { mutableStateOf("") }
            AlertDialog(onDismissRequest={create=false},text={OutlinedTextField(name,{name=it},isError=error,singleLine=true,label={Text(tr("目录名","Name"))})},
                confirmButton={Button(onClick={
                    val child=File(dir,name.trim())
                    if(name.isNotBlank() && child.name==name.trim() && child.mkdir()) {dir=child;create=false} else error=true
                }) {Text(tr("创建","Create"))}})
        }
    }
}

