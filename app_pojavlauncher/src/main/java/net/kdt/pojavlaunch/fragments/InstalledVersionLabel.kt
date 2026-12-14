package net.kdt.pojavlaunch.fragments

import com.google.gson.JsonParser
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.modloaders.NeoForgeVersionListAdapter
import java.io.File

internal data class InstalledVersion(val minecraft: String, val loader: String? = null, val loaderVersion: String? = null)

private val loaderCoordinates = mapOf(
    "net.neoforged:neoforge" to "NeoForge",
    "net.neoforged:forge" to "NeoForge",
    "net.minecraftforge:forge" to "Forge",
    "net.minecraftforge:fmlloader" to "Forge",
    "net.fabricmc:fabric-loader" to "Fabric",
    "org.quiltmc:quilt-loader" to "Quilt",
    "optifine:OptiFine" to "OptiFine",
)
private val safeVersionId = Regex("""[A-Za-z0-9][A-Za-z0-9.+_-]*""")
private val neoForgeId = Regex("""neoforge-(.+)""", RegexOption.IGNORE_CASE)
private val fabricOrQuiltId = Regex("""(fabric|quilt)-loader-(.+?)-(\d.+)""", RegexOption.IGNORE_CASE)
private val forgeOrOptifineId = Regex("""(\d.+?)-(forge|optifine)-(.+)""", RegexOption.IGNORE_CASE)

internal fun installedVersion(id: String): InstalledVersion {
    if (!safeVersionId.matches(id)) return InstalledVersion(id)
    val fallback = when {
        neoForgeId.matches(id) -> {
            val version = neoForgeId.matchEntire(id)!!.groupValues[1]
            InstalledVersion(NeoForgeVersionListAdapter.minecraftVersion(version) ?: id, "NeoForge", version)
        }
        fabricOrQuiltId.matches(id) -> {
            val (loader, version, minecraft) = fabricOrQuiltId.matchEntire(id)!!.destructured
            InstalledVersion(minecraft, if (loader.equals("fabric", true)) "Fabric" else "Quilt", version)
        }
        forgeOrOptifineId.matches(id) -> {
            val (minecraft, loader, version) = forgeOrOptifineId.matchEntire(id)!!.destructured
            InstalledVersion(minecraft, if (loader.equals("forge", true)) "Forge" else "OptiFine", version)
        }
        else -> InstalledVersion(id)
    }
    val json = runCatching {
        File(Tools.DIR_HOME_VERSION, "$id/$id.json").reader().use { JsonParser.parseReader(it).asJsonObject }
    }.getOrNull() ?: return fallback
    val minecraft = json.str("inheritsFrom").ifBlank { fallback.minecraft }
    val components = json.array("libraries").mapNotNull {
        if (!it.isJsonObject) return@mapNotNull null
        val coordinate = it.asJsonObject.str("name")
        val loader = loaderCoordinates[coordinate.substringBeforeLast(':')] ?: return@mapNotNull null
        loader to coordinate.substringAfterLast(':')
    }
    val component = components.firstOrNull { it.first == fallback.loader } ?: components.firstOrNull()
        ?: return fallback.copy(minecraft = minecraft)
    return InstalledVersion(minecraft, component.first, component.second.removePrefix("$minecraft-"))
}
