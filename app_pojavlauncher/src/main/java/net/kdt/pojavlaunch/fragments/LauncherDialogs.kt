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

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.activity.result.ActivityResultLauncher
import net.kdt.pojavlaunch.Architecture
import net.kdt.pojavlaunch.customcontrols.*
import net.kdt.pojavlaunch.imgcropper.CropperView
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.utils.CropperUtils

internal fun modal(ctx:Context,content:@Composable (ComponentDialog)->Unit) {
    val dialog=ComponentDialog(ctx)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.setContentView(ComposeView(ctx).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { Theme { Surface(color=palette.background,shape=shape) {content(dialog)} } }
    })
    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    dialog.show()
    val dm=ctx.resources.displayMetrics
    val window=(ctx as? android.app.Activity)?.window?.decorView
    val width=window?.width?.takeIf { it>0 } ?: dm.widthPixels
    val height=window?.height?.takeIf { it>0 } ?: dm.heightPixels
    dialog.window?.setLayout(minOf((width*.94).toInt(),(620*dm.density).toInt()),(height*.89).toInt())
}

object LauncherDialogs {
    @JvmStatic fun prompt(ctx:Context,title:CharSequence,message:CharSequence,ok:Int,action:Runnable?,cancel:Runnable?) {
        val dialog=ComponentDialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { Theme {
                Surface(shape=shape,color=palette.surface) {
                    Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Text(title.toString(),style=MaterialTheme.typography.titleMedium)
                        Text(message.toString(),Modifier.weight(1f,false).verticalScroll(rememberScrollState()))
                        Row(Modifier.align(Alignment.End)) {
                            if(action!=null) TextButton(onClick={dialog.dismiss();cancel?.run()}) {Text(ctx.getString(android.R.string.cancel))}
                            Button(onClick={dialog.dismiss();action?.run()}) {Text(ctx.getString(ok))}
                        }
                    }
                }
            } }
        })
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }

    @JvmStatic fun args(host:android.app.Activity) = modal(host) { d ->
        var args by remember { mutableStateOf("") }
        ListPage(host.getString(R.string.alerttitle_installmod),{
            OutlinedTextField(args,{args=it},Modifier.fillMaxWidth(),label={Text(tr("启动参数","Arguments"))},placeholder={Text("-jar /path/to/file.jar")},shape=shape)
            Button(enabled=args.isNotBlank(),onClick={
                d.dismiss()
                host.startActivity(android.content.Intent(host,net.kdt.pojavlaunch.JavaGUILauncherActivity::class.java).putExtra("javaArgs",args))
            }) {Text(tr("运行","Run"))}
        }) {}
    }

    @JvmStatic fun runtime(ctx:Context,importer:ActivityResultLauncher<Any?>)=modal(ctx) { d ->
        var revision by remember { mutableIntStateOf(0) }
        var working by remember { mutableStateOf(false) }
        var remove by remember { mutableStateOf<String?>(null) }
        val scope=rememberCoroutineScope()
        val installed=remember(revision) {MultiRTUtils.getInstalledRuntimes()}
        val pending=remember(revision) {MultiRTUtils.getRuntimesToDownload()}
        fun task(op:()->Unit) {
            if(working)return
            working=true
            scope.launch {
                try { withContext(Dispatchers.IO) { op() } }
                catch(e:Exception) { if(e is CancellationException) throw e;Tools.showError(ctx,e) }
                finally {working=false;revision++}
            }
        }
        ListPage(ctx.getString(R.string.multirt_config_title),{
            Row {
                TextButton(enabled=!working,onClick={d.dismiss();importer.launch(null)}) { Text(ctx.getString(R.string.multirt_config_add)) }
                TextButton(onClick={d.dismiss()}) {Text(tr("关闭","Close"))}
            }
            if(working) LinearProgressIndicator(Modifier.fillMaxWidth())
        }) {
            items(installed) { rt ->
                val valid=rt.versionString!=null && Tools.DEVICE_ARCHITECTURE==Architecture.archAsInt(rt.arch)
                val selected=LauncherPreferences.PREF_DEFAULT_RUNTIME==rt.name
                val hint=when {
                    rt.versionString==null -> ctx.getString(R.string.multirt_runtime_corrupt)
                    !valid -> ctx.getString(R.string.multirt_runtime_incompatiblearch,rt.arch)
                    else -> rt.versionString
                }
                Entry(Icons.Default.Build,rt.name,hint,selected,click={
                    if(valid && !working) {
                        LauncherPreferences.PREF_DEFAULT_RUNTIME=rt.name
                        LauncherPreferences.DEFAULT_PREF.edit().putString("defaultRuntime",rt.name).apply()
                        revision++
                    }
                },action={
                    IconButton(enabled=!working && !selected && installed.size>1,onClick={remove=rt.name}) {
                        Icon(Icons.Default.Delete,tr("删除","Delete"))
                    }
                })
            }
            items(pending) { rt ->
                Entry(Icons.Default.Add,rt.name,ctx.getString(R.string.global_download),click={
                    if(!rt.isDownloading) task {
                        rt.isDownloading=true
                        try {rt.downloadRuntime(ctx.applicationContext)} finally {rt.isDownloading=false}
                    }
                })
            }
        }
        remove?.let { name ->
            AlertDialog(onDismissRequest={remove=null},title={Text(ctx.getString(R.string.multirt_delete_runtime))},text={Text(name)},
                confirmButton={TextButton(onClick={remove=null;task {MultiRTUtils.removeRuntimeNamed(name)}}){Text(tr("删除","Delete"),color=palette.error)}},
                dismissButton={TextButton(onClick={remove=null}){Text(tr("取消","Cancel"))}})
        }
    }

    @JvmStatic fun crop(ctx:Context,uri:android.net.Uri,listener:CropperUtils.CropperListener)=modal(ctx) { d ->
        val canvas=remember { CropperView(ctx) }
        var loaded by remember {mutableStateOf(false)}
        var horizontal by remember {mutableStateOf(false)}
        var vertical by remember {mutableStateOf(false)}
        LaunchedEffect(uri) {
            try {
                val engine=withContext(Dispatchers.IO){CropperUtils.createBehaviour(canvas,ctx.contentResolver,uri)} ?: error("无法打开图片")
                canvas.setCropperBehaviour(engine)
                engine.applyImage()
                canvas.requestLayout()
                loaded=true
            } catch(e:Exception) {if(e is CancellationException)throw e;d.dismiss();listener.onFailed(e)}
        }
        Column(Modifier.padding(12.dp)) {
            Text(ctx.getString(R.string.cropper_title),style=MaterialTheme.typography.titleMedium)
            if(!loaded) LinearProgressIndicator(Modifier.fillMaxWidth())
            AndroidView(factory={canvas},modifier=Modifier.fillMaxWidth().weight(1f))
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(horizontal,{horizontal=!horizontal;canvas.horizontalLock=horizontal},{Text(tr("锁定横向","Lock X"))})
                FilterChip(vertical,{vertical=!vertical;canvas.verticalLock=vertical},{Text(tr("锁定纵向","Lock Y"))})
                TextButton(enabled=loaded,onClick={canvas.resetTransforms()}) {Text(tr("重置","Reset"))}
                Button(enabled=loaded,onClick={d.dismiss();listener.onCropped(canvas.crop(Tools.dpToPx(70f).toInt()))}) {Text(tr("完成","Done"))}
            }
        }
    }

    @JvmStatic fun save(canvas:ControlLayout,exit:EditorExitable?)=modal(canvas.context) { d ->
        var name by remember {mutableStateOf(canvas.mLayoutFileName.orEmpty().removePrefix("./"))}
        var message by remember {mutableStateOf("")}
        fun save(close:Boolean) {
            try {
                val base=File(Tools.CTRLMAP_PATH).canonicalFile
                require(name.isNotBlank() && File(base,"$name.json").canonicalFile.path.startsWith(base.path+"/"))
                canvas.updateLoadedFileName(canvas.saveToDirectory(name))
                d.dismiss()
                if(close)exit?.exitEditor()
            } catch(e:Exception) {message=e.message ?: "保存失败"}
        }
        ListPage(tr("保存布局","Save layout"),{
            OutlinedTextField(name,{name=it},Modifier.fillMaxWidth(),singleLine=true,label={Text(tr("名称","Name"))},shape=shape)
            if(message.isNotEmpty())Text(message,color=palette.error)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick={d.dismiss()}) {Text(tr("取消","Cancel"))}
                if(exit!=null) TextButton(onClick={save(true)}) {Text(tr("保存并退出","Save and exit"))}
                Button(onClick={save(false)}) {Text(tr("保存","Save"))}
            }
        }) {}
    }

    @JvmStatic fun layouts(canvas:ControlLayout,default:Boolean)=modal(canvas.context) { d ->
        val base=remember { File(Tools.CTRLMAP_PATH).canonicalFile }
        var dir by remember {mutableStateOf(base)}
        val files=remember(dir) {dir.listFiles().orEmpty().filter {
            (it.isDirectory || it.extension.equals("json",true)) && it.canonicalFile.parentFile==dir
        }.sortedBy {it.name}}
        ListPage(if(default)tr("默认布局","Default layout") else tr("加载布局","Load layout"),{
            if(dir!=base)TextButton(onClick={dir=dir.parentFile!!}){Text("..")}
        }) {
            items(files) { file ->
                Entry(Icons.Default.List,file.name,click={
                    if(file.isDirectory)dir=file
                    else try {
                        canvas.loadLayout(file.path)
                        if(default) {
                            LauncherPreferences.DEFAULT_PREF.edit().putString("defaultCtrl",file.path).apply()
                            LauncherPreferences.PREF_DEFAULTCTRL_PATH=file.path
                        }
                        d.dismiss()
                    } catch(e:Exception) {Tools.showError(canvas.context,e)}
                })
            }
        }
    }
}
