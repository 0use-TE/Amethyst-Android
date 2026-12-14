package net.kdt.pojavlaunch.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import com.kdt.mcgui.mcAccountSpinner
import kotlinx.coroutines.*
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.authenticator.ExternalAuth
import net.kdt.pojavlaunch.authenticator.Yggdrasil
import java.util.Locale

class ExternalLoginFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) = screen {
        SubPage(this, tr("第三方认证", "Third-party login")) { Login() }
    }

    @Composable private fun Login() {
        val ctx = requireContext().applicationContext
        val prefs = remember { ctx.getSharedPreferences("external_login", 0) }
        var saved by remember { mutableStateOf(prefs.getStringSet("urls", emptySet()).orEmpty().toSortedSet()) }
        var address by remember { mutableStateOf("") }
        var server by remember { mutableStateOf<Yggdrasil.Server?>(null) }
        var session by remember { mutableStateOf<Yggdrasil.Session?>(null) }
        var user by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        val zh = Locale.getDefault().language == "zh"
        fun update(values: Set<String>) {
            saved = values.toSortedSet()
            prefs.edit().putStringSet("urls", saved).apply()
        }
        fun submit(action: suspend () -> Unit) {
            if (busy) return
            busy = true
            error = ""
            scope.launch {
                try {
                    action()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = when {
                        e is Yggdrasil.Failure && e.status == 429 ->
                            if (zh) "请求过于频繁，请稍后重试" else "Too many requests. Try later."
                        server == null ->
                            if (zh) "无法读取认证信息，请检查 HTTPS 地址、证书和网络" else "Check the HTTPS API address, certificate and network."
                        e is Yggdrasil.Failure && e.status in listOf(401, 403) ->
                            if (zh) "认证失败，请检查账号和密码" else "Sign-in failed. Check your credentials."
                        else -> if (zh) "操作失败，请检查网络和认证服务后重试" else "Check the network and authentication service."
                    }
                } finally {
                    busy = false
                }
            }
        }
        fun connect(url: String) = submit {
            val result = withContext(Dispatchers.IO) { Yggdrasil.discover(url, true) }
            server = result
            address = result.url
            update(saved + result.url)
        }
        suspend fun finish(target: Yggdrasil.Server, result: Yggdrasil.Session) {
            if (result.selected == null) {
                if (result.roles.isEmpty()) {
                    error = if (zh) "请先在认证网站创建游戏角色" else "Create a character on the server first."
                } else session = result
                return
            }
            val login = user.trim()
            val key = withContext(Dispatchers.IO) { ExternalAuth.store(ctx, target, login, result) }
            val host = requireActivity()
            host.findViewById<mcAccountSpinner>(R.id.account_spinner).selectSavedAccount(key)
            Tools.backToMainMenu(host)
        }

        val target = server
        if (target == null) {
            OutlinedTextField(address, { address = it; error = "" }, Modifier.fillMaxWidth(),
                enabled = !busy, singleLine = true, shape = shape,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                label = { Text(tr("认证服务器 API 地址", "Authentication API URL")) },
                placeholder = { Text("https://") })
            Button(onClick = { connect(address) }, enabled = !busy && address.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = shape) {
                Text(tr("添加服务器", "Add server"))
            }
            if (saved.isNotEmpty()) Text(tr("已添加的服务器", "Saved servers"), color = palette.primary)
            saved.forEach { url ->
                Surface(color = palette.surface, shape = shape) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = !busy, onClick = { connect(url) }, modifier = Modifier.weight(1f)) { Text(url) }
                        IconButton(enabled = !busy, onClick = { update(saved - url) }) {
                            Icon(Icons.Default.Delete, tr("移除地址", "Remove address"))
                        }
                    }
                }
            }
        } else {
            Surface(color = palette.surface, shape = shape) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(target.name, maxLines = 2, style = MaterialTheme.typography.titleMedium)
                        Text(target.url, color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(enabled = !busy, onClick = {
                        server = null; session = null; password = ""; user = ""; error = ""; address = ""
                    }) { Text(tr("切换", "Change")) }
                }
            }
            val pending = session
            if (pending == null) {
                OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), enabled = !busy,
                    singleLine = true, shape = shape, label = { Text(tr("账号或邮箱", "Username or email")) })
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), enabled = !busy,
                    singleLine = true, shape = shape, label = { Text(tr("密码", "Password")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation())
                Button(onClick = {
                    val login = user.trim()
                    val secret = password
                    password = ""
                    submit {
                        val result = withContext(Dispatchers.IO) { Yggdrasil.login(target.url, login, secret) }
                        finish(target, result)
                    }
                }, enabled = !busy && user.isNotBlank() && password.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = shape) {
                    Text(tr("登录", "Sign in"))
                }
            } else {
                Text(tr("选择角色", "Choose character"), color = palette.primary)
                pending.roles.forEach { role ->
                    FilledTonalButton(onClick = {
                        submit { finish(target, withContext(Dispatchers.IO) { pending.select(role) }) }
                    }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = shape) {
                        Text(role.name)
                    }
                }
                TextButton(enabled = !busy, onClick = { session = null; error = "" }) { Text(tr("重新登录", "Sign in again")) }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(error, color = palette.error)
    }
}
