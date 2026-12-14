package net.kdt.pojavlaunch.fragments

import android.content.Context
import android.util.Log
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import com.google.gson.JsonParser
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile
import java.io.File

object TouchInstaller {
    private fun catalog(ctx: Context) = ctx.assets.open("touch-mods.json").bufferedReader().use {
        JsonParser.parseReader(it).asJsonObject
    }

    private fun key(info: InstalledVersion) = "${info.loader?.lowercase()}/${info.minecraft}"

    internal fun supported(ctx: Context, info: InstalledVersion): Boolean? = runCatching {
        catalog(ctx).getAsJsonObject(key(info))?.has("touchcontroller") == true
    }.getOrNull()

    // Called on MinecraftDownloader's worker, before MainActivity checks for the mod.
    @JvmStatic @Synchronized fun prepare(ctx: Context, id: String, profile: MinecraftProfile, version: String) {
        var downloading = false
        try {
            val settings = TouchPresets.resolved(ctx, id, profile)
            val game = Tools.getGameDirPath(profile)
            val info = installedVersion(version)
            val catalog = catalog(ctx)
            val key = key(info)
            val enabled = settings.mode != TouchPresets.CUSTOM && when (settings.source) {
                TouchInput.Source.AUTO -> settings.autoInstall
                TouchInput.Source.BUILTIN -> false
                TouchInput.Source.CONTROLLER -> true
            }
            val entries = catalog.getAsJsonObject(key)?.entrySet().orEmpty()
            val files = entries.associate { (mod, value) ->
                val entry = value.asJsonObject
                mod to Release("amethyst-" + entry.str("name"), entry.str("url"), entry.str("sha512"), emptyList(), "", "")
            }
            val mods = File(game, "mods")
            val cache = File(game, ".amethyst-touch")
            val prefs = ctx.getSharedPreferences("touch_files", Context.MODE_PRIVATE)
            // A shared game directory may switch loaders. Park only unmodified files we installed.
            val owned = prefs.getStringSet(game.absolutePath, emptySet()).orEmpty().toMutableSet()
            val keep = files.filterKeys { enabled || it != "touchcontroller" }.values.map { it.name }
            val managedController = files["touchcontroller"]?.name
            val depsChanged = owned.any { it.substringAfter(':') !in keep }
            for (record in owned.toList()) {
                val name = record.substringAfter(':')
                if ((name in keep && !(depsChanged && name == managedController)) || name != File(name).name) continue
                val file = File(mods, name)
                if (file.isFile && ModFiles.digest(file, "SHA-512") == record.substringBefore(':')) {
                    cache.mkdirs()
                    check(file.renameTo(File(cache, name)))
                }
                owned.remove(record)
            }
            prefs.edit().putStringSet(game.absolutePath, owned.toSet()).commit()
            if (!enabled || files.isEmpty()) return
            val local = ModFiles.scan(mods,info.minecraft)
            if (local.any { "touchcontroller" in it.ids || (it.enabled && "touchcontroller" in it.bundled) || it.file.name.contains("touchcontroller", true) }) return
            val pending = files.filter { (mod, item) ->
                val existing = local.filter { mod in it.ids || (it.enabled && mod in it.bundled) || it.file.name.startsWith("$mod-", true) }
                if (existing.any { !it.enabled } || File(mods, item.name + ".disabled").exists()) return
                existing.isEmpty()
            }
            val store = ModStore(info.loader ?: return, info.minecraft)
            for ((index, pair) in pending.entries.withIndex()) {
                val (mod, item) = pair
                val staged = File(cache, item.name)
                if (!staged.exists()) {
                    if (!Tools.isOnline(ctx)) return
                    if (!downloading) {
                        ProgressKeeper.submitProgress("touch-mods", 0, 0, "TouchController")
                        downloading = true
                    }
                    ProgressKeeper.submitProgress("touch-mods", index * 100 / pending.size, 0,
                        "TouchController  ·  " + (index+1) + "/" + pending.size)
                    store.download(cache, item)
                }
                check(ModFiles.digest(staged, "SHA-512") == item.hash && mod in ModFiles.read(staged).ids)
            }
            mods.mkdirs()
            val moved = mutableListOf<File>()
            try {
                for (item in pending.values.sortedBy { it.name.contains("TouchController") }) {
                    val dest = File(mods, item.name)
                    check(!dest.exists() && File(cache, item.name).renameTo(dest))
                    moved.add(dest)
                    owned.add(item.hash + ":" + item.name)
                }
                check(prefs.edit().putStringSet(game.absolutePath, owned.toSet()).commit())
            } catch (error: Exception) {
                moved.asReversed().forEach { it.renameTo(File(cache, it.name)) }
                throw error
            }
        } catch (error: Exception) {
            Log.w("TouchInstaller", "TouchController unavailable, keeping built-in controls", error)
        } finally {
            if (downloading) ProgressKeeper.submitProgress("touch-mods", -1, -1)
        }
    }
}
