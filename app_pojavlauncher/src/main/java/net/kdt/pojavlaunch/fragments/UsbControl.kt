package net.kdt.pojavlaunch.fragments

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.LocalServerSocket
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.kdt.pojavlaunch.LauncherActivity
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile
import java.io.*
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

object UsbControl {
    private var server: LocalServerSocket? = null
    private const val PREFS = "usb_control"
    private fun prefs(host: LauncherActivity) = host.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun token(host: LauncherActivity) = prefs(host).getString("token", null)

    @Throws(IOException::class)
    @JvmStatic @Synchronized fun start(host: LauncherActivity) {
        val secret = token(host) ?: return
        if (server != null) return
        val listener = LocalServerSocket(host.packageName + ".usb")
        server = listener
        Thread({
            while (!Thread.currentThread().isInterrupted) {
                val client = try { listener.accept() } catch (_: IOException) { break }
                client.use {
                    try {
                        client.soTimeout = 12000
                        serve(host, secret, DataInputStream(BufferedInputStream(client.inputStream)), client.outputStream)
                    } catch (_: IOException) {}
                }
            }
        }, "Amethyst USB control").apply { isDaemon = true }.start()
    }

    @JvmStatic @Synchronized fun stop() {
        val previous = server
        server = null
        runCatching { previous?.close() }
    }

    private fun <T> onMain(host: LauncherActivity, operation: () -> T): T {
        val task = FutureTask(operation)
        host.runOnUiThread(task)
        return try { task.get(10, TimeUnit.SECONDS) } finally { task.cancel(false) }
    }

    private fun serve(host: LauncherActivity, secret: String, input: DataInputStream, output: OutputStream) {
        val reply = JsonObject()
        try {
            val length = input.readInt()
            require(length in 1..16384) { "Invalid request size" }
            val header = ByteArray(length)
            input.readFully(header)
            val req = JsonParser.parseString(String(header, Charsets.UTF_8)).asJsonObject
            require(token(host) == secret && MessageDigest.isEqual(secret.toByteArray(), req.str("token").toByteArray())) { "Pairing required" }
            val profileId = req.str("profile")
            val result: Any = when (req.str("action")) {
                "profiles" -> onMain(host) {
                    LauncherProfiles.mainProfileJson.profiles.map { (id, p) ->
                        mapOf("id" to id, "name" to p.name, "version" to p.lastVersionId,
                            "selected" to (id == LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, "")))
                    }
                }
                "create" -> onMain(host) {
                    val name = req.str("name").trim()
                    val version = req.str("version")
                    require(name.length in 1..80 && version.matches(Regex("[A-Za-z0-9_+.~-]{1,120}")) &&
                        File(Tools.DIR_HOME_VERSION, version + "/" + version + ".json").isFile) {
                        "Enter a profile name and an installed version ID"
                    }
                    val id = LauncherProfiles.getFreeProfileKey()
                    LauncherProfiles.mainProfileJson.profiles[id] = MinecraftProfile.createTemplate().apply {
                        this.name = name
                        lastVersionId = version
                        gameDir = LauncherProfiles.instanceDirectory(id)
                    }
                    LauncherProfiles.write()
                    mapOf("id" to id, "version" to version)
                }
                "mods", "import" -> {
                    val profile = onMain(host) { LauncherProfiles.mainProfileJson.profiles[profileId] }
                        ?: error("Unknown profile ID")
                    val mods = File(Tools.getGameDirPath(profile), "mods")
                    if (req.str("action") == "mods") ModFiles.scan(mods,installedVersion(profile.lastVersionId.orEmpty()).minecraft).map {
                        mapOf("name" to it.title, "file" to it.file.name, "version" to it.version,
                            "enabled" to it.enabled, "ids" to it.ids, "bundled" to it.bundled)
                    } else {
                        check(onMain(host) { host.hasWindowFocus() && !net.kdt.pojavlaunch.progresskeeper.ProgressKeeper.hasOngoingTasks() }) {
                            "Open the launcher and wait for active tasks before importing"
                        }
                        val bytes = req.get("bytes").asLong
                        require(bytes in 1..536870912) { "Invalid JAR size" }
                        val stream = object : InputStream() {
                            var remaining = bytes
                            override fun read(): Int {
                                if (remaining == 0L) return -1
                                return input.readUnsignedByte().also { remaining-- }
                            }
                            override fun read(b: ByteArray, off: Int, len: Int): Int {
                                if (remaining == 0L) return -1
                                val count = minOf(remaining, len.toLong()).toInt()
                                input.readFully(b, off, count)
                                remaining -= count
                                return count
                            }
                        }
                        val sha = req.str("sha512")
                        require(sha.matches(Regex("[0-9a-f]{128}"))) { "SHA-512 required" }
                        mapOf("file" to ModFiles.install(mods, req.str("name"), stream, sha).name)
                    }
                }
                "launch" -> onMain(host) {
                    check(host.usbLaunch(profileId)) { "Launcher must be visible with an account and an idle, valid profile" }
                    mapOf("status" to "accepted")
                }
                else -> error("Unsupported action")
            }
            reply.add("result", Tools.GLOBAL_GSON.toJsonTree(result))
        } catch (e: Exception) {
            reply.addProperty("error", e.cause?.message ?: e.message ?: "Operation failed")
        }
        val bytes = reply.toString().toByteArray(Charsets.UTF_8)
        DataOutputStream(output).apply { writeInt(bytes.size); write(bytes); flush() }
    }

    @Composable internal fun Settings(host: LauncherActivity) {
        var open by remember { mutableStateOf(false) }
        var secret by remember { mutableStateOf(token(host)) }
        var failure by remember { mutableStateOf("") }
        Entry(Icons.Default.Build, tr("USB 自动化", "USB automation"),
            if(secret!=null) tr("已启用","Enabled") else tr("已关闭","Disabled"), click={open=true})
        if(open) AlertDialog(
            onDismissRequest={open=false}, title={Text(tr("USB 自动化","USB automation"))},
            text={Column {
                Text(if(secret==null) tr("启用后可通过 ADB 管理实例、导入模组和启动游戏。","Enable ADB tools for profiles, mod import and launch.")
                    else tr("将配对码复制到电脑 CLI。","Copy the pairing token to the desktop CLI."))
                if(failure.isNotBlank()) Text(failure,color=palette.error)
            }},
            dismissButton={TextButton(onClick={
                if(secret!=null) {
                    prefs(host).edit().remove("token").apply()
                    stop()
                    secret=null
                } else open=false
            }) {Text(if(secret!=null) tr("关闭接口","Disable") else tr("取消","Cancel"))}},
            confirmButton={Button(onClick={
                if(secret==null) {
                    val generated=UUID.randomUUID().toString()+UUID.randomUUID().toString()
                    prefs(host).edit().putString("token",generated).apply()
                    try {start(host);secret=generated} catch(e:IOException) {
                        prefs(host).edit().remove("token").apply()
                        failure=e.message.orEmpty()
                    }
                } else {
                    (host.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("Amethyst USB",secret))
                    open=false
                }
            }) {Text(if(secret!=null) tr("复制配对码","Copy token") else tr("启用","Enable"))}}
        )
    }
}
