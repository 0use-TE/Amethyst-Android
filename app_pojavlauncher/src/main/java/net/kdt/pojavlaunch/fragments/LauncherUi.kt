package net.kdt.pojavlaunch.fragments

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.fragment.app.Fragment
import com.kdt.mcgui.ProgressLayout
import net.kdt.pojavlaunch.progresskeeper.ProgressListener
import com.kdt.mcgui.mcAccountSpinner
import com.kdt.mcgui.mcVersionSpinner
import net.kdt.pojavlaunch.*
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.value.MinecraftAccount
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import net.kdt.pojavlaunch.progresskeeper.TaskCountListener
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile

private val accent = Color(0xff6845cb)
internal val shape = RoundedCornerShape(18.dp)
internal val palette @Composable get() = MaterialTheme.colorScheme
@Composable internal fun tr(zh: String, en: String) =
    if (LocalConfiguration.current.locale.language == "zh") zh else en

@Composable internal fun Theme(body: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary=Color(0xffc9b6ff), background=Color(0xff161522), surface=Color(0xff211f30),
        onSurface=Color(0xfff6f3ff), onSurfaceVariant=Color(0xffbbb6d0), secondaryContainer=Color(0xff393153)
    ) else lightColorScheme(
        primary=accent, background=Color(0xfff4f5fa), surface=Color.White,
        onSurface=Color(0xff212036), onSurfaceVariant=Color(0xff696780), secondaryContainer=Color(0xffede8ff)
    )
    MaterialTheme(colorScheme=colors) { CompositionLocalProvider(LocalContentColor provides colors.onSurface, content=body) }
}

internal fun Fragment.screen(body: @Composable () -> Unit) = ComposeView(requireContext()).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent { Theme(body) }
}
internal fun Fragment.go(type: Class<out Fragment>, tag: String, args: Bundle?=null) =
    Tools.swapFragment(requireActivity(),type,tag,args)

class LauncherUi {
    private var page by mutableIntStateOf(0)
    fun returnHome(): Boolean {
        if (page==0) return false
        page=0
        return true
    }

    fun home(f: MainMenuFragment, versions: mcVersionSpinner): View {
        val host=f.requireActivity()
        val accounts=host.findViewById<mcAccountSpinner>(R.id.account_spinner)
        return f.screen {
            val updates = rememberGitHubUpdates(host)
            var revision by remember { mutableIntStateOf(0) }
            DisposableEffect(accounts) {
                val observer=View.OnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
                    revision++
                }
                accounts.addOnLayoutChangeListener(observer)
                onDispose { accounts.removeOnLayoutChangeListener(observer) }
            }
            var busy by remember { mutableStateOf(ProgressKeeper.getTaskCount()>0) }
            DisposableEffect(Unit) {
                val listener=TaskCountListener { count -> accounts.post { busy=count>0 } }
                ProgressKeeper.addTaskCountListener(listener)
                onDispose { ProgressKeeper.removeTaskCountListener(listener) }
            }
            val names=remember(revision,page) { (1 until accounts.count).map { accounts.getItemAtPosition(it).toString() } }
            val external=remember(names,revision) {
                names.filter { it.startsWith("ygg-") }.associateWith { MinecraftAccount.load(it) }
            }
            val current=remember(revision,page) { accounts.selectedAccount }
            val adapter=versions.profileAdapter
            DisposableEffect(adapter) {
                val observer = object : android.database.DataSetObserver() {
                    override fun onChanged() { revision++ }
                }
                adapter.registerDataSetObserver(observer)
                onDispose { adapter.unregisterDataSetObserver(observer) }
            }
            val prefs=LauncherPreferences.DEFAULT_PREF
            val active=remember(revision,page) { prefs.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE,"") }
            val profiles=LauncherProfiles.mainProfileJson.profiles
            val ids=(0 until adapter.count).mapNotNull { adapter.getItem(it) as? String }
            val accountName=current?.username ?: tr("添加账号","Add account")
            val kind=when { current==null -> tr("选择登录方式","Sign in")
                current.isExternal -> current.authName + " · " + android.net.Uri.parse(current.authServer).authority
                current.isLocal -> tr("离线账号","Offline")
                current.isDemo -> tr("试玩账号","Demo")
                else -> tr("微软账号","Microsoft") }
            val addAccount={ f.go(SelectAuthFragment::class.java,SelectAuthFragment.TAG) }
            val addVersion={ f.go(ProfileTypeSelectFragment::class.java,ProfileTypeSelectFragment.TAG) }
            val settings={ f.go(LauncherPreferenceFragment::class.java,LauncherActivity.SETTING_FRAGMENT_TAG) }
            val profile=profiles[active]
            val version=versionLabel(profile?.lastVersionId)
            val loader=versionInfo(profile?.lastVersionId)?.loaderBadge()
            val who={ if(names.isEmpty()) addAccount() else page=3 }
            val which={ if(ids.isEmpty()) addVersion() else page=1 }
            val titles=listOf(tr("首页","Home"),tr("版本","Versions"),tr("模组","Mods"),tr("账号","Accounts"),tr("工具","Tools"))
            val icons=listOf(Icons.Default.Home,Icons.Default.List,Icons.Default.Star,Icons.Default.Person,Icons.Default.Build)
            var remove by remember { mutableStateOf<String?>(null) }
            remove?.let { name ->
                AlertDialog(onDismissRequest={remove=null}, title={Text(tr("移除账号？","Remove account?"))},
                    text={Text(external[name]?.let { it.username + "\n" + it.authServer } ?: name)},confirmButton={TextButton(onClick={
                        val i=names.indexOf(name)
                        if(i>=0) accounts.removeAccount(i+1)
                        revision++;remove=null
                    }){Text(tr("移除","Remove"),color=palette.error)}},
                    dismissButton={TextButton(onClick={remove=null}){Text(tr("取消","Cancel"))}})
            }
            BoxWithConstraints(Modifier.fillMaxSize().background(palette.background).displayCutoutPadding()) {
                val rail=maxWidth>=600.dp
                val full=maxWidth>=870.dp && maxHeight>=440.dp
                val short=maxHeight<440.dp
                val phone=!rail && !short
                val pad=if(full)32.dp else if(short)12.dp else 18.dp
                Row(Modifier.fillMaxSize()) {
                    if(rail) Column(Modifier.width(if(full)194.dp else 78.dp).fillMaxHeight().background(palette.surface)
                        .verticalScroll(rememberScrollState()).padding(horizontal=10.dp,vertical=if(short)8.dp else 20.dp),
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        Brand(full)
                        Spacer(Modifier.height(if(short)8.dp else 28.dp))
                        titles.forEachIndexed { i,t -> Nav(t,icons[i],i==page,full){page=i} }
                        Spacer(Modifier.height(if(short)4.dp else 24.dp))
                        Nav(tr("设置","Settings"),Icons.Default.Settings,false,full,settings)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(),horizontalAlignment=Alignment.CenterHorizontally) {
                        if(!rail) Row(Modifier.fillMaxWidth().padding(horizontal=pad).height(56.dp),
                            verticalAlignment=Alignment.CenterVertically){
                            Brand(true);Spacer(Modifier.weight(1f))
                            IconButton(onClick=settings){Icon(Icons.Default.Settings,tr("设置","Settings"))}
                        }
                        Box(Modifier.weight(1f).widthIn(max=1000.dp).fillMaxWidth().padding(horizontal=pad)) {
                            key(page) {
                                when(page) {
                                    0 -> HomePane(accountName,kind,version,loader,profile?.name,phone,short,busy,who,which) {
                                        when { current==null -> addAccount();profile==null -> addVersion();else -> f.play() }
                                    }
                                    1 -> Panel(tr("游戏版本","Versions"),tr("新建","New"),addVersion) {
                                        ids.forEach { id ->
                                            val item=profiles[id]
                                            val pick={versions.setProfileSelection(adapter.resolveProfileIndex(id));revision++}
                                            Entry(Icons.Default.List,versionLabel(item?.lastVersionId),profileName(item?.name),id==active,
                                                badge=versionInfo(item?.lastVersionId)?.loaderBadge(),
                                                click={pick();page=0},action={
                                                    IconButton(onClick={pick();versions.openProfileEditor(host)}) {
                                                        Icon(Icons.Default.Edit,tr("编辑","Edit"))
                                                    }
                                                })
                                        }
                                    }
                                    2 -> if (profile == null) {
                                        Entry(Icons.Default.Add,tr("新建版本","New profile"),click=addVersion)
                                    } else key(active) {
                                        ModPage(profile, profiles, busy, addVersion) { id ->
                                            versions.setProfileSelection(adapter.resolveProfileIndex(id))
                                            revision++
                                        }
                                    }
                                    3 -> Panel(tr("账号管理","Accounts"),tr("添加","Add"),addAccount) {
                                        if(names.isEmpty()) Entry(Icons.Default.Person,tr("添加第一个账号","Add your first account"),click=addAccount)
                                        names.forEachIndexed { i,name ->
                                            val saved=external[name]
                                            val selected=name==current?.storageKey()
                                            Entry(Icons.Default.Person,saved?.username ?: name,
                                                saved?.let { it.authName+" · "+it.authServer } ?: if(selected)kind else "",selected,
                                                click={accounts.setSelection(i+1);page=0;revision++},
                                                action={IconButton(onClick={remove=name}){Icon(Icons.Default.Delete,tr("移除","Remove"))}})
                                        }
                                    }
                                    else -> Panel(tr("工具箱","Tools")) {
                                        updates.ToolsEntry()
                                        Entry(Icons.Default.Edit,tr("触控布局","Touch controls"),click={host.startActivity(Intent(host,CustomControlsActivity::class.java))})
                                        Entry(Icons.Default.Build,tr("手柄映射","Gamepad mapping"),click={f.go(GamepadMapperFragment::class.java, GamepadMapperFragment.TAG)})
                                        Entry(Icons.Default.List,tr("游戏目录","Game directory"),click={f.directory()})
                                        UsbControl.Settings(host as LauncherActivity)
                                        Entry(Icons.Default.Share,tr("分享日志","Share log"),click={Tools.shareLog(host)})
                                        Entry(Icons.Default.Add,tr("安装 JAR","Install JAR"),click={f.installer(false)})
                                        Entry(Icons.Default.Settings,tr("自定义 JAR 参数","JAR arguments"),click={f.installer(true)})
                                        Entry(Icons.Default.Info,tr("项目主页","Project website"),click={Tools.openURL(host,Tools.URL_HOME)})
                                        Entry(Icons.Default.Email,"Discord",click={Tools.openURL(host,f.getString(R.string.discord_invite))})
                                    }
                                }
                            }
                        }
                        if(!rail) Row(Modifier.fillMaxWidth().background(palette.surface).padding(5.dp)){
                            titles.forEachIndexed { i,t -> Box(Modifier.weight(1f)){Nav(t,icons[i],i==page,false){page=i}} }
                        }
                    }
                }
            }
        }
    }

    companion object {
        @JvmStatic fun hasOwnBar(f: Fragment)=f is MainMenuFragment || f is SelectAuthFragment ||
            f is ExternalLoginFragment || f is LocalLoginFragment || f is ProfileTypeSelectFragment

        @JvmStatic fun preferences(f: LauncherPreferenceFragment) {
            val screen=f.preferenceScreen
            if (screen.preferenceCount>0 && screen.getPreference(0) is net.kdt.pojavlaunch.prefs.BackButtonPreference)
                screen.getPreference(0).isVisible=false
            attachSettings(f)
        }

        @JvmStatic fun progress(view:ComposeView) {
            val keys=listOf("touch-mods",ProgressLayout.DOWNLOAD_MINECRAFT,ProgressLayout.UNPACK_RUNTIME,
                ProgressLayout.INSTALL_MODPACK,ProgressLayout.AUTHENTICATE_MICROSOFT,
                ProgressLayout.DOWNLOAD_VERSION_LIST,ProgressLayout.EXTRACT_COMPONENTS,ProgressLayout.EXTRACT_SINGLE_FILES)
            view.setContent { Theme {
                val rows=remember { mutableStateMapOf<String,Pair<Int,String>>() }
                var expanded by remember { mutableStateOf(false) }
                DisposableEffect(view){
                    val observers=keys.associateWith { key ->
                        object:ProgressListener{
                            override fun onProgressStarted(){view.post { rows[key]=0 to "" }}
                            override fun onProgressEnded(){view.post { rows.remove(key) }}
                            override fun onProgressUpdated(progress:Int,resid:Int,vararg args:Any?){
                                val text=if(resid>0)runCatching { view.context.getString(resid,*args) }.getOrDefault("")
                                    else args.firstOrNull()?.toString().orEmpty()
                                view.post { rows[key]=progress to text }
                            }
                        }.also { ProgressKeeper.addListener(key,it) }
                    }
                    onDispose { observers.forEach { (key,listener)->ProgressKeeper.removeListener(key,listener) } }
                }
                if(rows.isNotEmpty()) Column(Modifier.fillMaxWidth().background(palette.surface)
                    .clickable { expanded=!expanded }.heightIn(max=145.dp).verticalScroll(rememberScrollState())
                    .padding(horizontal=20.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    val current=keys.mapNotNull { rows[it] }
                    current.take(if(expanded) current.size else 1).forEach { (pct,text) ->
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Text(text.ifBlank { tr("准备中…","Preparing…") },Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=13.sp)
                            if(pct in 1..100)Text("$pct%",color=palette.primary,fontSize=12.sp)
                            if(rows.size>1)Icon(if(expanded)Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,null)
                        }
                        if(pct in 1..100) LinearProgressIndicator(progress={pct/100f},modifier=Modifier.fillMaxWidth())
                        else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            } }
        }

        @JvmStatic fun bindBar(host:LauncherActivity,bar:ComposeView,home:View.OnClickListener){
            bar.setContent { Theme {
                Row(Modifier.fillMaxWidth().background(palette.surface).height(50.dp).padding(horizontal=10.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick={host.onBackPressed()}){Icon(Icons.Default.ArrowBack,tr("返回","Back"))}
                    Spacer(Modifier.weight(1f));Brand(true);Spacer(Modifier.weight(1f))
                    IconButton(onClick={home.onClick(bar)}){Icon(Icons.Default.Home,tr("首页","Home"))}
                }
            } }
        }
        @JvmStatic fun auth(f:SelectAuthFragment)=f.screen {
            SubPage(f,tr("添加账号","Add account")) {
                Entry(Icons.Default.Person,tr("离线登录","Offline login"),click={f.go(LocalLoginFragment::class.java,LocalLoginFragment.TAG)})
                Entry(Icons.Default.Lock,tr("第三方认证","Third-party login"),"Authlib Injector",click={f.go(ExternalLoginFragment::class.java,"EXTERNAL_LOGIN")})
                Entry(Icons.Default.AccountCircle,tr("微软账号","Microsoft account"),click={f.go(MicrosoftLoginFragment::class.java,MicrosoftLoginFragment.TAG)})
            }
        }
        @JvmStatic fun local(f:LocalLoginFragment)=f.screen {
            SubPage(f,tr("离线登录","Offline login")) {
                var name by rememberSaveable { mutableStateOf("") }
                var invalid by remember { mutableStateOf(false) }
                val submit={ invalid=!f.login(name.trim()) }
                OutlinedTextField(value=name,onValueChange={name=it;invalid=false},singleLine=true,isError=invalid,
                    label={Text(tr("角色名","Player name"))},shape=shape,modifier=Modifier.fillMaxWidth(),
                    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done,autoCorrectEnabled=false),
                    keyboardActions=KeyboardActions(onDone={submit()}),
                    supportingText={Text(if(invalid)tr("名称格式有误或已存在","Invalid or duplicate name")
                        else tr("3–16 位字母、数字或下划线","3–16 letters, digits or underscores"))})
                Primary(tr("登录","Sign in"),true,submit)
            }
        }
        @JvmStatic fun types(f:ProfileTypeSelectFragment)=f.screen {
            SubPage(f,tr("新建版本","New profile")) {
                Entry(Icons.Default.Add,tr("原版","Vanilla"),click={f.go(ProfileEditorFragment::class.java,ProfileEditorFragment.TAG,Bundle(1))})
                Text(tr("模组加载器","Mod loaders"),color=palette.primary,fontWeight=FontWeight.Bold)
                val types=listOf(
                    Triple("NeoForge",NeoForgeInstallFragment::class.java,NeoForgeInstallFragment.TAG),
                    Triple("Forge",ForgeInstallFragment::class.java,ForgeInstallFragment.TAG),
                    Triple("Fabric",FabricInstallFragment::class.java,FabricInstallFragment.TAG),
                    Triple("Quilt",QuiltInstallFragment::class.java,QuiltInstallFragment.TAG),
                    Triple("OptiFine",OptiFineInstallFragment::class.java,OptiFineInstallFragment.TAG),
                    Triple(tr("整合包","Modpack"),ModpackCreateFragment::class.java,ModpackCreateFragment.TAG),
                    Triple("LWJGL3ify",LWJGL3ifyInstallFragment::class.java,LWJGL3ifyInstallFragment.TAG),
                    Triple("Better Than Adventure",BTAInstallFragment::class.java,BTAInstallFragment.TAG))
                types.forEach { (name,type,tag) ->
                    if (type == OptiFineInstallFragment::class.java)
                        Text(tr("其他安装选项","Other installers"),color=palette.primary,fontWeight=FontWeight.Bold)
                    Entry(Icons.Default.Build,name,click={f.go(type,tag)})
                }
            }
        }
    }
}

@Composable internal fun versionInfo(id: String?): InstalledVersion? =
    id?.takeIf { it.isNotBlank() && it != "Unknown" }?.let { remember(it) { installedVersion(it) } }

@Composable internal fun InstalledVersion.loaderBadge(): String =
    loader ?: tr("原版", "Vanilla")

@Composable internal fun versionLabel(name:String?)=when(name){
    null,"","Unknown" -> tr("选择版本","Choose version")
    "latest-release" -> tr("最新正式版","Latest release")
    "latest-snapshot" -> tr("最新快照","Latest snapshot")
    else -> versionInfo(name)?.minecraft ?: name
}
@Composable internal fun profileName(name:String?)=when(name){
    null,"","New","(Default)" -> tr("默认配置","Default profile")
    else -> name
}

@Composable internal fun SubPage(f:Fragment,title:String,body:@Composable ColumnScope.()->Unit){
    Box(Modifier.fillMaxSize().background(palette.background).imePadding().padding(horizontal=20.dp),contentAlignment=Alignment.TopCenter){
        Column(Modifier.widthIn(max=520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=18.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={f.requireActivity().onBackPressed()}){Icon(Icons.Default.ArrowBack,tr("返回","Back"))}
                Text(title,fontSize=22.sp,fontWeight=FontWeight.Bold)
            }
            body()
        }
    }
}
@Composable private fun Panel(title:String,action:String?=null,click:()->Unit={},body:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=16.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=50.dp),verticalAlignment=Alignment.CenterVertically){
            Text(title,Modifier.weight(1f),fontSize=24.sp,fontWeight=FontWeight.Bold)
            if(action!=null) FilledTonalButton(onClick=click){
                Icon(Icons.Default.Add,null,Modifier.size(18.dp));Text(action)
            }
        }
        body()
    }
}
@Composable private fun Brand(full:Boolean){
    Row(verticalAlignment=Alignment.CenterVertically){
        Gem()
        if(full)Text("Amethyst",Modifier.padding(start=8.dp),fontWeight=FontWeight.Bold,fontSize=20.sp,letterSpacing=(-0.65).sp)
    }
}
@Composable private fun Nav(label:String,icon:ImageVector,active:Boolean,wide:Boolean,click:()->Unit){
    val color=if(active)palette.primary else palette.onSurfaceVariant
    val m=Modifier.fillMaxWidth().padding(vertical=2.dp).clip(RoundedCornerShape(15.dp))
        .background(if(active)palette.secondaryContainer else Color.Transparent).clickable(onClick=click)
    if(wide)Row(m.heightIn(min=52.dp).padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically){
        Icon(icon,null,tint=color);Text(label,Modifier.padding(start=14.dp),color=color,fontWeight=FontWeight.SemiBold)
    } else Column(m.heightIn(min=48.dp).padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
        Icon(icon,null,Modifier.size(21.dp),tint=color)
        Text(label,color=color,fontSize=11.sp,lineHeight=15.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable internal fun Entry(icon:ImageVector,title:String,detail:String="",selected:Boolean=false,
    click:()->Unit,badge:String?=null,action:(@Composable ()->Unit)?=null){
    Row(Modifier.fillMaxWidth().clip(shape).background(palette.surface)
        .then(if(selected)Modifier.border(1.5.dp,palette.primary,shape) else Modifier)
        .clickable(onClick=click).heightIn(min=64.dp).padding(start=14.dp,end=8.dp,top=10.dp,bottom=10.dp),
        verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(38.dp).background(palette.secondaryContainer,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
            Icon(icon,null,Modifier.size(21.dp),tint=palette.primary)
        }
        Column(Modifier.weight(1f).padding(horizontal=12.dp)){
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, modifier = Modifier.weight(1f, fill = false), fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (badge != null) VersionBadge(badge)
            }
            if(detail.isNotEmpty())Text(detail,fontSize=12.sp,lineHeight=18.sp,color=palette.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        if(selected)Icon(Icons.Default.Check,tr("已选择","Selected"),tint=palette.primary)
        if(action!=null)action() else if(!selected)Icon(Icons.Default.KeyboardArrowRight,null,tint=palette.onSurfaceVariant)
    }
}
@Composable internal fun VersionBadge(text: String) {
    Text(text, Modifier.clip(shape).background(palette.secondaryContainer).padding(horizontal = 6.dp, vertical = 2.dp),
        color = palette.onSecondaryContainer, fontSize = 10.sp, maxLines = 1)
}

@Composable private fun Primary(title:String,enabled:Boolean,click:()->Unit){
    Button(onClick=click,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=shape,
        colors=ButtonDefaults.buttonColors(containerColor=accent,contentColor=Color.White)){
        Icon(Icons.Default.PlayArrow,null,Modifier.size(26.dp))
        Text(title,Modifier.padding(start=8.dp),fontSize=17.sp,fontWeight=FontWeight.Bold)
    }
}
@Composable private fun HomePane(user:String,kind:String,version:String,loader:String?,profile:String?,phone:Boolean,short:Boolean,
    busy:Boolean,who:()->Unit,which:()->Unit,play:()->Unit){
    val gap=if(short)9.dp else 16.dp
    BoxWithConstraints(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
        val h=maxHeight
        val side=maxWidth>=620.dp && h>=300.dp
        val artHeight=if(side)(h-64.dp).coerceIn(270.dp,490.dp) else
            (h - (if(phone)262.dp else 180.dp)).coerceIn(if(short)92.dp else 155.dp,400.dp)
        val hero:@Composable (Modifier)->Unit={m->
            Box(m.height(artHeight).clip(RoundedCornerShape(24.dp))){
                Landscape()
                Column(Modifier.padding(if(short)16.dp else 25.dp)){
                    Text("Minecraft",fontSize=(if(short)26 else 34).sp,letterSpacing=(-1).sp,
                        color=Color.White,fontWeight=FontWeight.ExtraBold)
                    Text("JAVA EDITION",fontWeight=FontWeight.Bold,fontSize=11.sp,letterSpacing=2.4.sp,color=Color(0xffede7ff))
                }
            }
        }
        val account:@Composable ()->Unit={Entry(Icons.Default.Person,user,kind,click=who)}
        val game:@Composable ()->Unit={Entry(Icons.Default.List,version,profileName(profile),click=which,badge=loader)}
        val button:@Composable ()->Unit={Primary(if(busy)tr("准备中…","Preparing…") else tr("启动游戏","Play"),!busy,play)}
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=gap),verticalArrangement=Arrangement.spacedBy(gap)){
            if(side){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(24.dp)){
                    hero(Modifier.weight(1.25f))
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(gap)){
                        account();game();button()
                    }
                }
            } else {
                hero(Modifier.fillMaxWidth())
                if(phone){account();game()}else Row(horizontalArrangement=Arrangement.spacedBy(gap)){
                    Box(Modifier.weight(1f)){account()};Box(Modifier.weight(1f)){game()}
                }
                button()
            }
        }
    }
}

