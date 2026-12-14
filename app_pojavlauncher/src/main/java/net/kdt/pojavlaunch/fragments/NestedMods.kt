package net.kdt.pojavlaunch.fragments

import com.google.gson.JsonParser
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/** Scan bundled providers without loading classes or extracting paths onto disk. */
internal class NestedMods(private val mc: String, private val loaders: Set<String>) {
    private val manifests = setOf("fabric.mod.json", "quilt.mod.json", "META-INF/mods.toml",
        "META-INF/neoforge.mods.toml", "META-INF/jarjar/metadata.json",
        "META-INF/jars/multijar-neoforge-manifest.json", "META-INF/jars/multijar-forge-manifest.json")
    private fun applicable(path: String) = when (path) {
        "fabric.mod.json" -> "Fabric" in loaders || "Quilt" in loaders
        "quilt.mod.json" -> "Quilt" in loaders
        "META-INF/mods.toml" -> "Forge" in loaders || "NeoForge" in loaders
        "META-INF/neoforge.mods.toml" -> "NeoForge" in loaders
        else -> true
    } || loaders.isEmpty()

    private var remaining = 96 * 1024 * 1024
    private var entries = 40000
    private var archives = 256
    private val buffer = ByteArray(16384)

    private fun paths(meta: Map<String,String>, names: Collection<String>): Set<String> {
        val paths = linkedSetOf<String>()
        var declared = false
        for ((name, text) in meta) {
            if (!name.endsWith(".json")) continue
            val root = JsonParser.parseString(text).asJsonObject
            val mod = root.getAsJsonObject("quilt_loader") ?: root
            if (mod.has("jars") || mod.has("rules")) declared = true
            for (jar in mod.array("jars")) {
                paths += if (jar.isJsonPrimitive) jar.asString else jar.asJsonObject.run {
                    str("file").ifEmpty { str("path") }
                }
            }
            for (rule in mod.array("rules").map { it.asJsonObject }) {
                if (mc.isNotBlank() && rule.array("require").any {
                        it.asJsonObject.str("modid") == "minecraft" &&
                            !matchesGame(it.asJsonObject.str("versionRange"), mc)
                    }) continue
                rule.array("jars").forEach { paths += it.asString }
            }
        }
        if (!declared) paths += names.filter { it.startsWith("META-INF/jars/") || it.startsWith("META-INF/jarjar/") }
        return paths.filterTo(linkedSetOf()) { it.endsWith(".jar", true) }
    }

    fun providers(zip: ZipFile): Set<String> {
        val meta = manifests.filter(::applicable).mapNotNull { name ->
            val entry = zip.getEntry(name) ?: return@mapNotNull null
            name to zip.getInputStream(entry).use { it.bounded(1024*1024).toString(Charsets.UTF_8) }
        }.toMap()
        val names = zip.entries().asSequence().map { it.name }.filter { it.endsWith(".jar", true) }.toList()
        val result = linkedSetOf<String>()
        for (path in paths(meta, names)) {
            if (remaining <= 0 || entries <= 0 || archives <= 0) break
            val entry = zip.getEntry(path) ?: continue
            if (entry.size !in 1L..remaining.toLong()) continue
            remaining -= entry.size.toInt()
            // A damaged optional child must not invalidate the outer mod.
            try { zip.getInputStream(entry).buffered().use { result += read(it, 1) } } catch (_: Exception) { continue }
        }
        return result
    }

    private fun read(stream: InputStream, depth: Int): Set<String> {
        if (--archives < 0) throw IOException("Nested archive limit")
        val meta = mutableMapOf<String,String>()
        val children = mutableMapOf<String,Set<String>>()
        // Nested streams share the parent entry. Closing a child must not close its siblings.
        ZipInputStream(object : FilterInputStream(stream) { override fun close() {} }).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (--entries < 0) throw IOException("Nested entry limit")
                val input = object : FilterInputStream(zip) {
                    override fun read(b: ByteArray) = read(b, 0, b.size)
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        val n = super.read(b, off, len)
                        if (n > 0) remaining -= n
                        if (remaining < 0) throw IOException("Nested data limit")
                        return n
                    }
                }
                if (entry.name in manifests && applicable(entry.name))
                    meta[entry.name] = input.bounded(1024*1024).toString(Charsets.UTF_8)
                else if (depth < 3 && entry.name.endsWith(".jar", true))
                    children[entry.name] = read(input, depth + 1)
                // Explicitly drain through the budget instead of ZipInputStream.closeEntry().
                while (input.read(buffer) != -1) { }
            }
        }
        val ids = linkedSetOf<String>()
        for ((path, text) in meta) {
            if (path == "fabric.mod.json" || path == "quilt.mod.json") {
                val root = JsonParser.parseString(text).asJsonObject
                val mod = root.getAsJsonObject("quilt_loader") ?: root
                ids += mod.str("id")
                for (item in mod.array("provides"))
                    ids += if (item.isJsonPrimitive) item.asString else item.asJsonObject.str("id")
            } else if (path.endsWith(".toml")) {
                var inMod = false
                for (line in text.lineSequence()) {
                    if (line.trimStart().startsWith("[")) inMod = line.substringBefore('#').trim() == "[[mods]]"
                    if (inMod) modId.find(line)?.let { ids += it.groupValues[1] }
                }
            }
        }
        for (path in paths(meta, children.keys)) children[path]?.let { ids += it }
        return ids - ""
    }

    companion object {
        private val modId = Regex("""^\s*modId\s*=\s*["']([^"']+)["']""")
    }
}
