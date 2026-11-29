@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)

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
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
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

@kotlin.native.concurrent.ThreadLocal
private var idleScheduled = false

private fun scheduleIdle() {
    if (idleScheduled) return
    idleScheduled = true
    g_idle_add(staticCFunction { _: COpaquePointer? ->
        idleScheduled = false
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
    val window = gtk_application_window_new(gapp) ?: return@staticCFunction
    State.window = window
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
        State.app?.wheel(-dy.toFloat())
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

    // Close behavior: honor close-to-tray setting if tray exists, else exit/hide per settings.
    connect(window, "close-request", staticCFunction<CPointer<GtkWidget>?, COpaquePointer?, Int> { win, _ ->
        onCloseRequest(win)
        1 /* TRUE - we handle it */
    })

    gtk_window_present(window.reinterpret())
    State.app?.started()
}

private fun onCloseRequest(window: CPointer<GtkWidget>?) {
    val settings = State.settings ?: run {
        State.gtkApp?.let { io.github.omegadestroyer.pairfree.linux.gtk.g_application_quit(it.reinterpret()) }
        return
    }
    var action = settings.closeAction ?: CloseAction.EXIT
    if (settings.closeAction == null) {
        val answer = askCloseAction()
        when (answer) {
            CloseAction.TRAY -> {
                settings.closeAction = CloseAction.TRAY
                action = CloseAction.TRAY
            }
            CloseAction.EXIT -> {
                settings.closeAction = CloseAction.EXIT
                action = CloseAction.EXIT
            }
            null -> return // cancelled
        }
    }
    if (action == CloseAction.TRAY) {
        window?.let { gtk_widget_set_visible(it, 0) }
    } else {
        State.gtkApp?.let { io.github.omegadestroyer.pairfree.linux.gtk.g_application_quit(it.reinterpret()) }
    }
}

private fun askCloseAction(): CloseAction? {
    // First-close prompt: keep it simple until we have a native GTK dialog. Default tray now that SNI tray exists.
    return CloseAction.TRAY
}

/**
 * Opens PairFree's GTK window and runs it until the program ends. [create] makes the app once the window exists.
 */
fun runAppWindow(settings: DesktopSettings, settingsPath: String, create: (Host, invalidate: () -> Unit) -> DesktopApp) {
    State.settings = settings
    State.settingsPath = settingsPath
    val gtkApp = gtk_application_new("io.github.omegadestroyer.PairFree", G_APPLICATION_FLAGS_NONE) ?: return
    State.gtkApp = gtkApp
    // Keep the application alive when the window is hidden to tray.
    g_application_hold(gtkApp.reinterpret())
    pendingCreate = create
    connect(gtkApp, "activate", onActivate)
    g_application_run(gtkApp.reinterpret(), 0, null)
    pendingCreate = null
    g_object_unref(gtkApp)
}

@kotlin.native.concurrent.ThreadLocal
private var pendingCreate: ((Host, invalidate: () -> Unit) -> DesktopApp)? = null

/** The Host implementation for GTK/Linux. */
private class LinuxHost(
    override val settingsPath: String,
) : Host {
    val systemColors: () -> SystemColors = ::linuxSystemColors

    override fun openBluetoothSettings() {
        spawn("xdg-open", "bluetooth:")
    }

    override fun showWindow() {
        runOnUi { State.window?.let { gtk_window_present(it.reinterpret()) } }
    }

    override fun exit() {
        runOnUi { State.gtkApp?.let { io.github.omegadestroyer.pairfree.linux.gtk.g_application_quit(it.reinterpret()) } }
    }

    override fun openTextFile(): String? = FileDialogs.openText()

    override fun saveTextFile(name: String, text: String): Boolean = FileDialogs.saveText(name, text)

    override fun openUrl(url: String) {
        spawn("xdg-open", url)
    }

    override fun copyText(text: String) {
        runOnUi {
            val window = State.window ?: return@runOnUi
            val display = gtk_widget_get_display(window) ?: return@runOnUi
            val clipboard = gdk_display_get_clipboard(display) ?: return@runOnUi
            gdk_clipboard_set_text(clipboard, text)
        }
    }

    override val tones: io.github.omegadestroyer.pairfree.ui.TonePlayer = LinuxTonePlayer { run -> runOnUi(run) }

    override fun background(work: () -> Unit) {
        GlobalScope.launch(Dispatchers.Default) { work() }
    }

    override fun runOnUi(work: () -> Unit) = io.github.omegadestroyer.pairfree.linux.runOnUi(work)

    override val canInstallUpdates: Boolean get() = false

    override fun fetchLatestRelease(): io.github.omegadestroyer.pairfree.shell.ReleaseInfo? = null

    override fun installUpdate(release: io.github.omegadestroyer.pairfree.shell.ReleaseInfo): String? = "not supported"
}

private fun spawn(cmd: String, arg: String) {
    try {
        val p = platform.posix.fork()
        if (p == 0) {
            platform.posix.execlp(cmd, cmd, arg, null)
            platform.posix._exit(127)
        }
    } catch (_: Throwable) {}
}

/** A no-op tone player until Linux audio is wired up. */
private class SilentTonePlayer : io.github.omegadestroyer.pairfree.ui.TonePlayer {
    override fun play(hz: Float, levelDb: Float, seconds: Int, side: Int, loop: Boolean, onEnd: () -> Unit) { if (!loop) onEnd() }
    override fun stop() {}
    override val musicActive: Boolean get() = false
}
