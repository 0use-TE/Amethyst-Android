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

class ModpackCreateFragment:Fragment() {
    companion object { const val TAG="ModpackCreateFragment" }
    override fun onCreateView(inflater:LayoutInflater, container:ViewGroup?, state:Bundle?)=screen {
        ListPage(tr("整合包","Modpacks")) {
            item { Entry(Icons.Default.Search,tr("搜索整合包","Browse packs"),click={
                go(SearchModFragment::class.java,SearchModFragment.TAG)
            }) }
            item { Entry(Icons.Default.Add,tr("导入整合包","Import modpack"),".mrpack · .zip",click={
                if(!com.kdt.mcgui.ProgressLayout.hasProcesses())
                    (requireActivity() as net.kdt.pojavlaunch.LauncherActivity).modpackImportLauncher.launch(null)
                else android.widget.Toast.makeText(requireContext(),R.string.tasks_ongoing,0).show()
            }) }
        }
    }
}

class SearchModFragment:Fragment() {
    companion object { const val TAG="SearchModFragment" }
    override fun onCreateView(inflater:LayoutInflater, container:ViewGroup?, state:Bundle?)=screen {
        val api=remember { CommonApi(getString(R.string.curseforge_api_key)) }
        var name by remember { mutableStateOf("") }
        var mc by remember { mutableStateOf("") }
        var progress by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var page by remember { mutableStateOf<SearchResult?>(null) }
        var packs by remember { mutableStateOf(emptyList<ModItem>()) }
        var filters by remember { mutableStateOf(SearchFilters()) }
        var detail by remember { mutableStateOf<ModDetail?>(null) }
        val scope=rememberCoroutineScope()
        fun request(item:ModItem?=null,more:Boolean=false) {
            if(progress)return
            progress=true;message=""
            scope.launch {
                try {
                    if(item==null) {
                        if(!more) {
                            page=null;packs=emptyList()
                            val version=mc
                            val query=name
                            filters=SearchFilters().apply { isModpack=true;mcVersion=version;this.name=query }
                        }
                        val result=withContext(Dispatchers.IO){api.searchMod(filters,page)} ?: error("搜索失败")
                        page=result
                        packs=(packs+result.results).distinctBy { it.apiSource.toString()+":"+it.id }
                        if(packs.isEmpty()) message=getString(R.string.search_modpack_no_result)
                    } else {
                        val data=withContext(Dispatchers.IO){api.getModDetails(item)}
                        if(data==null || data.versionNames.isNullOrEmpty()) message="未找到可用版本" else detail=data
                    }
                } catch(e:Exception) {
                    if(e is CancellationException)throw e
                    message=getString(R.string.search_modpack_error)
                } finally {progress=false}
            }
        }
        LaunchedEffect(Unit) { request() }
        ListPage(tr("搜索整合包","Browse modpacks"),{
            OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),singleLine=true,label={Text(tr("名称","Name"))},shape=shape)
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(mc,{mc=it},Modifier.weight(1f),singleLine=true,label={Text(tr("游戏版本（可选）","Minecraft (optional)"))},shape=shape)
                Button(onClick={request()},enabled=!progress) {Text(tr("搜索","Search"))}
            }
            if(progress) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(message.isNotBlank()) Text(message,color=palette.error)
        }) {
            items(packs) { pack ->
                Entry(Icons.Default.List,pack.title,(if(pack.apiSource==Constants.SOURCE_MODRINTH) "Modrinth" else "CurseForge")+" · "+pack.description,
                    click={request(pack)})
            }
            if(packs.size<(page?.totalResultCount ?: 0) && page?.results?.isNotEmpty()==true)
                item { TextButton(enabled=!progress,onClick={request(more=true)}) { Text(tr("更多","More")) } }
        }
        detail?.let { pack ->
            var selected by remember { mutableIntStateOf(0) }
            AlertDialog(onDismissRequest={detail=null},title={Text(pack.title)},text={
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(pack.description)
                    OptionList(tr("版本","Version"),pack.versionNames.toList(),pack.versionNames[selected]) { selected=pack.versionNames.indexOf(it) }
                }
            },confirmButton={Button(onClick={
                if(!ProgressKeeper.hasOngoingTasks()) {
                    api.handleInstallation(requireContext().applicationContext,pack,selected)
                    detail=null
                } else android.widget.Toast.makeText(requireContext(),R.string.tasks_ongoing,0).show()
            }) {Text(tr("安装","Install"))}},dismissButton={TextButton(onClick={detail=null}){Text(tr("取消","Cancel"))}})
        }
    }
}
