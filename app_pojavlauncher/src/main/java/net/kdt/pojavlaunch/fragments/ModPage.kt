package net.kdt.pojavlaunch.fragments

import android.graphics.BitmapFactory
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile
import java.io.*
import java.util.zip.ZipFile

private val loaders = listOf("NeoForge","Forge","Fabric","Quilt")

private fun detectVersion(id: String): Pair<String,String> {
    val json = runCatching {
        File(Tools.DIR_HOME_VERSION,"$id/$id.json").reader().use { JsonParser.parseReader(it).asJsonObject }
    }.getOrNull()
    val version = Regex("""\b1\.\d+(?:\.\d+)?\b""").find(id)?.value.orEmpty()
    val libraries = json?.array("libraries")?.joinToString { it.asJsonObject.str("name") }.orEmpty()
    val loader = loaders.firstOrNull { id.contains(it,true) } ?: when {
        libraries.contains("net.neoforged:neoforge:") -> "NeoForge"
        libraries.contains("org.quiltmc:quilt-loader:") -> "Quilt"
        libraries.contains("net.fabricmc:fabric-loader:") -> "Fabric"
        libraries.contains("net.minecraftforge:forge:") -> "Forge"
        else -> ""
    }
    return loader to (json?.str("inheritsFrom").orEmpty().ifEmpty { version })
}

@Composable private fun ModIcon(mod: LocalMod) {
    val icon by produceState<android.graphics.Bitmap?>(null,mod) {
        if (mod.logo.isNotEmpty()) value=withContext(Dispatchers.IO) {
            runCatching {
                ZipFile(mod.file).use { zip ->
                    val entry=zip.getEntry(mod.logo.trimStart('/')) ?: return@use null
                    val bytes=zip.getInputStream(entry).use { it.bounded(2*1024*1024) }
                    val opt=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opt)
                    if (opt.outWidth !in 1..4096 || opt.outHeight !in 1..4096) return@use null
                    opt.inJustDecodeBounds=false
                    opt.inSampleSize=(maxOf(opt.outWidth,opt.outHeight)/96).coerceAtLeast(1)
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opt)
                }
            }.getOrNull()
        }
    }
    if(icon==null) Icon(Icons.Default.Build,null,Modifier.size(32.dp),tint=palette.primary)
    else Image(icon!!.asImageBitmap(),null,Modifier.size(36.dp))
}

@Composable internal fun ModPage(profile: MinecraftProfile, profiles: Map<String,MinecraftProfile>,
                               gameBusy: Boolean, create: ()->Unit, pick: (String)->Unit) {
    val ctx=LocalContext.current
    val dir=remember(profile) { File(Tools.getGameDirPath(profile),"mods") }
    val scope=rememberCoroutineScope()
    var mods by remember { mutableStateOf(emptyList<LocalMod>()) }
    var detectedLoader by remember { mutableStateOf("") }
    var detectedMc by remember { mutableStateOf("") }
    var loader by remember { mutableStateOf("") }
    var mc by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    var filter by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var storeQuery by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<LocalMod?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyList<Project>()) }
    var releases by remember { mutableStateOf(emptyList<Release>()) }
    var updates by remember { mutableStateOf(emptyList<Update>()) }
    var pending by remember { mutableStateOf<Release?>(null) }
    var page by remember { mutableIntStateOf(0) }
    var provider by remember { mutableIntStateOf(0) }
    var cf by remember { mutableStateOf(ctx.getString(R.string.curseforge_api_key).trim().takeUnless { it=="DUMMY" }.orEmpty()) }
    val store=remember(loader,mc,provider,cf) { ModStore(loader,mc,if(provider==1) cf.trim() else "") }
    val enabled=remember(mods) { mods.filter { it.enabled } }
    val issues=remember(mods,detectedLoader,detectedMc) {
        val counts=ModFiles.dependencyCounts(mods)
        mods.associateWith { it.issues(counts,detectedLoader,detectedMc) }
    }
    val locked=busy || gameBusy
    suspend fun reload() {
        mods=withContext(Dispatchers.IO) { ModFiles.scan(dir,detectedMc) }
        updates=emptyList()
    }
    LaunchedEffect(dir,profile.lastVersionId) {
        try {
            val detected=withContext(Dispatchers.IO) { runCatching { detectVersion(profile.lastVersionId.orEmpty()) }.getOrDefault("" to "") }
            detectedLoader=detected.first
            detectedMc=detected.second
            loader=detected.first
            mc=detected.second
            reload()
        } catch(e: IOException) { notice=e.message.orEmpty() }
    }
    fun task(block:suspend ()->Unit) {
        if (locked) return
        busy=true
        notice=""
        scope.launch {
            try { block() }
            catch(e: CancellationException) { throw e }
            catch(e: Exception) { notice=e.message ?: "操作失败" }
            finally { busy=false }
        }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if(uris.isNotEmpty()) task {
            val errors=withContext(Dispatchers.IO) {
                val resolver=ctx.contentResolver
                uris.mapNotNull { uri ->
                    ensureActive()
                    try {
                        val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
                            if (it.moveToFirst()) it.getString(0) else null
                        } ?: throw IOException("无法读取文件名")
                        resolver.openInputStream(uri)?.use { ModFiles.install(dir,name,it) } ?: throw IOException("无法读取 $name")
                        null
                    } catch(e: Exception) { e.message ?: "导入失败" }
                }
            }
            reload()
            notice="已导入 "+(uris.size-errors.size)+" / "+uris.size+if(errors.isEmpty()) "" else " · "+errors.take(3).joinToString()
        }
    }
    fun search(offset: Int) = task {
        val q=storeQuery
        val items=withContext(Dispatchers.IO) { store.search(q,offset) }
        page=offset
        results=items
        if(items.isEmpty()) notice="没有匹配的模组"
    }
    var menu by remember { mutableStateOf(false) }
    var chooseLoader by remember { mutableStateOf(false) }
    val list=rememberLazyListState()
    LaunchedEffect(results,tab,query,filter) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize().imePadding(),state=list,contentPadding=PaddingValues(vertical=14.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(tr("模组","Mods"),Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                IconButton(enabled=!locked,onClick={ task { reload() } }) { Icon(Icons.Default.Refresh,tr("刷新","Refresh")) }
                FilledTonalButton(enabled=!locked,onClick={ importer.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Default.Add,null); Text(tr("导入","Import"))
                }
            }
            Box {
                TextButton(enabled=!locked,onClick={ menu=true }) {
                    Text(profileName(profile.name)+" · "+profile.lastVersionId, maxLines=1, overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
                    Icon(Icons.Default.ArrowDropDown,null)
                }
                DropdownMenu(menu,{menu=false}) {
                    profiles.forEach { (id,p) ->
                        DropdownMenuItem(text={Text(profileName(p.name)+" · "+p.lastVersionId)},onClick={menu=false;pick(id)})
                    }
                }
            }
            Text(dir.path.removePrefix(Tools.DIR_GAME_HOME+"/"),style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
            if (profiles.values.count { Tools.getGameDirPath(it).absoluteFile.normalize()==dir.parentFile!!.absoluteFile.normalize() }>1)
                Text(tr("多个配置共享此目录","Shared by several profiles"),color=palette.error)
            if(detectedLoader.isEmpty()) TextButton(onClick=create) { Text(tr("当前未识别加载器 · 新建模组版本","No loader detected · Create modded profile")) }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf(tr("本地","Local")+" "+mods.size,tr("在线","Browse"),tr("更新","Updates")+" "+updates.size).forEachIndexed { i,t ->
                    FilterChip(tab==i,{tab=i;notice=""},{Text(t)},enabled=!locked)
                }
            }
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(notice.isNotBlank()) Text(notice,color=palette.primary)
        }
        if(tab==0) {
            item {
                OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,shape=shape,
                    leadingIcon={Icon(Icons.Default.Search,null)},placeholder={Text(tr("搜索模组、文件名或 ID","Search mods, files or IDs"))})
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("全部","已启用 "+enabled.size,"已禁用 "+(mods.size-enabled.size),"提示 "+issues.values.count { it.isNotEmpty() }).forEachIndexed { i,t ->
                        FilterChip(filter==i,{filter=i},{Text(t)})
                    }
                }
            }
            val displayed=mods.filter { mod ->
                (mod.title+" "+mod.file.name+" "+mod.ids.joinToString()).contains(query,true) &&
                    when(filter) { 1->mod.enabled;2->!mod.enabled;3->issues[mod]?.isNotEmpty()==true;else->true }
            }
            if(displayed.isEmpty()) item { Text(if(mods.isEmpty()) tr("还没有模组，点「导入」选择 JAR 文件","Import a mod JAR to start") else tr("无匹配项","No matches"),color=palette.onSurfaceVariant) }
            items(displayed,key={it.file.path}) { mod ->
                Surface(onClick={detail=mod},enabled=!locked,shape=shape,color=palette.surface) {
                    Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        ModIcon(mod)
                        Column(Modifier.weight(1f)) {
                            Text(mod.title,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                            Text((mod.loaders+mod.version).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { mod.file.name },
                                style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant,maxLines=2)
                            issues[mod]?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" · "),color=palette.error,style=MaterialTheme.typography.bodySmall,maxLines=3) }
                        }
                        Switch(mod.enabled, { task { withContext(Dispatchers.IO) { ModFiles.toggle(mod) };reload() } },enabled=!locked)
                    }
                }
            }
        } else {
            item {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Box {
                        FilledTonalButton(enabled=!locked,onClick={chooseLoader=true}) { Text(loader.ifBlank { "加载器" });Icon(Icons.Default.ArrowDropDown,null) }
                        DropdownMenu(chooseLoader,{chooseLoader=false}) {
                            loaders.forEach { l -> DropdownMenuItem(text={Text(l)},onClick={chooseLoader=false;loader=l;results=emptyList();updates=emptyList();page=0}) }
                        }
                    }
                    OutlinedTextField(mc,{mc=it.trim();results=emptyList();updates=emptyList()},Modifier.weight(1f),enabled=!locked,
                        singleLine=true,label={Text("Minecraft")},shape=shape)
                }
                val ready=!locked && mc.isNotEmpty() && loader.isNotEmpty()
                if(tab==1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        listOf("Modrinth","CurseForge").forEachIndexed { i,t ->
                            FilterChip(provider==i,{provider=i;results=emptyList();page=0;notice=""},{Text(t)},enabled=!locked)
                        }
                    }
                    if(provider==1 && ctx.getString(R.string.curseforge_api_key).trim() in listOf("DUMMY",""))
                        OutlinedTextField(cf,{cf=it;results=emptyList()},Modifier.fillMaxWidth(),label={Text("CurseForge API Key · 仅本次使用")},
                            visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!locked,shape=shape)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(storeQuery,{storeQuery=it;results=emptyList();page=0},Modifier.weight(1f),label={Text("模组名称")},singleLine=true,enabled=!locked,shape=shape)
                        Button(enabled=ready && (provider==0 || cf.isNotBlank()), onClick={search(0)}) {Text("搜索")}
                    }
                } else Button(enabled=ready && mods.isNotEmpty(),onClick={task {
                    val latest=withContext(Dispatchers.IO) { store.updates(mods) }
                    updates=latest.first
                    notice="Modrinth 识别 "+latest.second+" / "+mods.size+" · 可更新 "+updates.size
                }}) {Text("检查稳定版更新")}
            }
            if(tab==1) {
                items(results) { project ->
                    Entry(Icons.Default.Add,project.title,project.summary,click={task {
                        releases=withContext(Dispatchers.IO){store.releases(project.id)}
                        if(releases.isEmpty()) notice="暂无可直接下载的匹配版本"
                    }})
                }
                if(results.size==20 || (page>0 && (provider==0 || cf.isNotBlank()) && loader.isNotBlank() && mc.isNotBlank())) item {
                    Row {
                        TextButton(enabled=page>0 && !locked,onClick={search(page-1)}) {Text("上一页")}
                        TextButton(enabled=results.size==20 && !locked,onClick={search(page+1)}) {Text("下一页")}
                    }
                }
            } else items(updates) { u ->
                Entry(Icons.Default.Refresh,u.mod.title,u.mod.version+" → "+u.release.version,click={if(!locked)pending=u.release})
            }
        }
    }
    detail?.let { mod ->
        fun close(){detail=null;deleting=false}
        AlertDialog(onDismissRequest={close()},title={Text(if(deleting) "删除模组？" else mod.title)},
            text={ Text(listOf(mod.file.name,mod.ids.joinToString(),mod.bundled.takeIf { it.isNotEmpty() }?.joinToString(prefix="内置 · "),mod.needs.takeIf { it.isNotEmpty() }?.joinToString(prefix="依赖 · "),issues[mod]?.joinToString()).filterNotNull().joinToString("\n"),Modifier.verticalScroll(rememberScrollState())) },
            confirmButton={TextButton(onClick={
                if(!deleting) deleting=true else {
                    close()
                    task { withContext(Dispatchers.IO) { if(!mod.file.delete()) throw IOException("删除失败") };reload() }
                }
            }) { Text("删除",color=palette.error) }},dismissButton={TextButton(onClick={close()}){Text("关闭")}})
    }
    if(releases.isNotEmpty()) AlertDialog(onDismissRequest={releases=emptyList()},title={Text("选择版本")},
        text={LazyColumn(Modifier.heightIn(max=380.dp)) {
            items(releases) { r -> TextButton(onClick={pending=r;releases=emptyList()}) { Text(if(r.channel.isNotBlank() && r.channel!="release") "["+r.channel+"] "+r.name else r.name) } }
        }},confirmButton={TextButton(onClick={releases=emptyList()}){Text("取消")}})
    pending?.let { r ->
        val update=updates.firstOrNull { it.release===r }
        val mismatch=when {
            detectedLoader.isEmpty() -> "当前实例未识别到加载器。选择搜索条件不会安装加载器。\n"
            loader!=detectedLoader || mc!=detectedMc -> "当前实例为 $detectedLoader $detectedMc，和筛选条件不一致。\n"
            else -> ""
        }
        AlertDialog(onDismissRequest={pending=null},title={Text(if(update==null) "安装模组？" else "备份并更新？")},
            text={Text(mismatch+r.name+if(r.deps.isEmpty()) "" else "\n必需依赖项目 · "+r.deps.joinToString())},
            dismissButton={TextButton(onClick={pending=null}) {Text("取消")}},
            confirmButton={Button(onClick={
                pending=null
                task {
                    withContext(Dispatchers.IO) { store.download(dir,r,update) }
                    reload()
                    tab=0;filter=0;query="";notice="已安装 "+r.name
                }
            }) {Text("确认")}})
    }
}
