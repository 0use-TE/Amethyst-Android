package net.kdt.pojavlaunch.fragments

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Preferences describe the next launch. Only the proxy handshake changes the live status. */
object TouchInput {
    enum class Source { AUTO, BUILTIN, CONTROLLER }
    enum class Style(val json: String) {
        DEFAULT(""),
        TAP("""{"type":"touch_gesture"}"""),
        AIM("""{"type":"split_controls","buttonInteraction":false}"""),
        BUTTONS("""{"type":"split_controls","buttonInteraction":true}""")
    }
    enum class Status { BUILTIN, WAITING, CONNECTED }
    private val live = MutableStateFlow(Status.BUILTIN)
    val status = live.asStateFlow()
    private var expectsController = false

    fun source(name: String?) = Source.values().firstOrNull { it.name == name } ?: Source.AUTO
    fun style(name: String?) = Style.values().firstOrNull { it.name == name } ?: Style.DEFAULT

    fun shouldConnect(source: Source, custom: Boolean, installed: Boolean, force: Boolean): Boolean =
        !custom && source != Source.BUILTIN && (installed || force || source == Source.CONTROLLER)

    @JvmStatic fun start(settings: TouchPresets.Settings, installed: Boolean, force: Boolean): Boolean {
        val connect = shouldConnect(settings.source, settings.mode == TouchPresets.CUSTOM, installed, force)
        expectsController = connect
        onConnection(net.kdt.pojavlaunch.utils.TouchControllerUtils.isConnected())
        return connect
    }

    @JvmStatic fun onConnection(active: Boolean) {
        live.value = when {
            active -> Status.CONNECTED
            expectsController -> Status.WAITING
            else -> Status.BUILTIN
        }
    }
}
