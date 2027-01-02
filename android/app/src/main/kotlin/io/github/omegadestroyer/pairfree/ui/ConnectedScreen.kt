package io.github.omegadestroyer.pairfree.ui

import io.github.omegadestroyer.pairfree.brands.modelOf


import io.github.omegadestroyer.pairfree.protocol.hearing.HearingTables
import io.github.omegadestroyer.pairfree.protocol.hearing.HearingTable
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.protocol.SoundpeatsBandEq
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.omegadestroyer.pairfree.AppViewModel
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.EqActions
import io.github.omegadestroyer.pairfree.eq.EqState
import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.BatteryLevel
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab
import io.github.omegadestroyer.pairfree.protocol.SoundpeatsSettings
import io.github.omegadestroyer.pairfree.protocol.apple.AppleModels
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreState
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreTouch
import io.github.omegadestroyer.pairfree.brands.Brands
import io.github.omegadestroyer.pairfree.brands.BoseSpec
import io.github.omegadestroyer.pairfree.brands.OwnHearingTest
import io.github.omegadestroyer.pairfree.protocol.blockedByLdac
import io.github.omegadestroyer.pairfree.status.StatusUi
import io.github.omegadestroyer.pairfree.ui.theme.Look

internal enum class Tab(@StringRes val title: Int) {
    HOME(R.string.tab_home),
    SOUND(R.string.tab_sound),
    CONTROLS(R.string.tab_controls),
    DEVICE(R.string.tab_device),
}

/** The tabs for connected earbuds. [live] is false while the channel is being reopened; the last state stays. */
@Composable
internal fun ConnectedScreen(vm: AppViewModel, device: Paired, live: Boolean, localSleep: LocalSleepSelection) {
    val state by vm.connection.state.collectAsStateWithLifecycle()
    val model = remember(device, state.firmware?.code, state.firmware?.text, state.supports(Command.BATTERY_RIGHT)) { modelOf(device, state) }
    LaunchedEffect(device.address, model) { vm.openEqualizer(device, model) }
    val eq by vm.equalizer.state.collectAsStateWithLifecycle()
    val extra by vm.connection.extra.collectAsStateWithLifecycle()
    val soundcore = extra as? SoundcoreState
    val brandSettings by vm.connection.settings.collectAsStateWithLifecycle()
    // The driver's rows, or for SOUNDPEATS earbuds the rows that follow from the state they answered. Battery and
    // signal updates leave the rows alone: only the values they read are part of the key.
    val settingsState = if (device.brand == Brand.SOUNDPEATS) {
        state.values.filterKeys { it in SoundpeatsSettings.stateCommands }
    } else {
        null
    }
    val settings = remember(device.brand, model, brandSettings, settingsState) { Brands[device.brand].groups(state, model, brandSettings) }
    val status by vm.statusUi.collectAsStateWithLifecycle()
    val prompt by vm.statusPrompt.collectAsStateWithLifecycle()
    StatusPrompts(prompt, device.address, vm::statusPromptDone)
    ConnectedScreen(
        device, state, vm, eq, vm.equalizer, live = live, touch = soundcore?.let(SoundcoreTouch::of), settings = settings,
        status = status?.takeIf { it.address == device.address }, localSleep = localSleep,
    )
}

/**
 * [touch] is the Soundcore earbuds' touch controls, from the last state they sent; null for other
 * brands. [settings] are the brand's own settings beyond the shared ones, drawn on their tabs.
 * [status] is the choice of battery notification, on the Device tab.
 */
@Composable
internal fun ConnectedScreen(
    device: Paired,
    state: EarbudState,
    actions: EarbudsActions,
    eq: EqState?,
    eqActions: EqActions,
    startTab: Tab = Tab.HOME,
    live: Boolean = true,
    touch: SoundcoreTouch? = null,
    settings: List<SettingGroup> = emptyList(),
    status: StatusUi? = null,
    localSleep: LocalSleepSelection? = null,
) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var fitTest by rememberSaveable { mutableStateOf(false) }
    var hearingTest by rememberSaveable { mutableStateOf(false) }
    var sealCheck by rememberSaveable { mutableStateOf(false) }
    var sleepSounds by rememberSaveable { mutableStateOf(false) }
    var finder by rememberSaveable { mutableStateOf(false) }
    val model = remember(device, state.firmware?.code, state.firmware?.text, state.supports(Command.BATTERY_RIGHT)) { modelOf(device, state) }
    if (sealCheck) {
        SealCheckScreen(onClose = { sealCheck = false })
        return
    }
    val uploader = if (Brands[device.brand].offersSleepSounds(device)) actions.sleepUploader() else null
    if (sleepSounds && uploader != null) {
        SleepSoundScreen(device.address, uploader, settings, onClose = { sleepSounds = false })
        return
    }
    if (fitTest) {
        FitTestScreen(device, state, actions, onClose = { fitTest = false })
        return
    }
    val oneplusTest = remember(device.address, state.firmware?.code, live) { actions.oneplusHearingTest() }
    if (hearingTest && oneplusTest != null) {
        // The test that was there when the screen opened stays until it closes; a new one mid-test would start its points over.
        val running = remember { oneplusTest }
        OneplusHearingTestScreen(running, actions::sendFrames, onClose = { hearingTest = false })
        return
    }
    val ownHearing = Brands[device.brand].ownHearingTest(device)
    val jblPersonifi = if (ownHearing is OwnHearingTest.Jbl) remember(device.address, state.firmware?.code, live) { actions.jblPersonifi() } else null
    if (hearingTest && jblPersonifi != null) {
        // As the Oneplus test: the hold on the channel that was there when the screen opened stays until it closes.
        val host = remember { jblPersonifi }
        JblPersonifiScreen(host, onClose = { hearingTest = false })
        return
    }
    val soundcoreHearing = if (ownHearing is OwnHearingTest.Soundcore) remember(device.address, state.firmware?.code, live) { actions.soundcoreHearing() } else null
    if (hearingTest && soundcoreHearing != null) {
        // As the Oneplus test: the hold on the channel that was there when the screen opened stays until it closes.
        val host = remember { soundcoreHearing }
        SoundcoreHearingScreen(host, onClose = { hearingTest = false })
        return
    }
    val soundcoreHearId5 = if (ownHearing is OwnHearingTest.SoundcoreHearId5) remember(device.address, state) { actions.soundcoreHearId5() } else null
    if (hearingTest && soundcoreHearId5 != null) {
        // As the Oneplus test: the hold on the channel that was there when the screen opened stays until it closes.
        val host = remember { soundcoreHearId5 }
        SoundcoreHearId5Screen(host, onClose = { hearingTest = false })
        return
    }
    val qcyHearing = ownHearing as? OwnHearingTest.Qcy
    if (hearingTest && qcyHearing != null) {
        QcyPersonalScreen(qcyHearing.spec, actions::sendFrames, onClose = { hearingTest = false })
        return
    }
    val samsungHearing = ownHearing is OwnHearingTest.Samsung
    if (hearingTest && ownHearing is OwnHearingTest.Samsung) {
        SamsungHearingTestScreen(ownHearing.legacy, actions::sendFrames, onClose = { hearingTest = false })
        return
    }
    if (finder && eq != null && eq.target.hasCustom) {
        EqFinderScreen(eq, eqActions, stringResource(R.string.finder_result), onClose = { finder = false })
        return
    }
    val hearing = hearingTable(device, eq)
    if (hearingTest && eq != null && hearing != null) {
        HearingTestScreen(eq, hearing, (eq.target as? BandEqTarget)?.source is SoundpeatsBandEq, stringResource(R.string.hearing_test_result), eqActions::applyCurve, onClose = { hearingTest = false })
        return
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.HOME -> HomeScreen(device, state, model, actions, live, eq, settings) { tab = Tab.SOUND }
                // With no equalizer to offer yet, a recording from the official app adds it.
                Tab.SOUND -> SoundScreen(
                    eq, eqActions, if (Brands[device.brand].offersRecording && !BoseSpec.isQce(device)) actions::openCapture else null, settings, actions::changeSetting,
                    unavailableNote = when {
                        !BoseSpec.isQce(device) -> Brands[device.brand].eqNote(device).text
                        settings.none { it.tab == SettingTab.SOUND } -> R.string.reading
                        else -> null
                    },
                    onHearingTest = if (samsungHearing || qcyHearing != null || jblPersonifi != null || soundcoreHearing != null || soundcoreHearId5 != null || oneplusTest != null || hearing != null) ({ hearingTest = true }) else null,
                    onFinder = if (eq != null && eq.target.hasCustom) ({ finder = true }) else null,
                )
                Tab.CONTROLS -> ControlsScreen(device, state, actions, touch, settings, model)
                Tab.DEVICE -> DeviceScreen(device, state, model, actions, settings, status, { fitTest = true }, { sealCheck = true }, if (uploader != null) ({ sleepSounds = true }) else null, localSleep)
            }
        }
        TabBar(tab) { tab = it }
    }
}

/**
 * The hearing test PairFree runs for [device], where its brand's app has one that becomes an EQ PairFree can set: so far
 * SOUNDPEATS' (docs/soundpeats/PROTOCOL.md section 13), on the models whose EQ PairFree knows.
 */
private fun hearingTable(device: Paired, eq: EqState?): HearingTable? = when {
    eq == null -> null
    device.brand == Brand.SOUNDPEATS && (eq.target as? BandEqTarget)?.source is SoundpeatsBandEq -> HearingTables.SOUNDPEATS
    // Above the vendors' apps (owner, 2026-11-10): any earbuds with a custom curve of three bands or more can take the same phone-run test, with the
    // SOUNDPEATS tone table and PairFree's own merge onto their bands (HearingEq.interpolated). Their apps' hearing tests (Samsung, Soundcore, JBL ...)
    // are a different kind: see docs/FIT_AND_HEARING_TESTS.md.
    eq.target.hasCustom && eq.layout.bands.size >= HEARING_MIN_BANDS -> HearingTables.SOUNDPEATS
    else -> null
}

private const val HEARING_MIN_BANDS = 3

/** The model's table entry, as its brand finds it from the name and what the earbuds have answered so far. */

/** A tab's content: scrolls if it must, 16 px gutters, 16 px between blocks. */
@Composable
internal fun TabContent(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        content()
    }
}

@Composable
private fun HomeScreen(
    device: Paired,
    state: EarbudState,
    model: Model?,
    actions: EarbudsActions,
    live: Boolean,
    eq: EqState?,
    settings: List<SettingGroup>,
    onOpenSound: () -> Unit,
) {
    val form = model?.form ?: Form.EARBUDS
    val boseQce = BoseSpec.isQce(device)
    val art = remember(state.firmware?.code, device.name, form) { deviceArt(state.firmware?.code, device.name, form) }
    TabContent {
        // Model name and connection state, and a button to switch earbuds.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(device.shownName, style = Look.type.title)
                val firmware = state.firmware?.let { stringResource(R.string.firmware, it.version) }
                val link = stringResource(if (live) R.string.connected else R.string.reconnecting)
                Label(listOfNotNull(link, firmware).joinToString("  ·  "), color = if (live) Look.colors.label else Look.colors.accent)
            }
            AppButton(stringResource(R.string.switch_earbuds), actions::switchEarbuds)
        }

        // The phone is not playing through these earbuds: offer to make it (issue #48).
        if (live && !device.wired) SoundLinkCard(device.address)

        // Soundcore earbuds PairFree knows by name and number only: ask for a report rather than show a guess.
        if (model?.reportOnly == true || Brands[device.brand].reportOnlyWhenUnknown && model == null) {
            Panel {
                Text(stringResource(R.string.report_only_title), style = Look.type.heading)
                Text(stringResource(R.string.report_only_note), style = Look.type.small, color = Look.colors.secondaryText)
            }
        }

        // Battery for left, case and right: drawing, then a percentage and a bar, or one bar per step
        // for devices that report steps. Headphones and speakers show the whole product
        // and a case where the device reports one.
        val wholeProduct = AppleModels.b2p(device.name) != null || model?.wholeBattery == true
        val batteries = when (form) {
            // Apple's Beats report one level for the whole product (docs/apple/B2P.md), and some earbuds for the pair ([Model.wholeBattery]): not a left bud.
            Form.EARBUDS -> if (wholeProduct) listOfNotNull(
                Battery(R.string.earbuds_battery, state.battery(Command.BATTERY_LEFT), art.bud, mirrored = false)
                    .takeIf { state.supports(Command.BATTERY_LEFT) },
            ) else listOfNotNull(
                Battery(R.string.left, state.battery(Command.BATTERY_LEFT), art.bud, mirrored = false)
                    .takeIf { state.supports(Command.BATTERY_LEFT) },
                Battery(R.string.case_label, state.battery(Command.BATTERY_CASE), art.case, mirrored = false)
                    .takeIf { state.supports(Command.BATTERY_CASE) },
                Battery(R.string.right, state.battery(Command.BATTERY_RIGHT), art.bud, mirrored = true)
                    .takeIf { state.supports(Command.BATTERY_RIGHT) },
            )
            Form.HEADPHONES, Form.SPEAKER -> listOfNotNull(
                Battery(if (form == Form.SPEAKER) R.string.speaker else R.string.headphones, state.battery(Command.BATTERY_LEFT), art.bud, mirrored = false)
                    .takeIf { state.supports(Command.BATTERY_LEFT) },
                Battery(R.string.case_label, state.battery(Command.BATTERY_CASE), art.case, mirrored = false)
                    .takeIf { state.supports(Command.BATTERY_CASE) },
            )
        }
        val reportOnly = model?.reportOnly == true || Brands[device.brand].reportOnlyWhenUnknown && model == null
        if (batteries.isEmpty()) {
            // The older Beats (BCD) have no battery or noise control that PairFree reads: say so instead of waiting for ever.
            if (AppleModels.bcd(device.name) != null) Label(stringResource(R.string.beats_bcd_home))
            else if (state.pairing == 0) Label(stringResource(R.string.waiting_pairing))
            else if (!reportOnly && !(boseQce && state.supports(Command.ANC_MODE)) && settings.none { it.tab == SettingTab.HOME }) Label(stringResource(R.string.reading))
        } else {
            Panel {
                Label(stringResource(R.string.battery))
                // The left earbud on the left and the right one on the right, in every language.
                Physical {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (b in batteries) BatteryItem(b, Modifier.weight(1f))
                    }
                }
            }
        }

        if (state.supports(Command.ANC_MODE) && model?.code != "A3954") NoiseControl(state, actions, boseQce)
        SettingGroups(settings, SettingTab.HOME, actions::changeSetting)
        eq?.let { SoundCard(it, onOpenSound) }
        QuickSwitches(state, model, actions)
    }
}

private data class Battery(@StringRes val label: Int, val reading: BatteryLevel?, @DrawableRes val drawing: Int?, val mirrored: Boolean)

/**
 * One battery: its drawing and name, then a percentage over a bar, or for earbuds that report
 * steps (fifths on the Space A40) one bar per step and no number, as their own app shows it.
 */
@Composable
private fun BatteryItem(battery: Battery, modifier: Modifier = Modifier) = Reading {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (battery.drawing != null) {
            Image(
                deviceArtPainter(battery.drawing),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .graphicsLayer(scaleX = if (battery.mirrored) -1f else 1f),
            )
        }
        Label(stringResource(battery.label))
        val reading = battery.reading
        val level = reading?.level
        if (reading == null || level == null || reading.isPercent) {
            val percent = reading?.percent
            Text(
                percent?.let { stringResource(R.string.percent, it) } ?: stringResource(R.string.unknown),
                style = Look.type.bigNumber,
            )
            LevelBar(percent)
        } else {
            // The bars take the place of the number, as tall as it, so a row that mixes them lines up.
            val bars = pluralStringResource(R.plurals.battery_bars, reading.levels, level, reading.levels)
            Box(
                Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = bars },
                contentAlignment = Alignment.Center,
            ) {
                Text("0", style = Look.type.bigNumber, color = Color.Transparent)
                StepBar(level, reading.levels)
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/**
 * Off, Cancelling, Transparency. Under Cancelling, the scenes the earbuds report; under
 * Transparency, the levels they report. Modes outside these three select nothing.
 */
@Composable
private fun NoiseControl(state: EarbudState, actions: EarbudsActions, boseQce: Boolean) {
    val order = if (boseQce) NoiseMode.qceOrder else NoiseMode.entries
    val modes = order.filter { state.noiseModeValues?.contains(it.value) != false }
    val mode = modes.firstOrNull { it.value == state.number(Command.ANC_MODE) }
    val levels = when (mode) {
        NoiseMode.CANCELLING -> Command.ANC_LEVEL
        NoiseMode.TRANSPARENCY -> Command.TRANSPARENCY_LEVEL
        else -> null
    }
    val choices = levels?.let(state::levels).orEmpty()
    Panel {
        Label(stringResource(R.string.noise_control))
        Segmented(modes, mode, { stringResource(it.label(boseQce)) }, { actions.set(Command.ANC_MODE, it.value) })
        if (levels != null && choices.isNotEmpty()) {
            Label(stringResource(if (levels == Command.ANC_LEVEL) R.string.scene else R.string.transparency_level))
            Segmented(
                choices.map { it.code },
                choices.firstOrNull { it.active }?.code,
                { if (levels == Command.ANC_LEVEL) sceneName(it) else transparencyName(it) },
                { actions.set(levels, it) },
                primary = false,
            )
        }
    }
}

/** Game mode, two devices, in-ear detection and LDAC: whichever the earbuds answered for. */
@Composable
private fun QuickSwitches(state: EarbudState, model: Model?, actions: EarbudsActions) {
    val switches = listOf(
        Command.GAME_MODE to R.string.game_mode,
        Command.MULTIPOINT to R.string.two_devices,
        Command.IN_EAR_DETECTION to R.string.in_ear_detection,
        Command.LDAC to R.string.ldac,
    ).filter { state.supports(it.first) }
    if (switches.isEmpty()) return
    var ldacDialog by remember { mutableStateOf(false) }
    if (ldacDialog) LdacPhoneDialog { ldacDialog = false }
    Panel {
        Label(stringResource(R.string.quick_switches))
        for (row in switches.chunked(2)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for ((command, title) in row) {
                    SwitchTile(command, stringResource(title), state, model, actions, Modifier.weight(1f)) {
                        if (command == Command.LDAC) ldacDialog = true
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A switch as a tile: name, switch, and its state in words, or why it cannot be used now. */
@Composable
private fun SwitchTile(
    command: Command,
    title: String,
    state: EarbudState,
    model: Model?,
    actions: EarbudsActions,
    modifier: Modifier = Modifier,
    onTurnedOn: () -> Unit = {},
) {
    val c = Look.colors
    val shape = Look.shape.control
    val on = state.switch(command) == true
    val blocked = state.blockedByLdac(command, model)
    val explain = command in state.blocked
    var blockedNotice by remember { mutableStateOf(false) }
    if (blockedNotice) NoticeDialog(title, stringResource(R.string.needs_ldac_off)) { blockedNotice = false }
    Column(
        modifier
            .fillMaxHeight()
            .surface(shape, c.raised, if (on && !blocked) c.accent else c.outline, raised = !blocked)
            .toggleable(value = on, enabled = !blocked, role = Role.Switch) {
                if (it && explain) {
                    blockedNotice = true
                } else {
                    actions.set(command, if (it) 1 else 0)
                    if (it) onTurnedOn()
                }
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f), color = if (blocked) c.secondaryText else c.text)
            SwitchMark(on, enabled = !blocked)
        }
        Text(
            when {
                blocked || explain -> stringResource(R.string.needs_ldac_off)
                on -> stringResource(R.string.on)
                else -> stringResource(R.string.off)
            },
            style = Look.type.small,
            color = c.secondaryText,
        )
    }
}

/**
 * Four tabs along the bottom. The selected one gets an amber bar and amber text, not colour alone.
 * Each tab is a Box so it takes the height of its label: a weighted spacer here would stretch
 * the bar over the whole screen.
 */
@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val c = Look.colors
    Column(Modifier.background(c.panel)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(Look.shape.hairline)
                .background(c.hairline),
        )
        Row(Modifier.fillMaxWidth()) {
            for (tab in Tab.entries) {
                val on = tab == selected
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .selectable(selected = on, role = Role.Tab) { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(0.5f)
                            .height(2.dp)
                            .background(if (on) c.accent else Color.Transparent),
                    )
                    Label(
                        stringResource(tab.title),
                        Modifier.padding(vertical = 16.dp),
                        color = if (on) c.accent else c.label,
                    )
                }
            }
        }
    }
}
