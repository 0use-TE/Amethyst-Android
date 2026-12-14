package net.kdt.pojavlaunch.fragments

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.content.FileProvider
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import net.kdt.pojavlaunch.BuildConfig
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

internal object GitHubRelease {
    private const val repo = "0use-TE/Amethyst-Android"
    private const val limit = 512L * 1024 * 1024
    data class Apk(val version:String, val url:String, val sha:String, val size:Long)

    private fun <T> fetch(url:String, reader:(InputStream)->T):T {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout=15000
            c.readTimeout=45000
            c.setRequestProperty("User-Agent","Amethyst-Android/"+BuildConfig.VERSION_NAME)
            require(c.responseCode==200 && c.url.protocol=="https")
            return c.inputStream.use(reader)
        } finally { c.disconnect() }
    }

    fun parse(json:String, current:String):Apk? {
        val root=JsonParser.parseString(json).asJsonObject
        require(!root.get("draft").asBoolean && !root.get("prerelease").asBoolean)
        val tag=root.str("tag_name")
        require(tag.matches(Regex("""v[0-9]+\.[0-9]+\.[0-9]+""")))
        val version=tag.drop(1)
        val diff=version.split('.').zip(current.split('.')).map { (a,b) -> a.toInt().compareTo(b.toInt()) }
        if (diff.firstOrNull { it!=0 } != 1) return null
        val name="Amethyst-Android-$version-arm64.apk"
        val item=root.array("assets").map { it.asJsonObject }.single { it.str("name")==name }
        val url="https://github.com/$repo/releases/download/$tag/$name"
        require(item.str("browser_download_url")==url)
        val digest=item.str("digest")
        require(digest.matches(Regex("sha256:[0-9a-f]{64}")))
        val size=item.get("size").asLong
        require(size in 1..limit)
        return Apk(version,url,digest.substringAfter(':'),size)
    }

    fun latest()=fetch("https://api.github.com/repos/$repo/releases/latest") {
        parse(it.bounded(1024*1024).toString(Charsets.UTF_8),BuildConfig.VERSION_NAME)
    }

    @Suppress("DEPRECATION")
    fun download(host:Activity, apk:Apk, job:Job, progress:(Int)->Unit):File {
        val dir=File(host.cacheDir,"updates").apply { mkdirs() }
        val target=File(dir,"Amethyst-${apk.version}.apk")
        val part=File.createTempFile("download",".part",dir)
        try {
            val cached=target.isFile && target.length()==apk.size && ModFiles.digest(target,"SHA-256")==apk.sha
            if(!cached) {
                fetch(apk.url) { input ->
                    part.outputStream().buffered().use { output ->
                        val buffer=ByteArray(65536)
                        var total=0L
                        var last=-1
                        while(true) {
                            job.ensureActive()
                            val n=input.read(buffer)
                            if(n<0) break
                            total+=n
                            require(total<=apk.size)
                            output.write(buffer,0,n)
                            val pct=(100*total/apk.size).toInt()
                            if(pct!=last) { progress(pct); last=pct }
                        }
                        require(total==apk.size)
                    }
                }
                require(ModFiles.digest(part,"SHA-256")==apk.sha)
                check(part.renameTo(target))
            }
            val pm=host.packageManager
            val next=checkNotNull(pm.getPackageArchiveInfo(target.absolutePath,PackageManager.GET_SIGNATURES))
            val here=pm.getPackageInfo(host.packageName,PackageManager.GET_SIGNATURES)
            require(next.packageName==here.packageName && next.versionName==apk.version && next.versionCode>here.versionCode)
            require(!here.signatures.isNullOrEmpty() && here.signatures!!.toSet()==next.signatures?.toSet())
            return target
        } finally { part.delete() }
    }
}

internal class GitHubUpdates(private val host:Activity, private val scope:CoroutineScope) {
    private val prefs=host.getSharedPreferences("github_updates",0)
    private var enabled by mutableStateOf(prefs.getBoolean("enabled",true))
    private var automatic by mutableStateOf(prefs.getBoolean("download",false))
    private var ready by mutableStateOf(false)
    private var show by mutableStateOf(false)
    private var release by mutableStateOf<GitHubRelease.Apk?>(null)
    private var progress by mutableIntStateOf(-1)
    private var error by mutableStateOf(false)
    private var permission by mutableStateOf(false)
    private var job:Job?=null

    fun checkLatest(manual:Boolean) {
        if(BuildConfig.DEBUG || job?.isActive==true) return
        val now=System.currentTimeMillis()
        if(!manual && (!enabled || now-prefs.getLong("last",0) in 0 until 6*3600000L)) return
        show=manual
        progress=-2
        error=false
        permission=false
        release=null
        ready=false
        job=scope.launch {
            try {
                val apk=withContext(Dispatchers.IO) {
                    File(host.cacheDir,"updates/Amethyst-"+BuildConfig.VERSION_NAME+".apk").delete()
                    GitHubRelease.latest()
                }
                release=apk
                prefs.edit().putLong("last",now).apply()
                if(apk!=null) {
                    show=true
                    if(!manual && automatic) {
                        val network=host.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                        if(!network.isActiveNetworkMetered) {
                            progress=0
                            withContext(Dispatchers.IO) {
                                GitHubRelease.download(host,apk,coroutineContext.job) { progress=it }
                            }
                            ready=true
                        }
                    }
                }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { error=true }
            finally { progress=-1 }
        }
    }

    private fun install(apk:GitHubRelease.Apk) {
        if(job?.isActive==true) return
        error=false
        permission=false
        job=scope.launch {
            try {
                progress=0
                val file=withContext(Dispatchers.IO) {
                    GitHubRelease.download(host,apk,coroutineContext.job) { progress=it }
                }
                if(Build.VERSION.SDK_INT>=26 && !host.packageManager.canRequestPackageInstalls()) {
                    permission=true
                    host.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+host.packageName)))
                    return@launch
                }
                val uri=FileProvider.getUriForFile(host,host.packageName+".updates",file)
                host.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                show=false
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { error=true }
            finally { progress=-1 }
        }
    }

    @Composable fun ToolsEntry() {
        if(!BuildConfig.DEBUG) Entry(Icons.Default.Refresh,tr("检查更新","Check for updates"),
            "GitHub · v"+BuildConfig.VERSION_NAME,click={show=true;checkLatest(true)})
    }

    @Composable fun Dialog() {
        if(!show) return
        val apk=release
        val busy=progress != -1
        fun dismiss() { show=false; job?.cancel() }
        AlertDialog(onDismissRequest={dismiss()},title={Text("Amethyst · GitHub")},
            text={Column {
                Text(when {
                    progress==-2 -> tr("检查更新中…","Checking…")
                    progress>=0 -> tr("下载并校验","Downloading and verifying")+"  $progress%"
                    error && apk==null -> tr("无法检查更新","Update check failed")
                    error -> tr("更新失败，请重试","Update failed. Try again.")
                    permission -> tr("授权后再次点击安装","Tap Install again after granting permission")
                    apk!=null -> "v"+BuildConfig.VERSION_NAME+" → v"+apk.version+"  ·  "+apk.size/1048576+" MB"
                    else -> tr("已是最新版","Up to date")+" · v"+BuildConfig.VERSION_NAME
                })
                if(!busy) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(tr("启动时自动检查","Check on launch"),Modifier.weight(1f))
                        Switch(enabled,{enabled=it;prefs.edit().putBoolean("enabled",it).apply()})
                    }
                    if(enabled) Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(tr("非计费网络自动下载","Download on unmetered networks"),Modifier.weight(1f))
                        Switch(automatic,{automatic=it;prefs.edit().putBoolean("download",it).apply()})
                    }
                }
            }},
            confirmButton={if(!busy && (apk!=null || error)) TextButton(onClick={
                if(apk!=null) install(apk) else checkLatest(true)
            }) { Text(if(error) tr("重试","Retry") else if(permission || ready) tr("安装","Install") else tr("下载更新","Update")) }},
            dismissButton={TextButton(onClick={dismiss()}){Text(if(busy) tr("取消","Cancel") else tr("关闭","Close"))}})
    }
}

@Composable internal fun rememberGitHubUpdates(host:Activity):GitHubUpdates {
    val scope=rememberCoroutineScope()
    val updates=remember(host) { GitHubUpdates(host,scope) }
    LaunchedEffect(updates) { updates.checkLatest(false) }
    updates.Dialog()
    return updates
}
