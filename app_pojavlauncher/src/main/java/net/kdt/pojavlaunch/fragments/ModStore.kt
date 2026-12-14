package net.kdt.pojavlaunch.fragments

import com.google.gson.*
import java.io.*
import java.net.*

internal data class Project(val id: String, val title: String, val summary: String)
internal data class Release(val name: String, val url: String, val hash: String, val deps: List<String>,
                            val date: String, val version: String, val channel:String="")
internal data class Update(val mod: LocalMod, val release: Release, val sha1: String)

internal class ModStore(private val loader: String, private val mc: String, private val cf: String = "") {
    private val mr = "https://api.modrinth.com/v2"
    private val curse = "https://api.curseforge.com/v1"
    private val loaderId = mapOf("Fabric" to 4,"Forge" to 1,"NeoForge" to 6,"Quilt" to 5)[loader]
    private fun enc(value: String) = URLEncoder.encode(value,"UTF-8")
    private val versions get() = enc(Gson().toJson(listOf(mc)))
    private val loaders get() = enc(Gson().toJson(listOf(loader.lowercase())))
    private fun <T> request(link: String, body: String? = null, read: (InputStream)->T): T {
        val url=URL(link)
        require(url.protocol=="https")
        val conn=url.openConnection() as HttpURLConnection
        try {
            conn.connectTimeout=12000
            conn.readTimeout=30000
            conn.setRequestProperty("User-Agent","Amethyst-Android/1.0 (Android launcher)")
            if(url.host=="api.curseforge.com") {
                conn.instanceFollowRedirects=false
                conn.setRequestProperty("x-api-key",cf)
            }
            if(body!=null) {
                conn.requestMethod="POST"
                conn.doOutput=true
                conn.setRequestProperty("Content-Type","application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            if (conn.responseCode !in 200..299) throw IOException(url.host+" · HTTP "+conn.responseCode)
            return conn.inputStream.use(read)
        } finally { conn.disconnect() }
    }
    private fun api(url: String, body: String?=null) = request(url,body) {
        JsonParser.parseString(String(it.bounded(16*1024*1024),Charsets.UTF_8))
    }

    fun search(query: String, page: Int): List<Project> {
        val q=enc(query.trim())
        if(cf.isNotEmpty()) {
            val data=api("$curse/mods/search?gameId=432&classId=6&gameVersion="+enc(mc)+
                "&modLoaderType=$loaderId&searchFilter=$q&pageSize=20&index="+page*20).asJsonObject
            return data.array("data").map { it.asJsonObject.run { Project(str("id"),str("name"),str("summary")) } }
        }
        val facets=Gson().toJson(listOf(listOf("project_type:mod"),listOf("versions:$mc"),listOf("categories:"+loader.lowercase())))
        return api("$mr/search?query=$q&limit=20&offset="+page*20+"&facets="+enc(facets)).asJsonObject.array("hits")
            .map { it.asJsonObject.run { Project(str("project_id"),str("title"),str("description")) } }
    }

    private fun release(json: JsonObject): Release? {
        val files=json.array("files").map { it.asJsonObject }.filter { it.str("filename").endsWith(".jar",true) }
        val file=files.firstOrNull { it.str("primary")=="true" } ?: files.firstOrNull() ?: return null
        val deps=json.array("dependencies").map { it.asJsonObject }.filter { it.str("dependency_type")=="required" }
            .map { it.str("project_id").ifBlank { it.str("version_id") } }.filter { it.isNotBlank() }
        return Release(file.str("filename"),file.str("url"),file.getAsJsonObject("hashes").str("sha512"),
            deps,json.str("date_published"),json.str("version_number"),json.str("version_type"))
    }

    fun releases(id: String): List<Release> {
        if(cf.isEmpty()) return api("$mr/project/"+enc(id)+"/version?loaders=$loaders&game_versions=$versions")
            .asJsonArray.mapNotNull { release(it.asJsonObject) }.sortedByDescending { it.date }
        val files=api("$curse/mods/"+enc(id)+"/files?gameVersion="+enc(mc)+"&modLoaderType=$loaderId&pageSize=50")
        return files.asJsonObject.array("data").mapNotNull { element ->
            val f=element.asJsonObject
            val url=f.str("downloadUrl")
            val hash=f.array("hashes").map { it.asJsonObject }.firstOrNull { it.str("algo")=="1" }?.str("value")
            if (url.isEmpty() || hash==null || !f.str("fileName").endsWith(".jar",true)) return@mapNotNull null
            Release(f.str("fileName"),url,hash,f.array("dependencies").map { it.asJsonObject }
                .filter { it.str("relationType")=="3" }.map { it.str("modId") }, f.str("fileDate"), f.str("displayName"))
        }.sortedByDescending { it.date }
    }

    fun download(dir: File, item: Release, update: Update?=null) {
        val host=URL(item.url).host
        require(host=="cdn.modrinth.com" || host.endsWith(".forgecdn.net")) { "不支持此文件来源" }
        request(item.url) { ModFiles.install(dir,item.name,it,item.hash,update?.mod,update?.sha1) }
    }

    fun updates(mods: List<LocalMod>): Pair<List<Update>,Int> {
        val result=mutableListOf<Update>()
        var matched=0
        mods.filterNot { it.invalid }.chunked(40).forEach { batch ->
            val hashes=batch.groupBy { ModFiles.digest(it.file,"SHA-1") }
            val request=JsonObject().apply {
                addProperty("algorithm","sha1")
                add("hashes",Gson().toJsonTree(hashes.keys))
            }
            val current=api("$mr/version_files",request.toString()).asJsonObject
            request.add("loaders",Gson().toJsonTree(listOf(loader.lowercase())))
            request.add("game_versions",Gson().toJsonTree(listOf(mc)))
            request.add("version_types",Gson().toJsonTree(listOf("release")))
            val latest=api("$mr/version_files/update",request.toString()).asJsonObject
            for ((hash,files) in hashes) {
                val before=current.getAsJsonObject(hash) ?: continue
                matched+=files.size
                val after=latest.getAsJsonObject(hash) ?: continue
                if(after.str("project_id")!=before.str("project_id") || after.str("date_published")<=before.str("date_published")) continue
                val next=release(after) ?: continue
                files.forEach { result.add(Update(it,next,hash)) }
            }
        }
        return result to matched
    }
}
