package net.kdt.pojavlaunch.authenticator

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.value.MinecraftAccount
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

object ExternalAuth {
    private const val AGENT = "authlib-injector-1.2.8.jar"
    // https://authlib-injector.yushi.moe/artifact/56/authlib-injector-1.2.8.jar
    private const val SHA256 = "9c7f4343e6c82034958ffb48c14a2cb0c85928be7283103ce17da00c6d5a7b10"

    private fun tokens(ctx: Context, key: String): AtomicFile {
        require(key.matches(Regex("ygg-[a-f0-9]{64}")))
        return AtomicFile(File(ctx.noBackupFilesDir, key))
    }

    private fun write(file: AtomicFile, bytes: ByteArray) {
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    @JvmStatic fun forget(ctx: Context, key: String) {
        if (key.matches(Regex("ygg-[a-f0-9]{64}"))) tokens(ctx, key).delete()
    }

    fun store(ctx: Context, server: Yggdrasil.Server, user: String, session: Yggdrasil.Session): String {
        require(server.url == session.url)
        val role = requireNotNull(session.selected)
        val key = Yggdrasil.key(server.url, user, role.id)
        val account = MinecraftAccount().apply {
            username = role.name
            profileId = role.id
            authServer = server.url
            authName = server.name
            authKey = key
        }
        persist(ctx, account, session)
        return key
    }

    private fun persist(ctx: Context, account: MinecraftAccount, session: Yggdrasil.Session) {
        val json = JSONObject().put("access", session.access).put("client", session.client)
            .put("url", session.url).put("profile", session.selected.id)
        write(tokens(ctx, account.authKey), json.toString().toByteArray())
        // The normal account index never contains external credentials.
        val index = File(Tools.DIR_ACCOUNT_NEW, account.authKey + ".json")
        write(AtomicFile(index), Tools.GLOBAL_GSON.toJson(account).toByteArray())
    }

    // Called on the game worker, before Minecraft arguments are expanded.
    @JvmStatic fun prepare(ctx: Context, account: MinecraftAccount): List<String> {
        val zh = Locale.getDefault().language == "zh"
        val expired = if (zh) "第三方登录已失效，请在账号页重新添加此账号" else "Session expired. Add this account again."
        val tokenFile = tokens(ctx, account.authKey)
        if (!tokenFile.baseFile.exists()) throw IOException(expired)
        val cached = JSONObject(String(tokenFile.readFully(), Charsets.UTF_8))
        if (cached.getString("url") != account.authServer || cached.getString("profile") != account.profileId)
            throw IOException(expired)
        val server = Yggdrasil.discover(account.authServer, false)
        val renewed = try {
            Yggdrasil.renewIfNeeded(server.url, cached.getString("access"), cached.getString("client"), account.profileId)
        } catch (failure: Yggdrasil.Failure) {
            if (failure.status == 401 || failure.status == 403) throw IOException(expired)
            throw failure
        }
        if (renewed != null) {
            account.username = renewed.selected.name
            account.authName = server.name
            persist(ctx, account, renewed)
        }
        account.accessToken = renewed?.access ?: cached.getString("access")
        val jar = File(ctx.codeCacheDir, AGENT)
        if (!jar.exists() || Yggdrasil.digest(jar.readBytes()) != SHA256) {
            val bundled = ctx.assets.open(AGENT).use { it.readBytes() }
            if (Yggdrasil.digest(bundled) != SHA256) throw IOException("Invalid authlib-injector checksum")
            write(AtomicFile(jar), bundled)
        }
        val metadata = Base64.encodeToString(server.metadata.toByteArray(), Base64.NO_WRAP)
        return listOf("-Dauthlibinjector.yggdrasil.prefetched=" + metadata, "-javaagent:" + jar.absolutePath + "=" + server.url)
    }
}
