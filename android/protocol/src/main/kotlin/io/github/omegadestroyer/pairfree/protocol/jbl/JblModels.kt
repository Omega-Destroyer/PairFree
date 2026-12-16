package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Model

/**
 * One JBL model from data/jbl/devices.json: its name and product ids as JBL's app lists them, whether it
 * is controlled over Bluetooth LE ([gatt]) or the classic serial channel, and what PairFree can set on it
 * and how (docs/jbl/PROTOCOL.md section 5).
 */
public data class JblModel(
    val name: String,
    val pids: List<Int>,
    val form: Form,
    val gatt: Boolean,
    val family: Family,
    val noise: Noise?,
    val modes: List<Mode>,
    val autoOff: AutoOff?,
    val autoOffMinutes: List<Int>,
    val autoPlayPause: Boolean,
    /** JBL's protocol 4 BLE security mode (1 to 3), which adds a connection step (docs/jbl/PROTOCOL.md section 7); 0 for none. */
    val security: Int = 0,
    /**
     * The other settings JBL's app shows for the model and its control class sends (devices.json settings:
     * smart_audio_video, voice_prompts, balance, voice_aware, safe_sound, spatial, sound_effect, audio_limiter,
     * speak_to_chat, hi_res, find_buds; [JblExtras]).
     */
    val extras: Set<String> = emptySet(),
    /** Smart Audio & Video's normal, audio and video settings: AAC, SBC and the latencies JBL's app writes (product_list.json). */
    val smartAudioVideo: Map<String, List<Int>> = emptyMap(),
    /**
     * Smart Audio & Video goes over `81`, `82` and `83` instead of `80` on the models whose control class sits on JBL's BES base
     * (`BesDeviceStatusControl`: devices.json smart_switch bes). JBL's app was seen sending it so to a Tune 230NC (docs/jbl/VIRTUAL_TESTING.md).
     */
    val besSmartSwitch: Boolean = false,
    /**
     * Find My Buds goes as `FIND_ME_STATUS` (`BeepingCmd`, command `23`: both earbuds in one write) instead of command `36`, on the models
     * whose control class sends that message (TuneBudsControl, WaveControl, TourPro2Control and the protocol 3 classes; devices.json find
     * status; docs/jbl/PROTOCOL.md section 4.8).
     */
    val findStatus: Boolean = false,
    /** The sound effects the model lists, by name (standard, treble, bass). */
    val effects: List<String> = emptyList(),
    /** The noise cycle the ambient touch set starts with: 11 noise cancelling and ambient sound, 13 Ambient Aware and off. */
    val gestureNoise: Int = 11,
    /**
     * Airoha models: whether JBL's app turns on the push of changes and reads which earbud it talks to on connecting
     * (devices.json push_status; not on the Quantum 910 headsets).
     */
    val racePush: Boolean = true,
    /** Other names the device may carry, such as the "Wireless" JBL's app adds to the Quantum 910 headsets (devices.json names). */
    val names: List<String> = emptyList(),
    /** The model's EQ as JBL's app writes it, its presets and range (devices.json eq; docs/jbl/PROTOCOL.md section 11). */
    val eq: JblEqSpec? = null,
    /**
     * Airoha models: the gesture page JBL's app gives them (devices.json airoha_gestures; docs/jbl/PROTOCOL.md section 10.1):
     * "card" for the dashboard's gesture card (CustomGesture's sets), "settings" for the older settings page
     * (setCommandAiRoHaGesture's sets), "ui4" for the newer gesture card with the product list's customizedGesture sets;
     * null where the app has none.
     */
    val airohaGestures: String? = null,
    /** The ambient and volume sets put the low latency switch (14) on the triple tap, as JBL's app does on the Quantum TWS. */
    val gestureUll: Boolean = false,
    /** Protocol 4 models with the customized button page: its gestures' entry, "common" or a product id (data/jbl/gesture_config.json). */
    val p5Gestures: String? = null,
    /**
     * The newer gesture page (GestureUi4Card) on the models that are not on Airoha's chips: each side's sets from the model's dashboard file, as
     * "left:set=tap,double,triple,hold;set=...|right:...", an empty action for a gesture the set does not write (devices.json ui4_gestures; section 4.9.1).
     */
    val ui4Gestures: String? = null,
    /**
     * Find the earbuds by their LE advert before trying the classic address (devices.json scan_first). The Peak 4's
     * classic address can take nine seconds to refuse the LE link while its advert answers at once.
     */
    val scanFirst: Boolean = false,
    /**
     * Airoha models whose control class in JBL's app is an LE Audio one (`u3.lea`, the product list's `@lea`; devices.json le_audio): the app
     * opens Airoha's LE service at the address the LE Audio profile lists for them, and the serial link only when the pairing is not LE Audio
     * (`gi.a.w`; docs/jbl/PROTOCOL.md section 10).
     */
    val leAudio: Boolean = false,
    /**
     * The noise cancelling modes JBL's old Home screen lists beyond plain on and off (the product list's `dashboardModel.ancSubMode`: everyday, travel, active, adaptive; devices.json
     * anc_sub_modes). Empty on models without that pop-up. Command 91's sub-modes on the Harman models, noise cancelling's sports filter on the Club Pro+ (docs/jbl/PROTOCOL.md section 4.4).
     */
    val ancSubModes: List<String> = emptyList(),
    /**
     * The voice assistants JBL's page offers the model (phone, google, alexa; devices.json assistants; the dashboard's `VoiceAssistantCard`, Alexa left out where `js.a` and
     * `gs.e` leave it out), and for the two models whose Alexa depends on the firmware the version it must be newer than (alexa_after). Empty without the card.
     */
    val assistants: List<String> = emptyList(),
    val alexaAfter: String? = null,
    /** The headphones whose product entry has a customized gesture page: choosing an assistant writes the right side's playback set (docs/jbl/PROTOCOL.md section 4.20). */
    val assistantHeadband: Boolean = false,
    /** The models whose control class has the hot word mode (`AppUtils.isSupportHotwordMode`, not Airoha): choosing Alexa turns it on, and it has a switch (command 92). */
    val hotword: Boolean = false,
) {
    /** [ui4Gestures] by side and set: the actions of tap, double tap, triple tap and hold, null where the set leaves the gesture alone. */
    public val ui4Sets: Map<String, Map<String, List<Int?>>> get() = ui4Gestures?.split('|')?.associate { side ->
        val (name, sets) = side.split(':', limit = 2)
        name to sets.split(';').filter { it.isNotEmpty() }.associate { set ->
            val (id, actions) = set.split('=', limit = 2)
            id to actions.split(',').map { it.toIntOrNull() }
        }
    }.orEmpty()

    /** The gestures of the customized button page, each a protocol 4 feature (docs/jbl/PROTOCOL.md section 6.1). */
    public val p5GestureList: List<JblP5Gesture> get() = p5Gestures?.let { JBL_P5_GESTURES[it] }.orEmpty()

    /**
     * The generation of PersoniFi's hearing test JBL's app runs for the model (`personifiConfig.personifiVersion` of the product list, 2 when it has none;
     * `AppUtils.isSupportPersonifi3`): 3 sends the side and frequency of each tone, 2 the number of its test file (docs/jbl/PROTOCOL.md section 4.14).
     * Held as the `personifi_2` entry of the model's settings: one more constructor argument in the generated table overflows the JVM's limit on a class initializer.
     */
    public val personifiVersion: Int get() = if ("personifi_1" in extras) 1 else if ("personifi_2" in extras) 2 else 3

    /**
     * How the model's settings go: one command each ([DIRECT]), Harman's feature records, command 06
     * ([FEATURE]), JBL's protocol 4 ([P4]), or Airoha's RACE commands ([AIROHA], docs/jbl/PROTOCOL.md section 10).
     */
    public enum class Family { DIRECT, FEATURE, P4, AIROHA }

    /**
     * How noise control goes: command 91's modes, commands 31 and 32 ([OLD]; [CLUB] turns it off with 31
     * alone), protocol 4's ambient sound control and mode features ([ASC]), or protocol 4's mode feature
     * alone ([MODE4], the base General4Control write), or RACE's noise filters ([RACE]).
     */
    public enum class Noise { MODES, OLD, CLUB, ASC, MODE4, RACE }

    /** The noise modes JBL's app offers on the model, besides off. */
    public enum class Mode { ANC, AMBIENT_AWARE, TALK_THRU }

    /**
     * How auto power-off is written: one byte ([V1]), three bytes ([V2]), a command-06 feature record ([FEATURE]), a
     * protocol 4 feature ([P4]), or RACE's, which depends on the chip family the earbuds report ([RACE]).
     */
    public enum class AutoOff { V1, V2, FEATURE, P4, RACE }

    /** The name without "JBL ", as the screens show it beside the brand. */
    public val shortName: String get() = name.removePrefix("JBL ")
}

/** Every JBL model PairFree knows, and how a paired device is recognised as one. */
public object JblModels {
    public val ALL: List<JblModel> get() = JBL_MODELS

    /**
     * The model entries that carry [model]'s name. JBL sells some models under one name with different product ids (the Tune 520BT is 20B3 and 20F7, the Tune 530BT
     * 2162 and 2189, the Endurance Peak 3 two pairs), and the Bluetooth name cannot tell them apart before the earbuds answer, so a search for the earbuds' LE advert
     * has to take the product id of every entry (issues #325 and #395: a scan counted adverts of the first entry only).
     */
    public fun sameName(model: JblModel): List<JblModel> = JBL_MODELS.filter { normal(it.name) == normal(model.name) }.ifEmpty { listOf(model) }

    /** The model with product id [pid], or null for one PairFree does not know. */
    public fun of(pid: Int?): JblModel? = JBL_MODELS.firstOrNull { pid != null && pid in it.pids }

    /**
     * The model a paired device's Bluetooth name names, or null. JBL's devices carry the model's name
     * ("JBL Tune Flex 2"); case, spaces and dashes do not count, so "JBL LIVE460NC" is the Live 460NC.
     * Two models that share a name are told apart by the product id the device reports once connected.
     */
    public fun fromName(name: String): JblModel? {
        val key = normal(name)
        return JBL_MODELS.firstOrNull { normal(it.name) == key } ?: JBL_MODELS.firstOrNull { m -> m.names.any { normal(it) == key } }
    }

    /** The screens' [Model] for a model name as PairFree shows it, with [form] for one PairFree does not know. */
    public fun model(name: String?, form: Form? = null): Model? {
        val n = name?.takeIf { it.isNotBlank() } ?: return null
        val known = JBL_MODELS.firstOrNull { it.name == n } ?: fromName(n)
        return Model(n, listOf(n), FAMILY, fitKeepsAnc = true, form = known?.form ?: form ?: Form.EARBUDS)
    }

    private fun normal(name: String): String = name.uppercase().filter { it.isLetterOrDigit() }

    private const val FAMILY = "JBL"
}

/**
 * One gesture of a protocol 4 model's customized button page (data/jbl/gesture_config.json): its feature, where it is
 * (left, right, a button, the touch panel), the gesture, the function JBL's app resets it to, and the functions it
 * offers with the one-byte value each is written as.
 */
public data class JblP5Gesture(
    val feature: Int,
    val place: String,
    val gesture: String,
    val default: String?,
    val functions: Map<String, Int>,
)
