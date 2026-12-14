package net.kdt.pojavlaunch.fragments

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.*
import java.security.MessageDigest
import java.util.zip.ZipFile

internal data class LocalMod(
    val file: File, val title: String = file.name.removeSuffix(".disabled").removeSuffix(".jar"),
    val version: String = "", val ids: Set<String> = emptySet(), val loaders: Set<String> = emptySet(),
    val needs: Set<String> = emptySet(), val game: String = "", val logo: String = "", val invalid: Boolean = false,
    val bundled: Set<String> = emptySet()
) {
    val enabled get() = file.name.endsWith(".jar", true)
    fun issues(counts: Map<String,Int>, loader: String, mc: String): List<String> {
        val warnings = mutableListOf<String>()
        if (invalid) warnings.add("JAR 无法读取")
        if (loader.isNotBlank() && loaders.isNotEmpty() && loader !in loaders &&
            !(loader=="Quilt" && "Fabric" in loaders)) warnings.add("适用 " + loaders.joinToString())
        if (mc.isNotEmpty() && !matchesGame(game, mc)) warnings.add("需要 MC $game")
        if (enabled) {
            val provided = counts.keys + bundled
            val missing = needs - provided - setOf("minecraft","java","forge","neoforge","fabricloader","quilt_loader","fabric-loader")
            if (missing.isNotEmpty()) warnings.add("缺少 " + missing.joinToString())
            if (ids.any { (counts[it] ?: 0)>1 }) warnings.add("模组 ID 重复")
        }
        return warnings
    }
}

internal fun matchesGame(range: String, mc: String): Boolean {
    if (!mc.matches(Regex("[0-9.]+"))) return true
    fun number(v: String) = v.split('.').foldIndexed(0L) { i, n, part ->
        n + (part.toLongOrNull() ?: 0) * listOf(1000000,1000,1).getOrElse(i) { 0 }
    }
    val current = number(mc)
    val r = range.trim()
    if (r.matches(Regex("""\d+(\.\d+){1,2}"""))) return number(r)==current
    if (r.endsWith(".x") || r.endsWith(".*")) return mc.startsWith(r.dropLast(1))
    if (r.startsWith("[") || r.startsWith("(")) {
        val bounds = r.drop(1).dropLast(1).split(',').map { it.trim() }
        if (bounds.size == 1) return bounds.first() == mc
        if (bounds.size != 2) return true
        return (bounds[0].isEmpty() || if (r.first()=='[') current>=number(bounds[0]) else current>number(bounds[0])) &&
            (bounds[1].isEmpty() || if (r.last()==']') current<=number(bounds[1]) else current<number(bounds[1]))
    }
    if (r.contains("||")) return r.split("||").any { matchesGame(it, mc) }
    return r.split(" ").all {
        val m = Regex("""(>=|<=|>|<|=)([0-9.]+)""").matchEntire(it) ?: return@all true
        val n = number(m.groupValues[2])
        when(m.groupValues[1]) { ">=" -> current>=n; "<=" -> current<=n; ">" -> current>n; "<" -> current<n; else -> current==n }
    }
}

internal fun JsonObject.str(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
internal fun JsonObject.array(key: String) = get(key)?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()
internal fun InputStream.bounded(limit: Int): ByteArray {
    val buffer = ByteArray(16384)
    val output = ByteArrayOutputStream()
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        if (output.size()+n > limit) throw IOException("文件过大")
        output.write(buffer,0,n)
    }
    return output.toByteArray()
}

internal object ModFiles {
    private fun ZipFile.content(path: String): String? {
        val entry = getEntry(path) ?: return null
        return getInputStream(entry).use { String(it.bounded(1024*1024), Charsets.UTF_8) }
    }
    @JvmOverloads fun read(file: File, mc: String = ""): LocalMod = try {
        ZipFile(file).use { zip ->
            val ids = linkedSetOf<String>()
            val needs = linkedSetOf<String>()
            val loaders = linkedSetOf<String>()
            var title = ""
            var version = ""
            var logo = ""
            var game = ""
            for ((path,loader) in mapOf("fabric.mod.json" to "Fabric","quilt.mod.json" to "Quilt")) {
                val json = zip.content(path) ?: continue
                val root = JsonParser.parseString(json).asJsonObject
                val mod = root.getAsJsonObject("quilt_loader") ?: root
                val meta = mod.getAsJsonObject("metadata") ?: mod
                loaders.add(loader)
                title = meta.str("name").ifBlank { mod.str("id") }
                version = mod.str("version")
                ids.add(mod.str("id"))
                mod.array("provides").forEach { ids.add(if(it.isJsonPrimitive) it.asString else it.asJsonObject.str("id")) }
                logo = meta.str("icon")
                if (meta.get("icon")?.isJsonObject == true)
                    logo = meta.getAsJsonObject("icon").entrySet().firstOrNull()?.value?.asString.orEmpty()
                val deps = mod.get("depends")
                if (deps?.isJsonObject==true) {
                    needs.addAll(deps.asJsonObject.keySet())
                    game = deps.asJsonObject.str("minecraft")
                } else for (item in mod.array("depends")) {
                    if (item.isJsonPrimitive) needs.add(item.asString)
                    if (item.isJsonObject && item.asJsonObject.str("optional")!="true") {
                        val dep = item.asJsonObject
                        needs.add(dep.str("id"))
                        if (dep.str("id")=="minecraft") game = dep.str("versions")
                    }
                }
            }
            for ((path,loader) in mapOf("META-INF/mods.toml" to "Forge","META-INF/neoforge.mods.toml" to "NeoForge")) {
                val text = zip.content(path) ?: continue
                val headers = Regex("""(?m)^\s*\[\[([^\]]+)]]""").findAll(text).toList()
                loaders.add(loader)
                headers.forEachIndexed { i, header ->
                    val section = header.groupValues[1].trim()
                    val block = text.substring(header.range.last+1,headers.getOrNull(i+1)?.range?.first ?: text.length)
                    val fields = Regex("""(?m)^\s*(\w+)\s*=\s*["']?([^"'\r\n#]+)""").findAll(block)
                        .associate { it.groupValues[1] to it.groupValues[2].trim() }
                    val id = fields["modId"].orEmpty()
                    if (section=="mods") {
                        ids.add(id)
                        if (title.isBlank()) {
                            title = fields["displayName"] ?: id
                            version = fields["version"].orEmpty()
                            logo = fields["logoFile"].orEmpty()
                        }
                    } else if (section.startsWith("dependencies.") && fields["mandatory"]!="false" &&
                        fields["side"]!="SERVER" && fields["type"] in listOf(null,"required")) {
                        needs.add(id)
                        if (id=="minecraft") game=fields["versionRange"].orEmpty()
                    }
                }
                if ("neoforge" in needs && loader=="Forge") { loaders.remove("Forge"); loaders.add("NeoForge") }
            }
            // Kotlin for Forge is a language provider containing nested libraries.
            if (ids.isEmpty() && zip.entries().asSequence().any {
                    it.name.startsWith("META-INF/jarjar/thedarkcolour.kffmod-") && it.name.endsWith(".jar")
                }) {
                ids.add("kotlinforforge")
                title = "Kotlin for Forge"
                loaders.addAll(listOf("Forge", "NeoForge"))
            }
            if (loaders.isEmpty()) zip.content("mcmod.info")?.let {
                val json = JsonParser.parseString(it)
                val info = (if (json.isJsonArray) json.asJsonArray.first() else json.asJsonObject.array("modList").first()).asJsonObject
                ids.add(info.str("modid")); title=info.str("name"); version=info.str("version")
                logo=info.str("logoFile"); game=info.str("mcversion"); loaders.add("Forge")
            }
            if (version.startsWith("$")) version = zip.content("META-INF/MANIFEST.MF")?.lineSequence()
                ?.firstOrNull { it.startsWith("Implementation-Version:") }?.substringAfter(':')?.trim().orEmpty()
            val bundled = if (zip.entries().asSequence().any { it.name.endsWith(".jar",true) })
                try { NestedMods(mc,loaders).providers(zip) } catch (_: Exception) { emptySet() }
            else emptySet()
            LocalMod(file,title.ifBlank { LocalMod(file).title },version,ids-"",loaders,needs-"",game,logo,
                bundled=bundled - ids)
        }
    } catch (_: Exception) { LocalMod(file,invalid=true) }

    fun dependencyCounts(mods: List<LocalMod>): Map<String,Int> {
        val active = mods.filter { it.enabled && !it.invalid }
        val counts = active.flatMap { it.ids }.groupingBy { it }.eachCount().toMutableMap()
        // Shared bundled libraries satisfy dependencies without duplicating standalone mods.
        active.forEach { mod -> mod.bundled.forEach { counts.getOrPut(it) { 1 } } }
        return counts
    }

    @JvmOverloads fun scan(dir: File, mc: String = ""): List<LocalMod> {
        if (!dir.exists()) return emptyList()
        val files = dir.listFiles() ?: throw IOException("无法读取模组目录")
        return files.filter { it.isFile && (it.name.endsWith(".jar",true) || it.name.endsWith(".jar.disabled",true)) }
            .map { read(it,mc) }.sortedBy { it.title.lowercase() }
    }

    fun toggle(mod: LocalMod) {
        val target = File(mod.file.parentFile, if(mod.enabled) mod.file.name+".disabled" else mod.file.name.dropLast(9))
        if (target.exists() || !mod.file.renameTo(target)) throw IOException("切换失败，请检查同名文件")
    }

    fun digest(file: File, algorithm: String): String {
        val hash = MessageDigest.getInstance(algorithm)
        file.inputStream().use {
            val buf=ByteArray(65536)
            while(true) {
                val n=it.read(buf)
                if(n<0) break
                hash.update(buf,0,n)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    @Synchronized fun install(dir: File, name: String, stream: InputStream, sha: String? = null,
                              replace: LocalMod? = null, original: String? = null): File {
        require(name.endsWith(".jar",true) && name==File(name).name && '\\' !in name && !name.startsWith(".")) { "请选择 .jar 文件" }
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("无法创建模组目录")
        val dest = File(dir,name + if (replace?.enabled==false) ".disabled" else "")
        if (listOf(File(dir,name),File(dir,"$name.disabled")).any { it.exists() && it!=replace?.file })
            throw IOException("已存在同名模组 $name")
        val temp = File.createTempFile(".import-", ".part", dir)
        try {
            temp.outputStream().use { out ->
                val buf=ByteArray(65536)
                var total=0L
                while(true) {
                    val n=stream.read(buf)
                    if(n<0) break
                    total+=n
                    if(total>536870912) throw IOException("JAR 超过 512 MB")
                    out.write(buf,0,n)
                }
            }
            if(sha!=null && !digest(temp,if(sha.length==128) "SHA-512" else "SHA-1").equals(sha,true))
                throw IOException("下载校验失败")
            val mod=read(temp)
            if(mod.invalid || mod.ids.isEmpty()) throw IOException("无法识别模组 $name")
            if (replace!=null) {
                if (replace.file.parentFile!=dir || digest(replace.file,"SHA-1")!=original ||
                    replace.ids.intersect(mod.ids).isEmpty()) throw IOException("更新目标已变化")
                val backup = File(dir,".backup")
                if (!backup.isDirectory && !backup.mkdir()) throw IOException("无法备份")
                val old=File(backup,System.currentTimeMillis().toString()+"-"+replace.file.name)
                if(!replace.file.renameTo(old)) throw IOException("备份失败")
                if (!temp.renameTo(dest)) {
                    if(!old.renameTo(replace.file)) throw IOException("恢复失败，原文件在 " + old.path)
                    throw IOException("更新失败")
                }
            } else if (!temp.renameTo(dest)) throw IOException("导入失败")
            return dest
        } finally { temp.delete() }
    }
}
