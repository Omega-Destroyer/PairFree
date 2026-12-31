@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.omegadestroyer.pairfree.linux

import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_BackSpace
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_Delete
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_Down
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_End
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_Escape
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_Home
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_Left
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_Return
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_Right
import io.github.omegadestroyer.pairfree.linux.gtk.GDK_KEY_Up
import io.github.omegadestroyer.pairfree.linux.gtk.gdk_keyval_to_unicode
import io.github.omegadestroyer.pairfree.linux.gtk.G_APPLICATION_FLAGS_NONE
import io.github.omegadestroyer.pairfree.linux.gtk.GtkApplication
import io.github.omegadestroyer.pairfree.linux.gtk.GtkDrawingArea
import io.github.omegadestroyer.pairfree.linux.gtk.GtkEventController
import io.github.omegadestroyer.pairfree.linux.gtk.GtkEventControllerKey
import io.github.omegadestroyer.pairfree.linux.gtk.GtkEventControllerMotion
import io.github.omegadestroyer.pairfree.linux.gtk.GtkEventControllerScroll
import io.github.omegadestroyer.pairfree.linux.gtk.GtkGestureClick
import io.github.omegadestroyer.pairfree.linux.gtk.GtkWidget
import io.github.omegadestroyer.pairfree.linux.gtk.cairo_t
import io.github.omegadestroyer.pairfree.linux.gtk.g_application_run
import io.github.omegadestroyer.pairfree.linux.gtk.g_idle_add
import io.github.omegadestroyer.pairfree.linux.gtk.g_object_unref
import io.github.omegadestroyer.pairfree.linux.gtk.g_signal_connect_data
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_application_new
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_application_window_new
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_drawing_area_new
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_drawing_area_set_draw_func
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_event_controller_key_new
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_event_controller_motion_new
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_event_controller_scroll_new
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_gesture_click_new
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_add_controller
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_get_height
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_get_width
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_queue_draw
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_set_focusable
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_set_hexpand
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_set_vexpand
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_window_present
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_window_set_child
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_window_set_default_size
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_window_set_icon_name
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_window_set_title
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_get_display
import io.github.omegadestroyer.pairfree.linux.gtk.gtk_widget_set_visible
import io.github.omegadestroyer.pairfree.linux.gtk.gdk_display_get_clipboard
import io.github.omegadestroyer.pairfree.linux.gtk.gdk_clipboard_set_text
import io.github.omegadestroyer.pairfree.linux.gtk.g_application_hold
import io.github.omegadestroyer.pairfree.shell.CloseAction
import io.github.omegadestroyer.pairfree.shell.DesktopSettings
import io.github.omegadestroyer.pairfree.ui.DesktopApp
import io.github.omegadestroyer.pairfree.ui.Host
import io.github.omegadestroyer.pairfree.ui.Key
import io.github.omegadestroyer.pairfree.ui.SystemColors
import io.github.omegadestroyer.pairfree.ui.TrayItem
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import platform.posix.getenv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.concurrent.AtomicInt
import kotlin.concurrent.AtomicReference

/** Work other threads ask the GTK thread to run. */
private val pendingRuns = AtomicReference<List<() -> Unit>>(emptyList())

private object State {
    var app: DesktopApp? = null
    var gtkApp: CPointer<GtkApplication>? = null
    var window: CPointer<GtkWidget>? = null
    var area: CPointer<GtkWidget>? = null
    var settings: DesktopSettings? = null
    var settingsPath: String = ""
    var tray: LinuxTray? = null
    var host: LinuxHost? = null
}

private fun invalidate() {
    State.area?.let { gtk_widget_queue_draw(it) }
    State.tray?.update()
}

private fun runOnUi(block: () -> Unit) {
    while (true) {
        val old = pendingRuns.value
        if (pendingRuns.compareAndSet(old, old + block)) break
    }
    scheduleIdle()
}

/** 1 while a callback is waiting on the GTK thread; shared by every thread that asks for one. */
private val idleScheduled = AtomicInt(0)

private fun scheduleIdle() {
    if (!idleScheduled.compareAndSet(0, 1)) return
    g_idle_add(staticCFunction { _: COpaquePointer? ->
        // Cleared before the work is taken, so work added from now on schedules another callback.
        idleScheduled.value = 0
        val runs = pendingRuns.getAndSet(emptyList())
        runs.forEach { it() }
        0 /* G_SOURCE_REMOVE */
    }.reinterpret(), null)
}

/** Connects a GObject signal by name, a small wrapper over g_signal_connect_data. */
private fun connect(instance: COpaquePointer?, signal: String, handler: CPointer<out CFunction<*>>, data: COpaquePointer? = null) {
    g_signal_connect_data(instance?.reinterpret(), signal, handler.reinterpret(), data, null, 0u)
}

private val drawFunc = staticCFunction { _: CPointer<GtkDrawingArea>?, cr: CPointer<cairo_t>?, width: Int, height: Int, _: COpaquePointer? ->
    val app = State.app ?: return@staticCFunction
    if (cr == null) return@staticCFunction
    app.render(LinuxCanvas(cr), width.toFloat(), height.toFloat())
}

private val onActivate = staticCFunction { gapp: CPointer<GtkApplication>?, _: COpaquePointer? ->
    if (gapp == null) return@staticCFunction
    // Starting PairFree again activates this process: show the window there is.
    State.window?.let {
        gtk_window_present(it.reinterpret())
        return@staticCFunction
    }
    val window = gtk_application_window_new(gapp) ?: return@staticCFunction
    State.window = window
    // Keep the application alive when the window is hidden to the tray. Here and not before the application runs: a second
    // start only passes its activation to this process and must then end, which a hold of its own would prevent.
    g_application_hold(gapp.reinterpret())
    gtk_window_set_title(window.reinterpret(), "PairFree")
    gtk_window_set_icon_name(window.reinterpret(), "audio-headphones")
    gtk_window_set_default_size(window.reinterpret(), 840, 720)

    val area = gtk_drawing_area_new() ?: return@staticCFunction
    State.area = area
    gtk_widget_set_hexpand(area, 1)
    gtk_widget_set_vexpand(area, 1)
    gtk_widget_set_focusable(area, 1)
    gtk_drawing_area_set_draw_func(area.reinterpret(), drawFunc, null, null)
    gtk_window_set_child(window.reinterpret(), area)

    val host = LinuxHost(State.settingsPath)
    State.host = host
    val create = pendingCreate
    if (create != null) {
        val app = create(host) { runOnUi { invalidate() } }
        State.app = app
        val tray = LinuxTray(
            onActivate = { runOnUi { State.window?.let { gtk_window_present(it.reinterpret()) } } },
            itemsProvider = { app.trayItems() },
            tipProvider = { app.trayTip() },
        )
        tray.show()
        State.tray = tray
    }

    // Mouse motion
    val motion = gtk_event_controller_motion_new()
    connect(motion, "motion", staticCFunction<CPointer<GtkEventControllerMotion>?, Double, Double, COpaquePointer?, Unit> { _, x, y, _ ->
        State.app?.pointerMoved(x.toFloat(), y.toFloat())
    })
    connect(motion, "leave", staticCFunction<CPointer<GtkEventControllerMotion>?, COpaquePointer?, Unit> { _, _ ->
        State.app?.pointerLeft()
    })
    gtk_widget_add_controller(area, motion!!.reinterpret())

    // Click
    val click = gtk_gesture_click_new()
    connect(click, "pressed", staticCFunction<CPointer<GtkGestureClick>?, Int, Double, Double, COpaquePointer?, Unit> { _, _, x, y, _ ->
        State.app?.pointerDown(x.toFloat(), y.toFloat())
    })
    connect(click, "released", staticCFunction<CPointer<GtkGestureClick>?, Int, Double, Double, COpaquePointer?, Unit> { _, _, x, y, _ ->
        State.app?.pointerUp(x.toFloat(), y.toFloat())
    })
    gtk_widget_add_controller(area, click!!.reinterpret())

    // Scroll
    val scroll = gtk_event_controller_scroll_new(3u /* GTK_EVENT_CONTROLLER_SCROLL_BOTH_AXES */)
    connect(scroll, "scroll", staticCFunction<CPointer<GtkEventControllerScroll>?, Double, Double, COpaquePointer?, Int> { _, _, dy, _ ->
        State.app?.wheel(dy.toFloat())
        1 /* TRUE */
    })
    gtk_widget_add_controller(area, scroll!!.reinterpret())

    // Keyboard
    val keys = gtk_event_controller_key_new()
    connect(keys, "key-pressed", staticCFunction<CPointer<GtkEventControllerKey>?, UInt, UInt, UInt, COpaquePointer?, Int> { _, keyval, _, _, _ ->
        val key = when (keyval.toInt()) {
            GDK_KEY_BackSpace -> Key.BACKSPACE
            GDK_KEY_Delete -> Key.DELETE
            GDK_KEY_Left -> Key.LEFT
            GDK_KEY_Right -> Key.RIGHT
            GDK_KEY_Home -> Key.HOME
            GDK_KEY_End -> Key.END
            GDK_KEY_Return -> Key.ENTER
            GDK_KEY_Escape -> Key.ESCAPE
            else -> null
        }
        if (key != null) {
            State.app?.keyDown(key)
            return@staticCFunction 1
        }
        val codepoint = gdk_keyval_to_unicode(keyval)
        if (codepoint > 0u) {
            State.app?.keyChar(codepoint.toInt().toChar())
            return@staticCFunction 1
        }
        0
    })
    gtk_widget_add_controller(area, keys!!.reinterpret())

    // The close button: to the tray where something shows the tray icon, unless the settings say to close the app.
    connect(window, "close-request", staticCFunction<CPointer<GtkWidget>?, COpaquePointer?, Int> { win, _ ->
        onCloseRequest(win)
        1 /* TRUE - we handle it */
    })

    gtk_window_present(window.reinterpret())
    State.app?.started()
}

private fun onCloseRequest(window: CPointer<GtkWidget>?) {
    // Without a tray host a hidden window could not be reached from the screen, so PairFree ends.
    val toTray = State.settings?.closeAction != CloseAction.EXIT && trayHostRegistered()
    if (toTray) {
        State.app?.windowHidden()
        window?.let { gtk_widget_set_visible(it, 0) }
    } else {
        State.gtkApp?.let { io.github.omegadestroyer.pairfree.linux.gtk.g_application_quit(it.reinterpret()) }
    }
}

/**
 * Opens PairFree's GTK window and runs it until the program ends. [create] makes the app once the window exists.
 */
fun runAppWindow(settings: DesktopSettings, settingsPath: String, create: (Host, invalidate: () -> Unit) -> DesktopApp) {
    State.settings = settings
    State.settingsPath = settingsPath
    // A sandboxed app may only own its own app id on the session bus, and the Flatpak's is spelled differently (issue #570).
    val appId = getenv("FLATPAK_ID")?.toKString() ?: "io.github.omegadestroyer.PairFree"
    val gtkApp = gtk_application_new(appId, G_APPLICATION_FLAGS_NONE) ?: return
    State.gtkApp = gtkApp
    pendingCreate = create
    connect(gtkApp, "activate", onActivate)
    g_application_run(gtkApp.reinterpret(), 0, null)
    // A hearing test still open turned the volume up: put it back.
    State.host?.tones?.end()
    State.host?.close()
    pendingCreate = null
    g_object_unref(gtkApp)
}

@kotlin.native.concurrent.ThreadLocal
private var pendingCreate: ((Host, invalidate: () -> Unit) -> DesktopApp)? = null

/** The Host implementation for GTK/Linux. */
private class LinuxHost(
    override val settingsPath: String,
) : Host {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val systemColors: () -> SystemColors = ::linuxSystemColors

    override fun openBluetoothSettings() {
        val desktop = getenv("XDG_CURRENT_DESKTOP")?.toKString().orEmpty()
        val command = bluetoothSettingsCommands(desktop).firstOrNull { hasProgram(it.first()) }
        launchProgram(command ?: listOf("xdg-open", "bluetooth:"))
    }

    override fun showWindow() {
        runOnUi { State.window?.let { gtk_window_present(it.reinterpret()) } }
    }

    override fun exit() {
        runOnUi { State.gtkApp?.let { io.github.omegadestroyer.pairfree.linux.gtk.g_application_quit(it.reinterpret()) } }
    }

    override fun openTextFile(): String? = FileDialogs.openText()

    override fun openFile(pattern: String): Pair<String, ByteArray>? = FileDialogs.openBytes()

    override fun saveTextFile(name: String, text: String): Boolean = FileDialogs.saveText(name, text)

    override fun openUrl(url: String) {
        launchProgram(listOf("xdg-open", url))
    }

    override fun copyText(text: String) {
        runOnUi {
            val window = State.window ?: return@runOnUi
            val display = gtk_widget_get_display(window) ?: return@runOnUi
            val clipboard = gdk_display_get_clipboard(display) ?: return@runOnUi
            gdk_clipboard_set_text(clipboard, text)
        }
    }

    override val tones: io.github.omegadestroyer.pairfree.ui.TonePlayer = LinuxTonePlayer(scope) { run -> runOnUi(run) }

    override fun background(work: () -> Unit) {
        scope.launch { work() }
    }

    /** Ends the work this host started; called when the window's application quits. */
    fun close() {
        scope.cancel()
    }

    override fun runOnUi(work: () -> Unit) = io.github.omegadestroyer.pairfree.linux.runOnUi(work)

    // Flatpak's own update mechanism supersedes this check there (Platform.kt's runningFromFlatpak()): the
    // manifest asks for no general network, so this hides the check rather than letting it fail for that reason.
    override val canInstallUpdates: Boolean
        get() = io.github.omegadestroyer.pairfree.shell.UpdateKey.present && !runningFromFlatpak()

    override val canCheckUpdates: Boolean get() = !runningFromFlatpak()

    override fun fetchLatestRelease(): io.github.omegadestroyer.pairfree.shell.ReleaseInfo? = SelfUpdate.fetchLatestRelease()

    override fun installUpdate(release: io.github.omegadestroyer.pairfree.shell.ReleaseInfo): String? {
        val why = SelfUpdate.install(release)
        if (why == null) {
            requestRestartAfterUpdate()
            runOnUi { State.gtkApp?.let { io.github.omegadestroyer.pairfree.linux.gtk.g_application_quit(it.reinterpret()) } }
        }
        return why
    }
}
