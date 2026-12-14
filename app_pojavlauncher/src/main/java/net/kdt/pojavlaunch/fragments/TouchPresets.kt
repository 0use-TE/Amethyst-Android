package net.kdt.pojavlaunch.fragments

import android.content.Context
import androidx.annotation.DrawableRes
import net.kdt.pojavlaunch.LwjglGlfwKeycode.*
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.customcontrols.ControlData
import net.kdt.pojavlaunch.customcontrols.ControlData.*
import net.kdt.pojavlaunch.customcontrols.ControlJoystickData
import net.kdt.pojavlaunch.customcontrols.CustomControls
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile

object TouchPresets {
    const val JOYSTICK = "joystick"
    const val DPAD = "dpad"
    const val CUSTOM = "custom"

    data class Settings(val mode: String = DPAD, val size: Int = 100, val opacity: Int = 65,
                        val sensitivity: Int = 100, val inset: Int = 14, val lift: Int = 18,
                        val autoJump: Boolean? = null, val autoInstall: Boolean = true,
                        val source: TouchInput.Source = TouchInput.Source.AUTO,
                        val style: TouchInput.Style = TouchInput.Style.DEFAULT)

    internal data class Slot(
        val icon: String, val key: Int, val x: Int, val y: Int, val size: Int,
        val right: Boolean = false, val top: Boolean = false, val menu: Boolean = false
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("touch_presets", Context.MODE_PRIVATE)
    private fun scope(profileId: String?) = if (profileId.isNullOrBlank()) "global." else "profile.$profileId."

    fun hasOverride(ctx: Context, profileId: String) = !profileId.isBlank() &&
        prefs(ctx).contains(scope(profileId) + "mode")

    private fun read(ctx: Context, profileId: String?, fallback: Settings): Settings {
        val p = prefs(ctx)
        val k = scope(profileId)
        val mode = p.getString(k + "mode", fallback.mode)
        return Settings(
            when (mode) { DPAD -> DPAD; CUSTOM -> CUSTOM; else -> JOYSTICK },
            p.getInt(k + "size", fallback.size).coerceIn(75, 125),
            p.getInt(k + "opacity", fallback.opacity).coerceIn(30, 100),
            p.getInt(k + "sensitivity", fallback.sensitivity).coerceIn(50, 175),
            p.getInt(k + "inset", fallback.inset).coerceIn(4, 40),
            p.getInt(k + "lift", fallback.lift).coerceIn(6, 80),
            if (p.contains(k + "autoJump")) p.getBoolean(k + "autoJump", true)
            else if (hasOverride(ctx, profileId.orEmpty())) null else fallback.autoJump,
            p.getBoolean(k + "autoInstall", fallback.autoInstall),
            TouchInput.source(p.getString(k + "source", fallback.source.name)),
            TouchInput.style(p.getString(k + "style", fallback.style.name))
        )
    }

    fun global(ctx: Context): Settings {
        val defaultMode = if (LauncherPreferences.PREF_DEFAULTCTRL_PATH != null &&
            LauncherPreferences.PREF_DEFAULTCTRL_PATH != net.kdt.pojavlaunch.Tools.CTRLDEF_FILE) CUSTOM else DPAD
        return read(ctx, null, Settings(mode = defaultMode))
    }

    fun resolved(ctx: Context, profileId: String, profile: MinecraftProfile?): Settings {
        val default = global(ctx)
        val baseline = if (!profile?.controlFile.isNullOrEmpty()) default.copy(mode = CUSTOM) else default
        return if (hasOverride(ctx, profileId)) read(ctx, profileId, baseline) else baseline
    }

    fun save(ctx: Context, profileId: String?, value: Settings) {
        val k = scope(profileId)
        prefs(ctx).edit().putString(k + "mode", value.mode)
            .putBoolean(k + "autoInstall", value.autoInstall)
            .putString(k + "source", value.source.name).putString(k + "style", value.style.name)
            .putInt(k + "size", value.size).putInt(k + "opacity", value.opacity)
            .putInt(k + "sensitivity", value.sensitivity).putInt(k + "inset", value.inset)
            .putInt(k + "lift", value.lift)
            .also { if (value.autoJump == null) it.remove(k + "autoJump") else it.putBoolean(k + "autoJump", value.autoJump) }
            .apply()
    }

    fun inherit(ctx: Context, profileId: String) {
        if (profileId.isBlank()) return
        val k = scope(profileId)
        val editor = prefs(ctx).edit()
        listOf("mode", "size", "opacity", "sensitivity", "inset", "lift", "autoJump", "autoInstall", "source", "style").forEach { editor.remove(k + it) }
        editor.apply()
    }

    internal fun slots(mode: String): List<Slot> {
        val movement = if (mode == DPAD) listOf(
            Slot("crouch", GLFW_KEY_LEFT_SHIFT.toInt(), 43, 43, 41),
            Slot("up", GLFW_KEY_W.toInt(), 43, 86, 41), Slot("left", GLFW_KEY_A.toInt(), 0, 43, 41),
            Slot("down", GLFW_KEY_S.toInt(), 43, 0, 41), Slot("right", GLFW_KEY_D.toInt(), 86, 43, 41)
        ) else listOf(Slot("stick", GLFW_KEY_UNKNOWN.toInt(), 10, 8, 105),
            Slot("crouch", GLFW_KEY_LEFT_SHIFT.toInt(), 50, 0, 42, right = true))
        return movement + listOf(
            Slot("jump", GLFW_KEY_SPACE.toInt(), 0, 0, 46, right = true),
            Slot("attack", SPECIALBTN_MOUSEPRI, 0, 53, 48, right = true),
            Slot("use", SPECIALBTN_MOUSESEC, 54, 50, 44, right = true),
            Slot("settings", SPECIALBTN_TOUCH_SETTINGS, 0, 0, 40, right = true, top = true, menu = true),
            Slot("pause", GLFW_KEY_ESCAPE.toInt(), 46, 0, 40, right = true, top = true)
        )
    }

    @JvmStatic @DrawableRes fun drawable(icon: String?): Int = when (icon) {
        "up" -> R.drawable.touch_up; "down" -> R.drawable.touch_down
        "left" -> R.drawable.touch_left; "right" -> R.drawable.touch_right
        "jump" -> R.drawable.touch_jump; "crouch" -> R.drawable.touch_crouch
        "attack" -> R.drawable.touch_attack; "use" -> R.drawable.touch_use
        "back" -> R.drawable.touch_back
        "bag" -> R.drawable.touch_bag; "pause" -> R.drawable.touch_pause
        "settings" -> R.drawable.touch_settings; "stick" -> R.drawable.touch_stick
        else -> 0
    }

    private fun title(ctx: Context, icon: String): String {
        val zh = ctx.resources.configuration.locale.language == "zh"
        val names = when (icon) {
            "up" -> "前进" to "Forward"; "down" -> "后退" to "Back"
            "left" -> "左移" to "Move left"; "right" -> "右移" to "Move right"
            "jump" -> "跳跃" to "Jump"; "crouch" -> "潜行" to "Sneak"
            "attack" -> "攻击或挖掘" to "Attack or mine"; "use" -> "使用或放置" to "Use or place"
            "bag" -> "背包" to "Inventory"; "pause" -> "暂停" to "Pause"
            "stick" -> "移动摇杆" to "Movement joystick"; else -> "触控设置" to "Touch settings"
        }
        return if (zh) names.first else names.second
    }

    @JvmStatic fun configureTouchController(ctx: Context, id: String, profile: MinecraftProfile, width: Int, height: Int): Boolean {
        val gameDir = net.kdt.pojavlaunch.Tools.getGameDirPath(profile)
        if (!net.kdt.pojavlaunch.Tools.hasTouchController(gameDir) || minOf(width, height) <= 0) return false
        val dir = java.io.File(gameDir, "config/touchcontroller")
        val config = java.io.File(dir, "config.json")
        val key = "managedScale." + config.absolutePath
        try {
            // Only replace our own minimal config. Once the player edits it, the mod owns it.
            val previous = prefs(ctx).getString(key, null)
            if (config.exists() && (previous == null || config.length() > 512 || config.readText() != previous)) return false
            val settings = resolved(ctx, id, profile)
            if (settings.mode == CUSTOM || settings.source == TouchInput.Source.BUILTIN) return false
            val scale = TouchSizing.modScale(minOf(width, height), ctx.resources.displayMetrics.density,
                settings.size)
            // TouchController defaults to suppressing mouse input. Android's physical
            // touchpads send camera movement through the same mouse path.
            val style = if (settings.style == TouchInput.Style.DEFAULT) "" else
                ""","control_style":${settings.style.json}"""
            val json = """{"regular":{"disableMouseMove":false,"disableMouseClick":false,"disableMouseLock":false},"preset":{"type":"builtin","key":{"move_method":{"type":"${settings.mode}"},"opacity":${settings.opacity/100f},"scale":$scale$style}}}"""
            if (config.exists() && previous == json) return true
            dir.mkdirs()
            val temp = java.io.File.createTempFile("scale", ".tmp", dir)
            try {
                temp.writeText(json)
                if (!temp.renameTo(config)) return false
                prefs(ctx).edit().putString(key, json).apply()
                return true
            } finally {
                temp.delete()
            }
        } catch (e: Exception) {
            android.util.Log.w("TouchController", "Unable to configure touch and mouse defaults", e)
            return false
        }
    }

    @JvmStatic fun configureJump(ctx: Context, id: String, profile: MinecraftProfile, version: String) {
        val options = net.kdt.pojavlaunch.utils.MCOptionUtils.get("autoJump")
        val settings = resolved(ctx, id, profile)
        val desired = TouchSizing.jump(version, options, settings.autoJump, settings.mode != CUSTOM) ?: return
        net.kdt.pojavlaunch.utils.MCOptionUtils.set("autoJump", desired)
        net.kdt.pojavlaunch.utils.MCOptionUtils.save()
    }

    // The mod draws its own HUD but vanilla inventory screens still need Escape.
    @JvmStatic fun gameLayout(ctx: Context, settings: Settings, width: Int, height: Int,
                              modActive: Boolean): CustomControls {
        val controls = if (modActive) CustomControls().apply {
            scaledAt = LauncherPreferences.PREF_BUTTONSIZE
        } else layout(ctx, settings, width, height)
        val label = if (ctx.resources.configuration.locale.language == "zh") "返回" else "Back"
        val x = if (modActive) settings.inset else settings.inset + 92
        val side = (48f * settings.size / 100f).coerceIn(48f, 60f)
        controls.mControlDataList.add(ControlData(
            label, intArrayOf(GLFW_KEY_ESCAPE.toInt()), "\${right} - px($x)", "px(10)",
            side, side, false, .90f, 0xd0212731.toInt(), 0xb0ffffff.toInt(),
            1f, 28f, false, true, false, false
        ).apply { icon = "back"; useLayoutBounds = true })
        return controls
    }

    @JvmStatic @JvmOverloads fun layout(ctx: Context, settings: Settings,
        width: Int = 0, height: Int = 0): CustomControls {
        val controls = CustomControls()
        // Built-in presets have their own size slider. The legacy editor keeps its existing scale.
        controls.scaledAt = LauncherPreferences.PREF_BUTTONSIZE
        val config = ctx.resources.configuration
        val scale = TouchSizing.scale(if (width > 0) net.kdt.pojavlaunch.Tools.pxToDp(width.toFloat()) else config.screenWidthDp.toFloat(),
            if (height > 0) net.kdt.pojavlaunch.Tools.pxToDp(height.toFloat()) else config.screenHeightDp.toFloat(),
            settings.size, settings.inset, settings.lift)
        // The inventory slot follows the nine game slots, independently of the movement preset.
        val ratio = net.kdt.pojavlaunch.utils.MCOptionUtils.getMcScale() / LauncherPreferences.PREF_SCALE_FACTOR
        val unit = net.kdt.pojavlaunch.Tools.pxToDp(ratio)
        val side = (20f * unit).coerceIn(32f, 56f)
        val offset = 92f * unit
        val available = if (width > 0) net.kdt.pojavlaunch.Tools.pxToDp(width.toFloat()) else config.screenWidthDp.toFloat()
        val clearBar = available / 2 - offset - side < settings.inset + 128 * scale
        val lift = if (clearBar) maxOf(settings.lift.toFloat(), side + 4f) else settings.lift.toFloat()
        for (slot in slots(settings.mode)) {
            val dx = settings.inset + slot.x * scale
            val dy = if (slot.top) 10f else lift + slot.y * scale
            val x = if (slot.right) "\${right} - px($dx)" else "px($dx)"
            val y = if (slot.top) "px($dy)" else "\${bottom} - px($dy)"
            val side = slot.size * scale
            val name = title(ctx, slot.icon)
            val opacity = settings.opacity / 100f
            if (slot.icon == "stick") {
                controls.mJoystickDataList.add(ControlJoystickData().apply {
                    this.name = name
                    keycodes = IntArray(4) { GLFW_KEY_UNKNOWN.toInt() }
                    dynamicX = x
                    dynamicY = y
                    this.width = net.kdt.pojavlaunch.Tools.dpToPx(side)
                    this.height = net.kdt.pojavlaunch.Tools.dpToPx(side)
                    bgColor = 0x680b1020
                    strokeColor = 0x99ffffff.toInt()
                    strokeWidth = 1f
                    this.opacity = opacity
                    useLayoutBounds = true
                    displayInGame = true
                    displayInMenu = false
                    absolute = true
                })
            } else {
                val classic = slot.icon in listOf("up", "down", "left", "right", "jump", "crouch")
                controls.mControlDataList.add(ControlData(
                    name, intArrayOf(slot.key), x, y, side, side, false, opacity,
                    if (classic) 0xafa3a5ab.toInt() else 0x9a131823.toInt(), 0x80ffffff.toInt(),
                    1f, if (classic) 2f else 20f, true, slot.menu, slot.icon in listOf("up","left","down","right"), false
                ).apply { icon = slot.icon; useLayoutBounds = true })
            }
        }
        val x = "\${screen_width} / 2 + px($offset)"
        controls.mControlDataList.add(ControlData(title(ctx, "bag"), intArrayOf(GLFW_KEY_E.toInt()),
            x, "\${bottom}", side, side, false, settings.opacity / 100f, 0xdd202126.toInt(),
            0xffcccccc.toInt(), 1.5f, 0f, true, false, false, false
        ).apply { icon = "bag"; useLayoutBounds = true })
        return controls
    }
}
