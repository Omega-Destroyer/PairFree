package io.github.omegadestroyer.pairfree.protocol.jbl

import io.github.omegadestroyer.pairfree.protocol.Form
import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange

/**
 * The JBL settings beyond noise control, auto power-off and auto play/pause (docs/jbl/PROTOCOL.md section 4.8):
 * Smart Audio & Video, voice prompts, left/right balance, VoiceAware, SafeSound, 3D spatial sound, the sound effect
 * and audio limiter for calls, speak to chat, Hi-Res audio and Find My Buds. A model has those its JBL dashboard
 * shows and its control class sends ([JblModel.extras]); each goes the way its family's class sends it: Harman
 * commands for the direct and feature families (with feature records for the effect, the limiter and Hi-Res on the
 * feature family), protocol 4's features for the p4 family, Airoha's RACE commands for the Airoha models.
 */
internal class JblExtras(private val model: JblModel, clock: () -> JblWallClock? = { null }, env: () -> RaceEnv = { RaceEnv(null, false) }) {
    private val p4 get() = model.family == JblModel.Family.P4
    private val race get() = model.family == JblModel.Family.AIROHA
    private fun has(id: String) = id in model.extras

    private var smartSwitch: List<Int>? = null
    private var voicePrompts: Boolean? = null
    private var voicePromptLevel = JblP4.IGNORE_LEVEL
    private var balanceOn: Boolean? = null
    private var balanceLevel: Int? = null
    private var voiceAwareOn: Boolean? = null
    private var voiceAwareLevel: Int? = null
    private var safeSound: Boolean? = null
    private var safeSoundLevel = JblP4.IGNORE_LEVEL
    private var spatialOn: Boolean? = null
    private var spatialType: Int? = null
    private var effectOn: Boolean? = null
    private var effect: Int? = null
    private var limiter: Boolean? = null
    private var talkOn: Boolean? = null
    private var talkSeconds: Int? = null
    private var hiRes: Boolean? = null
    private var adaptiveAnc: Boolean? = null

    /** The voice assistant the earbuds are set to (the whole status's `MultiAI` byte), null until it is read. */
    private var assistant: Int? = null

    /** The noise cancelling mode of the Tour One's `AscCardForAncMode` (command 91's sub-modes): 5 True Adaptive NC, 2 Everyday; on the Club Pro+ 4 Active (the sports filter), 2 Everyday. */
    private var ancStyle: Int? = null

    /** The Club Pro+'s noise filter, which carries its mode (the sports filter is Active): the session passes what the earbuds report. */
    fun styleIs(sports: Boolean) {
        ancStyle = if (sports) STYLE_ACTIVE else STYLE_EVERYDAY
    }

    /** The noise cancelling and Ambient Aware levels the earbuds last reported on command 91 (AdvancedAncCmd types 04 and A1), 0 to 7. */
    /** Leakage and ear canal compensation, the other two switches of JBL's customize page (AdvancedAncCmd types 05 and 06; the Harman models only). */
    private var leakageComp: Boolean? = null
    private var earCanalComp: Boolean? = null

    var ancLevel: Int? = null
        private set
    var aaLevel: Int? = null
        private set
    private var lowVolumeEq: Boolean? = null
    private var autoCompensation: Boolean? = null
    private var finding = false
    // Each gesture's action, by JBL's gesture id (1 left tap, 2 right tap and so on).
    private val gestures = mutableMapOf<Int, Int>()

    // The older gesture variant (the Live 300TWS, docs/jbl/PROTOCOL.md section 4.9.2): the action each gesture's byte answered with, and the set last written to each side.
    private val oldGestures = mutableMapOf<Int, Int>()
    private val oldChosen = mutableMapOf<String, String>()

    // The touch sensitivity of each earbud (protocol 4 features 4033 and 4034), a step from 0.
    private val sensitivity = arrayOfNulls<Int>(2)

    // The function button's and the touch panel's category (commands 78 and 79).
    private var functionButton: Int? = null
    private var touchPanel: Int? = null
    private var mutedLeft = false
    private var mutedRight = false

    /** PSAP, the smart case, the clock, the fit test and the ear tips (docs/jbl/PROTOCOL.md section 4.11). */
    val kit = JblHarmanKit(model, clock, env)

    /** The assistant byte of the whole status, or the answer to the assistant read. */
    fun assistantIs(value: Int) {
        assistant = value
    }

    /** The voice assistant the earbuds are set to, null until it is read. */
    val assistantRaw: Int? get() = assistant

    // The hot word mode by voice assistant (HandleParse case 24): true is on.
    private val hotWord = mutableMapOf<Int, Boolean>()

    /** The hot word switch of the Alexa page: shown while Alexa is the assistant and the earbuds have said what the mode is. */
    fun hotwordRows(): List<Setting> {
        if (!model.hotword || assistant != JblAssistant.ALEXA) return emptyList()
        return listOfNotNull(hotWord[JblAssistant.ALEXA]?.let { Setting.Toggle(HOTWORD_KEY, it) })
    }

    /**
     * What JBL's page writes when the assistant becomes [raw] (`gs.m`'s onOK, then `setMultiAIStatus`), in its order: the touch sets' holds as they are for the new assistant
     * ([JblAssistant.rewrite], as one batch write, or for the headphones with a customized gesture page the right side's playback set), the hot word mode on for Alexa where the model has
     * it, and the choice itself (`AA 34`, one byte). Each shows at once.
     */
    fun assistantWrite(raw: Int): List<JblFrame> {
        val out = mutableListOf<JblFrame>()
        val pairs = when {
            model.assistantHeadband -> JblAssistant.headband(raw)
            has(GESTURES) -> JblAssistant.rewrite(raw, race, model.gestureUll) { gestures[it] }
            else -> emptyList()
        }
        if (pairs.isNotEmpty()) {
            pairs.forEach { (id, action) -> gestures[id] = action }
            out += JblPacket.of(JblCommand.GESTURES, SET, *pairs.flatMap { (id, action) -> listOf(ID_WIRE.getValue(id), action) }.toIntArray())
        }
        if (raw == JblAssistant.ALEXA && model.hotword) {
            hotWord[JblAssistant.ALEXA] = true
            out += JblPacket.of(JblCommand.HOTWORD, SET, JblAssistant.ALEXA, 1)
        }
        assistant = raw
        out += JblPacket.of(JblCommand.MULTI_AI, raw)
        return out
    }

    /** The reads that confirm a new assistant: the status type JBL's page asks for (`getMultiAIStatus`), and the gestures and the hot word mode it changed. */
    fun assistantReadBacks(): List<JblFrame> = listOfNotNull(
        JblPacket.of(JblCommand.STATUS, JblStatus.MULTI_AI),
        gestureRead().takeIf { has(GESTURES) || model.assistantHeadband },
        JblPacket.of(JblCommand.HOTWORD, READ).takeIf { model.hotword },
    )

    /**
     * The action a set gives the hold gesture, as `xp.p.b` builds it: the playback set holds for the assistant the earbuds are set to (Google Assistant 164, Alexa 166, Xiaowei 168, else the
     * phone's own, 161), the other sets for the phone's own only while that is the choice, and nothing when another assistant has the hold.
     */
    private fun holdAction(option: String): Int = when {
        option == PLAYBACK -> JblAssistant.playbackHold(assistant)
        JblAssistant.isPhone(assistant, race) -> ACTION_ASSISTANT
        else -> 0
    }

    /** The reads of a direct or feature model, after its own. */
    fun reads(): List<JblFrame> = if (p4 || race) emptyList() else buildList {
        addAll(kit.reads())
        if (has(SMART_AV)) add(smartRead())
        if (has(VOICE_PROMPTS)) add(JblPacket.of(JblCommand.VOICE_PROMPTS, PROMPT_READ))
        if (has(BALANCE)) add(JblPacket.of(JblCommand.BALANCE, READ))
        if (has(VOICE_AWARE)) add(JblPacket.of(JblCommand.VOICE_AWARE, READ))
        if (has(SAFE_SOUND)) add(JblPacket.of(JblCommand.SAFE_SOUND, READ))
        if (has(SPATIAL)) add(JblPacket.of(JblCommand.SPATIAL, READ))
        if (has(SPEAK_TO_CHAT)) add(JblPacket.of(JblCommand.SPEAK_TO_CHAT, READ))
        if (has(LOW_VOLUME_EQ) && model.family == JblModel.Family.DIRECT) add(JblPacket.of(JblCommand.LOW_VOLUME_EQ, READ))
        if (has(GESTURES) || has(QUANTUM_DIALS) || ui4.isNotEmpty() && !p4) add(gestureRead())
        if (has(GESTURES_OLD)) addAll(oldGestureReads())
        if (model.hotword) add(JblPacket.of(JblCommand.HOTWORD, READ))
        if (has(FUNCTION_BUTTON)) add(JblPacket.of(JblCommand.FUNCTION_BUTTON, READ))
        if (has(TOUCH_PANEL)) add(JblPacket.of(JblCommand.TOUCH_PANEL, READ))
        if (has(ANC_STYLE)) add(JblPacket.of(JblCommand.NOISE_MODES, READ))
        if (has(ADAPTIVE_ANC) || has(AUTO_COMPENSATION) || has(ANC_LEVEL) || has(AA_LEVEL) || has(LEAKAGE_COMP) || has(EAR_CANAL_COMP)) add(JblPacket.of(JblCommand.NOISE_MODES, ADVANCED_READ))
        val features = listOfNotNull(
            JblFeature.SOUND_EFFECT.takeIf { has(SOUND_EFFECT) },
            JblFeature.AUDIO_LIMITER.takeIf { has(AUDIO_LIMITER) },
            JblFeature.HI_RES.takeIf { has(HI_RES) },
            JblFeature.LOW_VOLUME_EQ.takeIf { has(LOW_VOLUME_EQ) && model.family == JblModel.Family.FEATURE },
        )
        if (features.isNotEmpty()) add(JblPacket.featureGet(features))
    }

    /** The protocol 4 features the model's dashboard and PairFree's own settings need. */
    fun p4BaseFeatures(): List<Int> = if (!p4) emptyList() else kit.p4BaseFeatures() + listOfNotNull(
        JblP4.FEATURE_SMART_SWITCH.takeIf { has(SMART_AV) },
        JblP4.FEATURE_VOICE_PROMPT.takeIf { has(VOICE_PROMPTS) },
        JblP4.FEATURE_BALANCE.takeIf { has(BALANCE) },
        JblP4.FEATURE_SIDETONE.takeIf { has(VOICE_AWARE) },
        JblP4.FEATURE_MAX_VOLUME_LIMIT.takeIf { has(SAFE_SOUND) },
        JblP4.FEATURE_SPATIAL_SCENE.takeIf { has(SPATIAL) },
        JblP4.FEATURE_SOUND_EFFECT.takeIf { has(SOUND_EFFECT) },
        JblP4.FEATURE_AUDIO_LIMITER.takeIf { has(AUDIO_LIMITER) },
        JblP4.FEATURE_SMART_TALK.takeIf { has(SPEAK_TO_CHAT) },
        JblP4.FEATURE_HI_RES.takeIf { has(HI_RES) },
        JblP4.FEATURE_ADAPTIVE_ANC.takeIf { has(ADAPTIVE_ANC) },
        JblP4.FEATURE_LOW_VOLUME_EQ.takeIf { has(LOW_VOLUME_EQ) },
        JblP4.FEATURE_AUTO_COMPENSATION.takeIf { has(AUTO_COMPENSATION) },
        JblP4.FEATURE_LEFT_TOUCH_SENSITIVITY.takeIf { has(TOUCH_SENSITIVITY) },
        JblP4.FEATURE_RIGHT_TOUCH_SENSITIVITY.takeIf { has(TOUCH_SENSITIVITY) },
    )

    fun p4PersonifiFeatures(): List<Int> = if (!p4) emptyList() else kit.p4PersonifiFeatures()
    fun p4GestureFeatures(): List<Int> = if (!p4) emptyList() else ui4Ids().map { P4_GESTURE.getValue(it) }
    fun p4LeAudioFeatures(): List<Int> = if (!p4) emptyList() else kit.p4LeAudioFeatures()
    fun p4Features(): List<Int> = p4BaseFeatures() + p4PersonifiFeatures() + p4GestureFeatures() + p4LeAudioFeatures()

    /** The reads of an Airoha model, after its own: each setting's read as JBL's app sends it over RACE (docs/jbl/PROTOCOL.md section 10). */
    fun raceReads(): List<JblFrame> = if (!race) emptyList() else buildList {
        addAll(kit.raceReads())
        if (has(SMART_AV)) add(RacePacket.of(JblRace.KEY_EVENT, JblRace.KEY_SMART_SWITCH_GET and 0xFF, JblRace.KEY_SMART_SWITCH_GET shr 8))
        if (has(VOICE_PROMPTS)) add(RacePacket.configGet(JblRace.CONFIG_PROMPT_LANGUAGE))
        if (has(BALANCE)) add(RacePacket.of(JblRace.BALANCE_GET))
        if (has(VOICE_AWARE)) {
            add(RacePacket.configGet(JblRace.CONFIG_SIDETONE))
            add(RacePacket.configGet(JblRace.CONFIG_SIDETONE_LEVEL))
        }
        if (has(SAFE_SOUND)) add(RacePacket.of(JblRace.SAFE_SOUND_GET))
        if (has(SPATIAL)) add(RacePacket.of(JblRace.SPATIAL_GET))
        if (has(SOUND_EFFECT)) add(RacePacket.configGet(JblRace.CONFIG_VOICE_EQ))
        if (has(AUDIO_LIMITER)) add(RacePacket.of(JblRace.LIMITER_GET))
        if (has(SPEAK_TO_CHAT)) add(RacePacket.of(JblRace.SMART_TALK_GET))
        if (has(HI_RES)) add(RacePacket.of(JblRace.HI_RES_GET))
        if (has(LOW_VOLUME_EQ)) add(RacePacket.of(JblRace.LOW_VOLUME_EQ_GET))
    }

    /**
     * A RACE answer: the status, then the values, the same numbers as Harman's commands carry (JBL's adapter passes
     * them through). Writes answer with the status alone; their read-backs bring the values.
     */
    fun race(p: RacePacket) {
        if (kit.raceHandles(p.id)) return kit.race(p)
        if (p.status != 0) return
        val d = p.data
        if (d.isEmpty()) return
        when (p.id) {
            // The key code, AAC and SBC (two bytes each), then the two latencies (four bytes each); a write's answer is shorter.
            JblRace.KEY_EVENT -> if (d.size >= 14) {
                smartSwitch = listOf(d.u16(2), d.u16(4), d.u32(6), d.u32(10))
            }
            JblRace.CONFIG_GET -> when (p.module) {
                // 255 is tones, any other number a spoken language (JBL's switch: on for spoken prompts).
                JblRace.CONFIG_PROMPT_LANGUAGE -> voicePrompts = d.u8(0) != JblRace.PROMPT_TONES
                JblRace.CONFIG_SIDETONE -> voiceAwareOn = d.u8(0) != 0
                JblRace.CONFIG_SIDETONE_LEVEL -> if (d.size >= 2) voiceAwareLevel = d.u16(0)
                // The microphone effect, the sound effect and the audio setting; the sound effect has no off.
                JblRace.CONFIG_VOICE_EQ -> if (d.size >= 2) {
                    JblRace.SOUND_EFFECTS.entries.firstOrNull { it.value == d.u8(1) }?.let { e ->
                        val names = model.effects.ifEmpty { DEFAULT_EFFECTS }
                        effectOn = true
                        effect = names.indexOf(e.key).takeIf { it >= 0 } ?: effect
                    }
                }
            }
            JblRace.BALANCE_GET -> if (d.size >= 2) {
                balanceOn = d.u8(0) == 1
                balanceLevel = d.u8(1)
            }
            JblRace.SAFE_SOUND_GET -> safeSound = d.u8(0) == 1
            JblRace.SPATIAL_GET -> if (d.size >= 2) {
                spatialOn = d.u8(0) == 1
                spatialType = d.u8(1)
            }
            JblRace.LIMITER_GET -> limiter = d.u8(0) == 1
            JblRace.SMART_TALK_GET -> if (d.size >= 2) {
                talkOn = d.u8(0) == 1
                talkSeconds = d.u8(1)
            }
            JblRace.HI_RES_GET -> hiRes = d.u8(0) == 1
            JblRace.LOW_VOLUME_EQ_GET -> lowVolumeEq = d.u8(0) == 1
        }
    }

    /** The commands whose answers [aa] reads. */
    fun reportsAa(command: Int): Boolean = command in AA_COMMANDS || kit.reportsAa(command)

    /** A Harman reply (02 is the reply's sub-command for each). */
    fun aa(command: Int, p: ByteArray) {
        if (p.isEmpty()) return
        if (kit.reportsAa(command)) return kit.aa(command, p)
        when (command) {
            JblCommand.SMART_SWITCH -> if (p.u8(0) == RET && p.size >= 9) smartSwitch = (0 until 4).map { p.u16(1 + it * 2) }
            // Find My Buds' state (BeepingCmd.parse): 02, then the left and the right earbud, 1 beeping. Both silent ends the search,
            // as when the earbuds stop on their own.
            JblCommand.FIND_ME_STATUS -> if (model.findStatus && p.u8(0) == RET && p.size >= 3) {
                val left = p.u8(1) == 1
                val right = p.u8(2) == 1
                finding = left || right
                mutedLeft = finding && !left
                mutedRight = finding && !right
            }
            // The BES models' reply holds the four numbers with no sub-command in front.
            JblCommand.SMART_SWITCH_BES_REPLY -> if (p.size >= 8) smartSwitch = (0 until 4).map { p.u16(it * 2) }
            // 05 and the type; 02 is the prompt language's version, which PairFree does not show.
            JblCommand.VOICE_PROMPTS -> if (p.u8(0) == PROMPT_RET && p.size >= 2) voicePrompts = p.u8(1) == 1
            JblCommand.BALANCE -> if (p.u8(0) == RET && p.size >= 5) {
                balanceOn = p.u8(2) == 1
                balanceLevel = p.u8(4)
            }
            JblCommand.VOICE_AWARE -> if (p.u8(0) == RET && p.size >= 2) {
                voiceAwareLevel = p.u8(1)
                voiceAwareOn = if (p.size >= 3) p.u8(2) != 0 else p.u8(1) != 0
            }
            JblCommand.SAFE_SOUND -> if (p.u8(0) == RET && p.size >= 3) safeSound = p.u8(2) == 1
            JblCommand.LOW_VOLUME_EQ -> if (p.u8(0) == RET && p.size >= 2) lowVolumeEq = p.u8(1) == 1
            JblCommand.SPATIAL -> if (p.u8(0) == RET && p.size >= 3) {
                spatialOn = p.u8(1) == 1
                spatialType = p.u8(2)
            }
            JblCommand.SPEAK_TO_CHAT -> if (p.u8(0) == RET && p.size >= 3) {
                talkOn = p.u8(1) == 1
                talkSeconds = p.u8(2)
            }
            // Advanced noise cancelling (AdvancedAncCmd.parse): 22, then pairs of type and value. Noise control reads the other sub-commands.
            // 02 and the sub-mode (HandleParse case 23: ANCSubModes, 0 off, 2 everyday, 5 adaptive); the noise modes are the session's.
            JblCommand.NOISE_MODES -> if (p.u8(0) == RET) {
                if (p.size >= 2) ancStyle = p.u8(1)
            } else if (p.u8(0) == ADVANCED_RET) {
                var at = 1
                while (at + 1 < p.size) {
                    when (p.u8(at)) {
                        ADVANCED_ADAPTIVE -> adaptiveAnc = p.u8(at + 1) == 1
                        ADVANCED_AUTO_COMPENSATION -> autoCompensation = p.u8(at + 1) == 1
                        ADVANCED_MANUAL_LEVEL -> ancLevel = p.u8(at + 1)
                        ADVANCED_LEAKAGE -> leakageComp = p.u8(at + 1) == 1
                        ADVANCED_EAR_CANAL -> earCanalComp = p.u8(at + 1) == 1
                        ADVANCED_AA_LEVEL -> aaLevel = p.u8(at + 1)
                    }
                    at += 2
                }
            }
            // The sub-command, the function id and the category (HandleParse, cases 19 and 20).
            JblCommand.FUNCTION_BUTTON -> if (p.size >= 3) functionButton = p.u8(2)
            JblCommand.TOUCH_PANEL -> if (p.size >= 3) touchPanel = p.u8(2)
            // The hot word mode (HandleParse case 24): the sub-command, the voice assistant and its status.
            JblCommand.HOTWORD -> if (p.size >= 3) hotWord[p.u8(1)] = p.u8(2) == 1
            // The older variant's answer to one gesture (HandleParse case 16): the enable byte, the gesture's byte and the action.
            JblCommand.GESTURE_OLD_GET_REPLY -> if (p.size >= 3) oldGestures[p.u8(1)] = p.u8(2)
            // 01 or 02, then pairs of gesture and action (HandleParse.parseGestureData).
            JblCommand.GESTURES -> if (p.u8(0) == 1 || p.u8(0) == 2) {
                var at = 1
                while (at + 1 < p.size) {
                    (WIRE_GESTURES[p.u8(at)] ?: DIAL_WIRE[p.u8(at)])?.let { gestures[it] = p.u8(at + 1) }
                    at += 2
                }
            }
        }
    }

    /** A feature record (command 06) of the feature family. */
    fun feature(id: Int, v: ByteArray) {
        if (v.isEmpty()) return
        when (id) {
            JblFeature.SOUND_EFFECT -> if (v.size >= 2) {
                effectOn = v.u8(0) == 1
                effect = v.u8(1)
            }
            JblFeature.AUDIO_LIMITER -> limiter = v.u8(0) == 1
            JblFeature.HI_RES -> hiRes = v.u8(0) == 1
            JblFeature.LOW_VOLUME_EQ -> lowVolumeEq = v.u8(0) == 1
        }
    }

    /** A protocol 4 feature: most are a status bit (7) and a level (bits 0 to 6). */
    fun p4(id: Int, v: ByteArray) {
        if (v.isEmpty()) return
        if (id in JblHarmanKit4.IDS) return kit.p4(id, v)
        val on = v.u8(0) and 0x80 != 0
        val level = v.u8(0) and 0x7F
        when (id) {
            JblP4.FEATURE_LEFT_TOUCH_SENSITIVITY -> sensitivity[0] = level
            JblP4.FEATURE_RIGHT_TOUCH_SENSITIVITY -> sensitivity[1] = level
            JblP4.FEATURE_SMART_SWITCH -> if (v.size >= 8) smartSwitch = (0 until 4).map { v.u16(it * 2) }
            JblP4.FEATURE_VOICE_PROMPT -> {
                voicePrompts = on
                voicePromptLevel = level
            }
            // Protocol 4 sends the balance 50 lower: 34 to 66 (gn.l0, General4Control.setLRBalanceStatus).
            JblP4.FEATURE_BALANCE -> {
                balanceOn = on
                balanceLevel = level + P4_BALANCE_OFFSET
            }
            JblP4.FEATURE_SIDETONE -> {
                voiceAwareOn = on
                voiceAwareLevel = level
            }
            JblP4.FEATURE_MAX_VOLUME_LIMIT -> {
                safeSound = on
                safeSoundLevel = level
            }
            JblP4.FEATURE_SPATIAL_SCENE -> {
                spatialOn = on
                spatialType = P4_SPATIAL.entries.firstOrNull { it.value == level }?.key ?: level
            }
            JblP4.FEATURE_SOUND_EFFECT -> {
                effectOn = on
                effect = level
            }
            JblP4.FEATURE_AUDIO_LIMITER -> limiter = on
            JblP4.FEATURE_SMART_TALK -> {
                talkOn = on
                talkSeconds = level
            }
            JblP4.FEATURE_HI_RES -> hiRes = on
            JblP4.FEATURE_ADAPTIVE_ANC -> adaptiveAnc = on
            JblP4.FEATURE_LOW_VOLUME_EQ -> lowVolumeEq = on
            JblP4.FEATURE_AUTO_COMPENSATION -> autoCompensation = on
        }
    }

    /** Adaptive noise cancelling and auto compensation, the noise card's "customize" entries in JBL's app. */
    fun adaptiveRows(): List<Setting> = listOfNotNull(
        ancStyle?.takeIf { has(ANC_STYLE) && it in STYLE_NAMES }?.let { Setting.Choice(ANC_STYLE_KEY, STYLE_NAMES[it], model.ancSubModes.ifEmpty { STYLE_ORDER }) },
        adaptiveAnc?.takeIf { has(ADAPTIVE_ANC) }?.let { Setting.Toggle(ADAPTIVE_KEY, it) },
        autoCompensation?.takeIf { has(AUTO_COMPENSATION) }?.let { Setting.Toggle(COMPENSATION_KEY, it) },
        leakageComp?.takeIf { has(LEAKAGE_COMP) }?.let { Setting.Toggle(LEAKAGE_KEY, it) },
        earCanalComp?.takeIf { has(EAR_CANAL_COMP) }?.let { Setting.Toggle(EAR_CANAL_KEY, it) },
    )

    /** The rows for the sound tab, the call settings and the rest. */
    fun soundRows(): List<Setting> = listOfNotNull(
        smartRow(),
        spatialOn?.takeIf { has(SPATIAL) }?.let { on ->
            Setting.Choice(SPATIAL_KEY, if (on) SPATIAL_TYPES[spatialType] ?: SPATIAL_TYPES[MOVIE] else OFF, listOf(OFF) + SPATIAL_TYPES.values)
        },
        balanceLevel?.takeIf { has(BALANCE) }?.let { l ->
            val shown = if (balanceOn == true) l.coerceIn(BALANCE_MIN, BALANCE_MAX) else BALANCE_MIDDLE
            Setting.Level(BALANCE_KEY, shown - BALANCE_MIN, 0, BALANCE_MAX - BALANCE_MIN)
        },
        safeSound?.takeIf { has(SAFE_SOUND) }?.let { Setting.Toggle(SAFE_SOUND_KEY, it) },
        hiRes?.takeIf { has(HI_RES) }?.let { Setting.Toggle(HI_RES_KEY, it) },
        lowVolumeEq?.takeIf { has(LOW_VOLUME_EQ) }?.let { Setting.Toggle(LOW_EQ_KEY, it) },
    )

    fun callRows(): List<Setting> = listOfNotNull(
        voiceAwareOn?.takeIf { has(VOICE_AWARE) }?.let { on ->
            Setting.Choice(VOICE_AWARE_KEY, if (on) LEVELS[voiceAwareLevel] ?: LEVELS.getValue(LEVEL_MID) else OFF, listOf(OFF) + LEVELS.values)
        },
        effectOn?.takeIf { has(SOUND_EFFECT) }?.let { on ->
            val names = model.effects.ifEmpty { DEFAULT_EFFECTS }
            // Airoha models always have one of the effects; JBL's adapter has no off for them.
            Setting.Choice(EFFECT_KEY, if (on) names.getOrNull(effect ?: 0) else OFF, if (race) names else listOf(OFF) + names)
        },
        limiter?.takeIf { has(AUDIO_LIMITER) }?.let { Setting.Toggle(LIMITER_KEY, it) },
    )

    fun otherRows(): List<Setting> = listOfNotNull(
        talkOn?.takeIf { has(SPEAK_TO_CHAT) }?.let { on ->
            Setting.Choice(TALK_KEY, if (on) (talkSeconds ?: TALK_SECONDS.first()).coerceAtLeast(TALK_SECONDS.first()).toString() else OFF,
                listOf(OFF) + TALK_SECONDS.map { it.toString() })
        },
        voicePrompts?.takeIf { has(VOICE_PROMPTS) }?.let { Setting.Toggle(PROMPTS_KEY, it) },
    )

    /** Find My Buds: one button for both earbuds, and while they beep a switch to mute each, as on Galaxy Buds. */
    fun findRows(): List<Setting> = if (!has(FIND_BUDS)) emptyList() else buildList {
        add(Setting.Action(FIND_KEY, active = finding))
        if (finding && model.form != Form.HEADPHONES) {
            add(Setting.Toggle(MUTE_LEFT, mutedLeft))
            add(Setting.Toggle(MUTE_RIGHT, mutedRight))
        }
    }

    // ---- the newer gesture page (GestureUi4Card) -------------------------------------------------------------------------------------------------

    private val ui4 = model.ui4Sets

    /** The gestures any of a side's sets writes, by JBL's numbers; all sides' without one. */
    private fun ui4Ids(side: String? = null): List<Int> = ui4.filterKeys { side == null || it == side }.flatMap { (name, sets) ->
        val ids = SIDE_GESTURES.getValue(name)
        ids.indices.filter { i -> sets.values.any { it.getOrNull(i) != null } }.map { ids[it] }
    }

    /** A protocol 4 gesture feature's value: the action of the gesture the feature stands for. False for another feature. */
    fun p4Gesture(feature: Int, value: ByteArray): Boolean {
        val id = P4_GESTURE.entries.firstOrNull { it.value == feature }?.key ?: return false
        if (id !in ui4Ids()) return false
        if (value.isNotEmpty()) gestures[id] = value.u8(0)
        return true
    }

    /** The set a side's actions make: the one whose gestures they all are, the noise cycle on the tap being any of them. Null for a mix of its own. */
    private fun ui4Name(side: String): String? {
        val ids = SIDE_GESTURES.getValue(side)
        return ui4[side].orEmpty().entries.firstOrNull { (set, actions) ->
            actions.withIndex().all { (i, action) ->
                action == null || gestures[ids[i]] == action || set == AMBIENT && i == 0 && gestures[ids[i]] in NOISE_CYCLES
            }
        }?.key
    }

    private fun ui4Row(side: String, key: String): List<Setting> {
        val sets = ui4[side] ?: return emptyList()
        if (ui4Ids(side).none { it in gestures }) return emptyList()
        return listOf(Setting.Choice(key, ui4Name(side), TOUCH_SETS.filter { it in sets }))
    }

    /** The headphones' action button and touch panel, each with its own sets. */
    fun ui4HeadphoneRows(): List<Setting> = if (model.form != Form.HEADPHONES) emptyList() else ui4Row("left", UI4_BUTTON) + ui4Row("right", UI4_PANEL)

    /**
     * One side set to [option], as the page writes it (yp.l.c): only the gestures the set lists. The ambient set keeps the noise cycle the tap already
     * has. Protocol 4 takes one feature a gesture (`General4Control.setGestureStatus`), the others the `77` write.
     */
    private fun ui4Touch(side: String, option: String): JblFrame? {
        val actions = ui4[side]?.get(option) ?: return null
        val ids = SIDE_GESTURES.getValue(side)
        val pairs = actions.withIndex().mapNotNull { (i, action) ->
            var value = action ?: return@mapNotNull null
            if (option == AMBIENT && i == 0) gestures[ids[i]]?.takeIf { it in NOISE_CYCLES }?.let { value = it }
            ids[i] to value
        }
        pairs.forEach { (id, value) -> gestures[id] = value }
        return if (p4) {
            JblP4Packet.set(*pairs.map { (id, value) -> P4_GESTURE.getValue(id) to byteArrayOf(value.toByte()) }.toTypedArray())
        } else {
            JblPacket.of(JblCommand.GESTURES, SET, *pairs.flatMap { (id, value) -> listOf(ID_WIRE.getValue(id), value) }.toIntArray())
        }
    }

    /** The touch set of one earbud ("left" or "right"), as JBL's gesture page offers them. */
    fun touchRows(side: String): List<Setting> {
        if (has(GESTURES_OLD)) return oldTouchRows(side)
        if (ui4.isNotEmpty()) return if (model.form == Form.HEADPHONES) emptyList() else ui4Row(side, TOUCH_KEYS.getValue(side))
        if (!has(GESTURES)) return emptyList()
        val ids = SIDE_GESTURES.getValue(side)
        if (ids.none { it in gestures }) return emptyList()
        return listOf(Setting.Choice(TOUCH_KEYS.getValue(side), touchSet(ids), TOUCH_SETS))
    }

    /**
     * The touch sensitivity of each earbud (`customizedbutton` page, `General4Control.setTouchSensitivity`: status 1 and the step), shown where the product's dashboard says it is supported:
     * two or three steps, as the product's `levelLimit` says (the Wave Beam 3 has two, the rest of the models three).
     */
    fun sensitivityRows(): List<Setting> {
        if (!has(TOUCH_SENSITIVITY)) return emptyList()
        val steps = if (0x21AC in model.pids) 2 else 3
        return listOfNotNull(
            sensitivity[0]?.takeIf { it < steps }?.let { Setting.Level(SENS_LEFT_KEY, it, 0, steps - 1) },
            sensitivity[1]?.takeIf { it < steps }?.let { Setting.Level(SENS_RIGHT_KEY, it, 0, steps - 1) },
        )
    }

    /** The headphones' function button and touch panel (commands 78 and 79), shown once they answer. */
    fun buttonRows(): List<Setting> = listOfNotNull(
        functionButton?.takeIf { has(FUNCTION_BUTTON) }?.let { Setting.Choice(FUNCTION_KEY, FUNCTION_NAMES[it], FUNCTION_NAMES.values.toList()) },
        touchPanel?.takeIf { has(TOUCH_PANEL) }?.let { Setting.Choice(PANEL_KEY, PANEL_NAMES[it], PANEL_NAMES.values.toList()) },
    )

    /** The Quantum headsets' two dials and button (`HeadQuantumGestureCard`'s page): the gestures 55, 56 and 64 and the function each is set to. */
    fun dialRows(): List<Setting> {
        if (!has(QUANTUM_DIALS)) return emptyList()
        return DIALS.mapNotNull { (key, id) ->
            val action = gestures[id] ?: return@mapNotNull null
            val options = if (id == DIAL_BUTTON) BUTTON_ACTIONS.values.toList() else DIAL_ACTIONS.values.toList()
            Setting.Choice(key, (if (id == DIAL_BUTTON) BUTTON_ACTIONS else DIAL_ACTIONS)[action] ?: NONE, options)
        }
    }

    /** A function written to a dial or the button; a dial cannot take what the other dial has (JBL's page greys it out). */
    private fun dial(key: String, option: String): JblFrame? {
        val id = DIALS[key] ?: return null
        val actions = if (id == DIAL_BUTTON) BUTTON_ACTIONS else DIAL_ACTIONS
        val action = actions.entries.firstOrNull { it.value == option }?.key ?: return null
        if (id != DIAL_BUTTON && action != 0) {
            val other = if (id == DIAL_ONE) DIAL_TWO else DIAL_ONE
            if (gestures[other] == action) return null
        }
        gestures[id] = action
        return JblPacket.of(JblCommand.GESTURES, SET, DIAL_ID_WIRE.getValue(id), action)
    }

    /** The set a side's actions make, named by its tap as JBL's app names it (CustomGesture.generateName), else by its hold. */
    private fun touchSet(ids: List<Int>): String {
        return setName(gestures[ids[0]] ?: 0).takeUnless { it == NONE } ?: setName(gestures[ids[3]] ?: 0)
    }

    private fun setName(action: Int): String = when (action) {
        0 -> NONE
        ACTION_VOLUME_UP -> VOLUME
        ACTION_PLAY_PAUSE_VA -> PLAYBACK
        in NOISE_CYCLES -> AMBIENT
        // Play/pause alone, a voice assistant set or the sports set: from JBL's other gesture pages.
        ACTION_PLAY_PAUSE, ACTION_SPORTS, in ASSISTANTS -> OTHER
        else -> NONE
    }

    private fun smartRow(): Setting.Choice? {
        if (!has(SMART_AV)) return null
        val now = smartSwitch ?: return null
        val modes = model.smartAudioVideo
        // As JBL's app compares them: the first three numbers, and the fourth only where the model gives four.
        val current = modes.entries.firstOrNull { (_, v) -> v.indices.all { now.getOrNull(it) == v[it] } }?.key
        return Setting.Choice(SMART_KEY, current?.let { SMART_NAMES[it] }, SMART_ORDER.filter { it in modes }.map { SMART_NAMES.getValue(it) })
    }

    /** The frames for a change to one of these rows, or null when the change is not one of them. */
    fun change(change: SettingChange): List<JblFrame>? = kit.change(change) ?: changeOwn(change)

    private fun changeOwn(change: SettingChange): List<JblFrame>? = when (change) {
        is SettingChange.Toggle -> when (change.key) {
            PROMPTS_KEY -> listOf(prompts(change.on))
            SAFE_SOUND_KEY -> listOf(safe(change.on))
            LIMITER_KEY -> listOf(limit(change.on))
            HI_RES_KEY -> listOf(hiResSet(change.on))
            LOW_EQ_KEY -> listOf(lowEq(change.on))
            ADAPTIVE_KEY -> listOf(advanced(ADVANCED_ADAPTIVE, JblP4.FEATURE_ADAPTIVE_ANC, change.on).also { adaptiveAnc = change.on })
            COMPENSATION_KEY -> listOf(advanced(ADVANCED_AUTO_COMPENSATION, JblP4.FEATURE_AUTO_COMPENSATION, change.on).also { autoCompensation = change.on })
            LEAKAGE_KEY -> listOf(JblPacket.of(JblCommand.NOISE_MODES, ADVANCED_SET, ADVANCED_LEAKAGE, if (change.on) 1 else 0)).also { leakageComp = change.on }
            EAR_CANAL_KEY -> listOf(JblPacket.of(JblCommand.NOISE_MODES, ADVANCED_SET, ADVANCED_EAR_CANAL, if (change.on) 1 else 0)).also { earCanalComp = change.on }
            MUTE_LEFT, MUTE_RIGHT -> mute(change.key == MUTE_LEFT, change.on)
            HOTWORD_KEY -> if (model.hotword) listOf(JblPacket.of(JblCommand.HOTWORD, SET, JblAssistant.ALEXA, if (change.on) 1 else 0)).also { hotWord[JblAssistant.ALEXA] = change.on } else null
            else -> null
        }
        is SettingChange.Choice -> when (change.key) {
            TOUCH_LEFT -> if (has(GESTURES_OLD)) oldTouch("left", change.option) else (if (ui4.isNotEmpty()) ui4Touch("left", change.option) else touch("left", change.option))?.let(::listOf)
            TOUCH_RIGHT -> if (has(GESTURES_OLD)) oldTouch("right", change.option) else (if (ui4.isNotEmpty()) ui4Touch("right", change.option) else touch("right", change.option))?.let(::listOf)
            UI4_BUTTON -> ui4Touch("left", change.option)?.let(::listOf)
            UI4_PANEL -> ui4Touch("right", change.option)?.let(::listOf)
            SMART_KEY -> smart(change.option)?.let(::listOf)
            SPATIAL_KEY -> listOf(spatial(change.option))
            VOICE_AWARE_KEY -> voiceAware(change.option)
            EFFECT_KEY -> effectSet(change.option)?.let(::listOf)
            TALK_KEY -> listOf(talk(change.option))
            FUNCTION_KEY -> FUNCTION_NAMES.entries.firstOrNull { it.value == change.option }?.key?.let { c -> functionButton = c; listOf(JblPacket.of(JblCommand.FUNCTION_BUTTON, SET, 1, c)) }
            PANEL_KEY -> PANEL_NAMES.entries.firstOrNull { it.value == change.option }?.key?.let { c -> touchPanel = c; listOf(JblPacket.of(JblCommand.TOUCH_PANEL, SET, 1, c)) }
            // CmdGen.genSetANCSubModes: the sub-command 00 and the sub-mode.
            ANC_STYLE_KEY -> if (race) null else STYLE_NAMES.entries.firstOrNull { it.value == change.option && has(ANC_STYLE) && (model.ancSubModes.isEmpty() || it.value in model.ancSubModes) }?.key?.let { c -> ancStyle = c; listOf(JblPacket.of(JblCommand.NOISE_MODES, SET, c)) }
            DIAL_ONE_KEY, DIAL_TWO_KEY, BUTTON_KEY -> dial(change.key, change.option)?.let(::listOf)
            else -> null
        }
        is SettingChange.Level -> when (change.key) {
            BALANCE_KEY -> listOf(balance(change.value + BALANCE_MIN))
            SENS_LEFT_KEY, SENS_RIGHT_KEY -> {
                val left = change.key == SENS_LEFT_KEY
                sensitivity[if (left) 0 else 1] = change.value
                listOf(JblP4Packet.set((if (left) JblP4.FEATURE_LEFT_TOUCH_SENSITIVITY else JblP4.FEATURE_RIGHT_TOUCH_SENSITIVITY) to JblP4Packet.statusLevel(true, change.value)))
            }
            else -> null
        }
        is SettingChange.Press -> if (change.key == FIND_KEY) find(!finding) else null
        is SettingChange.Remove, is SettingChange.Preset -> null
    }

    /** The reads that confirm a change to [key]: the one [readBack] names, or on the older gesture variant the four it reads. */
    fun readBacks(key: String): List<JblFrame> =
        if (has(GESTURES_OLD) && (key == TOUCH_LEFT || key == TOUCH_RIGHT)) oldGestureReads() else listOfNotNull(readBack(key))

    /** The read that confirms a change to [key]. */
    fun readBack(key: String): JblFrame? {
        kit.readBack(key)?.let { return it }
        if (race) {
            return when (key) {
                SMART_KEY -> RacePacket.of(JblRace.KEY_EVENT, JblRace.KEY_SMART_SWITCH_GET and 0xFF, JblRace.KEY_SMART_SWITCH_GET shr 8)
                PROMPTS_KEY -> RacePacket.configGet(JblRace.CONFIG_PROMPT_LANGUAGE)
                BALANCE_KEY -> RacePacket.of(JblRace.BALANCE_GET)
                VOICE_AWARE_KEY -> RacePacket.configGet(JblRace.CONFIG_SIDETONE)
                SAFE_SOUND_KEY -> RacePacket.of(JblRace.SAFE_SOUND_GET)
                SPATIAL_KEY -> RacePacket.of(JblRace.SPATIAL_GET)
                EFFECT_KEY -> RacePacket.configGet(JblRace.CONFIG_VOICE_EQ)
                LIMITER_KEY -> RacePacket.of(JblRace.LIMITER_GET)
                TALK_KEY -> RacePacket.of(JblRace.SMART_TALK_GET)
                HI_RES_KEY -> RacePacket.of(JblRace.HI_RES_GET)
                LOW_EQ_KEY -> RacePacket.of(JblRace.LOW_VOLUME_EQ_GET)
                else -> null
            }
        }
        if (p4) {
            val f = when (key) {
                SMART_KEY -> JblP4.FEATURE_SMART_SWITCH
                PROMPTS_KEY -> JblP4.FEATURE_VOICE_PROMPT
                BALANCE_KEY -> JblP4.FEATURE_BALANCE
                VOICE_AWARE_KEY -> JblP4.FEATURE_SIDETONE
                SAFE_SOUND_KEY -> JblP4.FEATURE_MAX_VOLUME_LIMIT
                SPATIAL_KEY -> JblP4.FEATURE_SPATIAL_SCENE
                EFFECT_KEY -> JblP4.FEATURE_SOUND_EFFECT
                LIMITER_KEY -> JblP4.FEATURE_AUDIO_LIMITER
                TALK_KEY -> JblP4.FEATURE_SMART_TALK
                HI_RES_KEY -> JblP4.FEATURE_HI_RES
                ADAPTIVE_KEY -> JblP4.FEATURE_ADAPTIVE_ANC
                LOW_EQ_KEY -> JblP4.FEATURE_LOW_VOLUME_EQ
                COMPENSATION_KEY -> JblP4.FEATURE_AUTO_COMPENSATION
                else -> return null
            }
            return JblP4Packet.get(listOf(f))
        }
        return when (key) {
            SMART_KEY -> smartRead()
            PROMPTS_KEY -> JblPacket.of(JblCommand.VOICE_PROMPTS, PROMPT_READ)
            BALANCE_KEY -> JblPacket.of(JblCommand.BALANCE, READ)
            VOICE_AWARE_KEY -> JblPacket.of(JblCommand.VOICE_AWARE, READ)
            SAFE_SOUND_KEY -> JblPacket.of(JblCommand.SAFE_SOUND, READ)
            SPATIAL_KEY -> JblPacket.of(JblCommand.SPATIAL, READ)
            TALK_KEY -> JblPacket.of(JblCommand.SPEAK_TO_CHAT, READ)
            TOUCH_LEFT, TOUCH_RIGHT, UI4_BUTTON, UI4_PANEL, DIAL_ONE_KEY, DIAL_TWO_KEY, BUTTON_KEY ->
                if (p4) JblP4Packet.get(ui4Ids().map { P4_GESTURE.getValue(it) }) else gestureRead()
            FUNCTION_KEY -> JblPacket.of(JblCommand.FUNCTION_BUTTON, READ)
            PANEL_KEY -> JblPacket.of(JblCommand.TOUCH_PANEL, READ)
            ANC_STYLE_KEY -> JblPacket.of(JblCommand.NOISE_MODES, READ)
            HOTWORD_KEY -> JblPacket.of(JblCommand.HOTWORD, READ)
            ADAPTIVE_KEY, COMPENSATION_KEY, LEAKAGE_KEY, EAR_CANAL_KEY -> JblPacket.of(JblCommand.NOISE_MODES, ADVANCED_READ)
            LOW_EQ_KEY -> if (model.family == JblModel.Family.DIRECT) {
                JblPacket.of(JblCommand.LOW_VOLUME_EQ, READ)
            } else {
                JblPacket.featureGet(listOf(JblFeature.LOW_VOLUME_EQ))
            }
            EFFECT_KEY -> JblPacket.featureGet(listOf(JblFeature.SOUND_EFFECT))
            LIMITER_KEY -> JblPacket.featureGet(listOf(JblFeature.AUDIO_LIMITER))
            HI_RES_KEY -> JblPacket.featureGet(listOf(JblFeature.HI_RES))
            else -> null
        }
    }

    /** A level on command 91 (`AdvancedAncCmd.toBytesSet`: the type 04 for noise cancelling, A1 for Ambient Aware, then the step). */
    fun levelWrite(anc: Boolean, step: Int): JblFrame {
        if (anc) ancLevel = step else aaLevel = step
        return JblPacket.of(JblCommand.NOISE_MODES, ADVANCED_SET, if (anc) ADVANCED_MANUAL_LEVEL else ADVANCED_AA_LEVEL, step)
    }

    /** One advanced noise cancelling switch: a type and its value on command 91, or its protocol 4 feature (General4Control.setAdvanceAnc). */
    private fun advanced(type: Int, feature: Int, on: Boolean): JblFrame = if (p4) {
        JblP4Packet.set(feature to JblP4Packet.statusLevel(on, JblP4.IGNORE_LEVEL))
    } else {
        JblPacket.of(JblCommand.NOISE_MODES, ADVANCED_SET, type, if (on) 1 else 0)
    }

    private fun gestureRead(): JblFrame = JblPacket.of(JblCommand.GESTURES, 1, ALL_GESTURES)

    /**
     * One earbud's four gestures set to [option]'s actions (CustomGesture's sets, with the voice assistant JBL's
     * app uses by default). The noise set keeps the cycle the earbud's tap already has.
     */
    private fun touch(side: String, option: String): JblFrame? {
        val ids = SIDE_GESTURES.getValue(side)
        val noise = gestures[ids[0]]?.takeIf { it in NOISE_CYCLES } ?: model.gestureNoise
        val actions = when (option) {
            PLAYBACK -> listOf(ACTION_PLAY_PAUSE_VA, ACTION_NEXT, ACTION_PREVIOUS, holdAction(option))
            AMBIENT -> listOf(noise, ACTION_TALK_THRU, 0, holdAction(option))
            VOLUME -> listOf(ACTION_VOLUME_UP, ACTION_VOLUME_DOWN, 0, holdAction(option))
            NONE -> listOf(0, 0, 0, 0)
            else -> return null
        }
        val pairs = ids.zip(actions).flatMap { (id, action) ->
            gestures[id] = action
            listOf(ID_WIRE.getValue(id), action)
        }
        return JblPacket.of(JblCommand.GESTURES, SET, *pairs.toIntArray())
    }

    // ---- the older gesture variant (Live300TwsSdkControl with ProtocolVersion.VERSION_OLD) -------------------------------------------------------------

    /** The four gestures JBL's app reads (BesDeviceStatusControl, case 14): the left and right forward swipes and the right double and triple tap, one frame each. */
    private fun oldGestureReads(): List<JblFrame> = OLD_READS.map { JblPacket.of(JblCommand.GESTURE_OLD_GET, READ, it) }

    /**
     * A side's set as far as the earbuds tell it: the one last written in this connection, else for the right earbud what its double tap answered (the only one of the
     * four reads that tells a set apart: 5 playback, 4 TalkThru under noise control, 2 volume). JBL's app keeps its own record of the sets (storage), which PairFree
     * does not have, and reads nothing of the left earbud's.
     */
    private fun oldSetName(side: String): String? {
        oldChosen[side]?.let { return it }
        if (side != "right") return null
        return when (oldGestures[OLD_RIGHT_DOUBLE]) {
            ACTION_NEXT -> PLAYBACK
            ACTION_TALK_THRU -> AMBIENT
            ACTION_VOLUME_DOWN -> VOLUME
            else -> null
        }
    }

    private fun oldTouchRows(side: String): List<Setting> {
        if (oldGestures.isEmpty() && oldChosen.isEmpty()) return emptyList()
        return listOf(Setting.Choice(TOUCH_KEYS.getValue(side), oldSetName(side), OLD_SETS))
    }

    /**
     * One earbud's gestures and their actions for [option], in the order JBL's settings page builds them (`AppUtils.setCommandAiRoHaGesture`, not Airoha): the hold is the phone's
     * voice assistant's (161) while that is the choice, else nothing (the playback set holds for the assistant chosen instead, `holdAction`'s way is the gesture card's).
     */
    private fun oldSet(side: String, option: String): List<Pair<Int, Int>>? {
        val left = side == "left"
        val (tap, double, triple, hold) = SIDE_GESTURES.getValue(side)
        val phone = assistant.let { it == null || it == 0 || it == ASSISTANT_PHONE }
        val holdA = if (phone) ACTION_ASSISTANT else 0
        return when (option) {
            PLAYBACK -> listOf(tap to ACTION_PLAY_PAUSE, double to ACTION_NEXT, triple to ACTION_PREVIOUS, hold to holdA)
            // The Live 300TWS' tap is Ambient Aware (3), where the other models' is the noise cycle.
            AMBIENT -> if (left) listOf(tap to OLD_AMBIENT_TAP, double to ACTION_TALK_THRU, triple to 0, hold to holdA) else listOf(tap to OLD_AMBIENT_TAP, triple to 0, double to ACTION_TALK_THRU, hold to holdA)
            VOLUME -> listOf(tap to ACTION_VOLUME_UP, double to ACTION_VOLUME_DOWN, triple to 0, hold to holdA)
            VOICE_ASSISTANT -> when (assistant) {
                ASSISTANT_GOOGLE -> listOf(tap to 162, double to 163, hold to ACTION_GOOGLE, triple to 0)
                ASSISTANT_ALEXA -> listOf(tap to 0, hold to ACTION_ALEXA, double to 0, triple to 0)
                ASSISTANT_XIAOWEI, ASSISTANT_AIROHA_XIAOWEI -> listOf(tap to 167, double to 0, triple to 0, hold to ACTION_XIAOWEI)
                else -> listOf(tap to 160, hold to ACTION_ASSISTANT, double to 0, triple to 0)
            }
            NONE -> listOf(double to 0, triple to 0, tap to 0, hold to 0)
            else -> null
        }
    }

    /**
     * A set written one frame a gesture (`BesDeviceStatusControl` case 15, `genSetGestureControlOld71`): the enable byte, the gesture's byte and the action. The voice assistant is
     * on one earbud at a time (`em.o`): when the other side has it, that side goes to playback (the right) or noise control (the left) in the same write.
     */
    private fun oldTouch(side: String, option: String): List<JblFrame>? {
        var list = oldSet(side, option) ?: return null
        val other = if (side == "left") "right" else "left"
        val sides = mutableListOf(side to option)
        if (option == VOICE_ASSISTANT && oldSetName(other) == VOICE_ASSISTANT) {
            list = list + (oldSet(other, if (other == "right") PLAYBACK else AMBIENT) ?: return null)
            sides += other to if (other == "right") PLAYBACK else AMBIENT
        }
        sides.forEach { (s, o) -> oldChosen[s] = o }
        return list.map { (id, action) ->
            oldGestures[ID_WIRE.getValue(id)] = action
            JblPacket.of(JblCommand.GESTURE_OLD_SET, OLD_ENABLE, ID_WIRE.getValue(id), action)
        }
    }

    private fun smart(option: String): JblFrame? {
        val mode = SMART_NAMES.entries.firstOrNull { it.value == option }?.key ?: return null
        val v = model.smartAudioVideo[mode] ?: return null
        // Three numbers leave the fourth at 65535, as JBL's app writes them.
        val all = (v + List(4) { NO_LATENCY }).take(4)
        smartSwitch = all
        if (race) {
            // The key code, AAC and SBC (two bytes each) and the latencies (four bytes each), low first (MmiStage_SmartSwitchStatus_Set_param).
            val key = JblRace.KEY_SMART_SWITCH_SET
            val bytes = listOf(key and 0xFF, key shr 8) + all.take(2).flatMap { listOf(it and 0xFF, (it shr 8) and 0xFF) } +
                all.drop(2).flatMap { n -> (0 until 4).map { (n shr (8 * it)) and 0xFF } }
            return RacePacket.of(JblRace.KEY_EVENT, *bytes.toIntArray())
        }
        return if (p4) {
            JblP4Packet.set(JblP4.FEATURE_SMART_SWITCH to all.flatMap { listOf(it and 0xFF, it shr 8) }.map { it.toByte() }.toByteArray())
        } else if (model.besSmartSwitch) {
            JblPacket.of(JblCommand.SMART_SWITCH_BES, *all.flatMap { listOf(it and 0xFF, it shr 8) }.toIntArray())
        } else {
            JblPacket.of(JblCommand.SMART_SWITCH, SET, *all.flatMap { listOf(it and 0xFF, it shr 8) }.toIntArray())
        }
    }

    /** The read of Smart Audio & Video: `82` with no payload on the BES models, `80 01` on the others. */
    private fun smartRead(): JblFrame =
        if (model.besSmartSwitch) JblPacket.of(JblCommand.SMART_SWITCH_BES_REQ) else JblPacket.of(JblCommand.SMART_SWITCH, READ)

    private fun prompts(on: Boolean): JblFrame {
        voicePrompts = on
        // Airoha: JBL's switch picks spoken prompts (language 0) or tones (255), never no prompts (MmiStage_SetVpLanguageIndex).
        if (race) return RacePacket.configSet(JblRace.CONFIG_PROMPT_LANGUAGE, if (on) JblRace.PROMPT_SPOKEN else JblRace.PROMPT_TONES)
        return if (p4) {
            JblP4Packet.set(JblP4.FEATURE_VOICE_PROMPT to JblP4Packet.statusLevel(on, voicePromptLevel))
        } else {
            JblPacket.of(JblCommand.VOICE_PROMPTS, PROMPT_SET, if (on) 1 else 0)
        }
    }

    private fun balance(level: Int): JblFrame {
        val l = level.coerceIn(BALANCE_MIN, BALANCE_MAX)
        // The middle is no balance at all, which JBL's switch turns off.
        val on = l != BALANCE_MIDDLE
        balanceOn = on
        balanceLevel = l
        if (race) return RacePacket.of(JblRace.BALANCE_SET, if (on) 1 else 0, l)
        return if (p4) {
            JblP4Packet.set(JblP4.FEATURE_BALANCE to JblP4Packet.statusLevel(on, l - P4_BALANCE_OFFSET))
        } else {
            JblPacket.of(JblCommand.BALANCE, SET, BALANCE_STATUS, if (on) 1 else 0, BALANCE_VALUE, l)
        }
    }

    private fun voiceAware(option: String): List<JblFrame> {
        val level = LEVELS.entries.firstOrNull { it.value == option }?.key
        val on = level != null
        val l = level ?: voiceAwareLevel?.takeIf { it in LEVELS } ?: LEVEL_MID
        voiceAwareOn = on
        voiceAwareLevel = l
        // Airoha: the sidetone's switch, then its level (two bytes), as the SDK's setVoiceAwareStatus writes them.
        if (race) return listOf(RacePacket.configSet(JblRace.CONFIG_SIDETONE, if (on) 1 else 0), RacePacket.configSet(JblRace.CONFIG_SIDETONE_LEVEL, l and 0xFF, l shr 8))
        return listOf(
            if (p4) {
                JblP4Packet.set(JblP4.FEATURE_SIDETONE to JblP4Packet.statusLevel(on, l))
            } else {
                JblPacket.of(JblCommand.VOICE_AWARE, SET, l, if (on) 1 else 0)
            },
        )
    }

    private fun safe(on: Boolean): JblFrame {
        safeSound = on
        if (race) return RacePacket.of(JblRace.SAFE_SOUND_SET, if (on) 1 else 0)
        return if (p4) {
            JblP4Packet.set(JblP4.FEATURE_MAX_VOLUME_LIMIT to JblP4Packet.statusLevel(on, safeSoundLevel))
        } else {
            JblPacket.of(JblCommand.SAFE_SOUND, SET, SAFE_SOUND_STATUS, if (on) 1 else 0)
        }
    }

    private fun spatial(option: String): JblFrame {
        val type = SPATIAL_TYPES.entries.firstOrNull { it.value == option }?.key
        val on = type != null
        val t = type ?: spatialType?.takeIf { it in SPATIAL_TYPES } ?: MOVIE
        spatialOn = on
        spatialType = t
        if (race) return RacePacket.of(JblRace.SPATIAL_SET, if (on) 1 else 0, t)
        return if (p4) {
            // Protocol 4 numbers movie 1 and music 2 (General4Control.set3DSpatialStatus).
            JblP4Packet.set(JblP4.FEATURE_SPATIAL_SCENE to JblP4Packet.statusLevel(on, P4_SPATIAL.getValue(t)))
        } else {
            JblPacket.of(JblCommand.SPATIAL, SET, if (on) 1 else 0, t)
        }
    }

    private fun effectSet(option: String): JblFrame? {
        val names = model.effects.ifEmpty { DEFAULT_EFFECTS }
        val index = names.indexOf(option)
        if (index < 0 && option != OFF) return null
        val on = index >= 0
        val e = if (on) index else effect ?: 0
        if (race) {
            // The voice EQ setting's sound effect numbers (5 standard, 6 treble, 7 bass); there is no off.
            val number = JblRace.SOUND_EFFECTS[option] ?: return null
            effectOn = true
            effect = e
            return RacePacket.configSet(JblRace.CONFIG_VOICE_EQ, number)
        }
        effectOn = on
        effect = e
        return if (p4) {
            JblP4Packet.set(JblP4.FEATURE_SOUND_EFFECT to JblP4Packet.statusLevel(on, e))
        } else {
            JblPacket.featureSet(JblFeature.SOUND_EFFECT, if (on) 1 else 0, e)
        }
    }

    private fun limit(on: Boolean): JblFrame {
        limiter = on
        if (race) return RacePacket.of(JblRace.LIMITER_SET, if (on) 1 else 0)
        return if (p4) {
            JblP4Packet.set(JblP4.FEATURE_AUDIO_LIMITER to JblP4Packet.statusLevel(on, JblP4.IGNORE_LEVEL))
        } else {
            JblPacket.featureSet(JblFeature.AUDIO_LIMITER, if (on) 1 else 0)
        }
    }

    private fun hiResSet(on: Boolean): JblFrame {
        hiRes = on
        if (race) return RacePacket.of(JblRace.HI_RES_SET, if (on) 1 else 0)
        return if (p4) {
            JblP4Packet.set(JblP4.FEATURE_HI_RES to JblP4Packet.statusLevel(on, JblP4.IGNORE_LEVEL))
        } else {
            JblPacket.featureSet(JblFeature.HI_RES, if (on) 1 else 0)
        }
    }

    /** Low volume EQ: command 9E on the direct family (LowEQCompensationCmd), a feature record or protocol 4 feature on the others. */
    private fun lowEq(on: Boolean): JblFrame {
        lowVolumeEq = on
        val v = if (on) 1 else 0
        return when (model.family) {
            JblModel.Family.DIRECT -> JblPacket.of(JblCommand.LOW_VOLUME_EQ, SET, v)
            JblModel.Family.FEATURE -> JblPacket.featureSet(JblFeature.LOW_VOLUME_EQ, v)
            JblModel.Family.P4 -> JblP4Packet.set(JblP4.FEATURE_LOW_VOLUME_EQ to JblP4Packet.statusLevel(on, JblP4.IGNORE_LEVEL))
            JblModel.Family.AIROHA -> RacePacket.of(JblRace.LOW_VOLUME_EQ_SET, v)
        }
    }

    private fun talk(option: String): JblFrame {
        val seconds = option.toIntOrNull()
        val on = seconds != null
        val s = seconds ?: talkSeconds?.takeIf { it in TALK_SECONDS } ?: TALK_SECONDS.first()
        talkOn = on
        talkSeconds = s
        if (race) return RacePacket.of(JblRace.SMART_TALK_SET, if (on) 1 else 0, s)
        return if (p4) {
            JblP4Packet.set(JblP4.FEATURE_SMART_TALK to JblP4Packet.statusLevel(on, s))
        } else {
            JblPacket.of(JblCommand.SPEAK_TO_CHAT, SET, if (on) 1 else 0, s)
        }
    }

    /** Starts both earbuds beeping, or stops them. */
    private fun find(start: Boolean): List<JblFrame> {
        finding = start
        mutedLeft = false
        mutedRight = false
        return beep(left = start, right = start)
    }

    private fun mute(left: Boolean, muted: Boolean): List<JblFrame>? {
        if (!finding) return null
        if (left) mutedLeft = muted else mutedRight = muted
        return when {
            p4 -> beep(!mutedLeft, !mutedRight)
            race -> listOf(findMe(left, !muted))
            // One earbud changed, the other left as it is (FF), as JBL's LEFT_SILENT and LEFT_BEEPING write it.
            model.findStatus -> listOf(findStatus(if (left) !muted else null, if (left) null else !muted), FIND_STATUS_READ)
            else -> listOf(JblPacket.of(JblCommand.BEEPING, beepValue(left, !muted)))
        }
    }

    /**
     * Airoha's find me (MmiStageFindMe): whether to blink (PairFree never asks), whether to ring, and the earbud, 0 the
     * left and 1 the right as JBL's adapter numbers them.
     */
    private fun findMe(left: Boolean, on: Boolean): JblFrame = RacePacket.of(JblRace.FIND_ME, 0, if (on) 1 else 0, if (left) 0 else 1)

    /** The frames that leave the left and right earbuds beeping or not. */
    private fun beep(left: Boolean, right: Boolean): List<JblFrame> {
        if (race) return listOf(findMe(true, left), findMe(false, right))
        if (p4) {
            // One byte: bit 7 the case, 6 the right, 5 the left, and the bits below set (BitListFeature).
            val value = ((if (right) 1 else 0) shl 6) or ((if (left) 1 else 0) shl 5) or 0x1F
            return listOf(JblP4Packet.set(JblP4.FEATURE_FIND_MY_BUDS to byteArrayOf(value.toByte())))
        }
        // Both earbuds in one write, then the read JBL's app sends after it (setFindMyBuds, getFindMyBuds).
        if (model.findStatus) return listOf(findStatus(left, right), FIND_STATUS_READ)
        // One earbud per command, as JBL's app sends them.
        return listOf(JblPacket.of(JblCommand.BEEPING, beepValue(true, left)), JblPacket.of(JblCommand.BEEPING, beepValue(false, right)))
    }

    /** FIND_ME_STATUS's write (BeepingCmd.toBytesSet): 00, then each earbud 01 to beep, 00 to stop, FF ([null]) to leave as it is. */
    private fun findStatus(left: Boolean?, right: Boolean?): JblPacket =
        JblPacket.of(JblCommand.FIND_ME_STATUS, SET, findByte(left), findByte(right))

    private fun findByte(on: Boolean?): Int = when (on) {
        null -> FIND_LEAVE
        true -> 1
        false -> 0
    }

    private fun beepValue(left: Boolean, on: Boolean): Int = when {
        left && on -> BEEP_LEFT
        left -> STOP_LEFT
        on -> BEEP_RIGHT
        else -> STOP_RIGHT
    }

    private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF
    private fun ByteArray.u16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)
    private fun ByteArray.u32(at: Int): Int = u16(at) or (u16(at + 2) shl 16)

    companion object {
        const val SMART_AV = "smart_audio_video"
        const val VOICE_PROMPTS = "voice_prompts"
        const val BALANCE = "balance"
        const val VOICE_AWARE = "voice_aware"
        const val SAFE_SOUND = "safe_sound"
        const val SPATIAL = "spatial"
        const val SOUND_EFFECT = "sound_effect"
        const val AUDIO_LIMITER = "audio_limiter"
        const val SPEAK_TO_CHAT = "speak_to_chat"
        const val HI_RES = "hi_res"
        const val FIND_BUDS = "find_buds"
        const val GESTURES = "gestures"
        const val GESTURES_OLD = "gestures_old"
        const val ASSISTANT_KEY = "jbl_assistant"
        const val HOTWORD_KEY = "jbl_hotword"
        const val VOICE_ASSISTANT = "voice_assistant"
        const val QUANTUM_DIALS = "quantum_dials"
        const val TOUCH_SENSITIVITY = "touch_sensitivity"
        const val SENS_LEFT_KEY = "jbl_sens_left"
        const val SENS_RIGHT_KEY = "jbl_sens_right"
        const val FUNCTION_BUTTON = "function_button"
        const val TOUCH_PANEL = "touch_panel"
        const val FUNCTION_KEY = "jbl_function_button"
        const val PANEL_KEY = "jbl_touch_panel"
        const val DIAL_ONE_KEY = "jbl_dial_1"
        const val DIAL_TWO_KEY = "jbl_dial_2"
        const val BUTTON_KEY = "jbl_mic_button"
        private val FUNCTION_NAMES = linkedMapOf(1 to "voice_assistant", 2 to "ambient_sound", 3 to "active_mode")
        private val PANEL_NAMES = linkedMapOf(1 to "voice_assistant", 2 to "ambient_sound", 3 to "talk_thru")
        // The Quantum headsets' gestures: the dials (55 game and chat balance, 56 volume in the enum, but each dial takes either) and the microphone button's long press (64), their bytes on the wire
        // (GestureType 19 to 22 through CmdBase.values: 10, 11, 12 and 13 hex) and their functions (GestureActionType 23 to 26 through values_Action: A9 to AC).
        private const val DIAL_ONE = 55
        private const val DIAL_TWO = 56
        private const val DIAL_BUTTON = 64
        private val DIALS = linkedMapOf(DIAL_ONE_KEY to DIAL_ONE, DIAL_TWO_KEY to DIAL_TWO, BUTTON_KEY to DIAL_BUTTON)
        private val DIAL_ID_WIRE = mapOf(DIAL_ONE to 0x10, DIAL_TWO to 0x11, DIAL_BUTTON to 0x13)
        private val DIAL_WIRE = DIAL_ID_WIRE.entries.associate { it.value to it.key }
        private val DIAL_ACTIONS = linkedMapOf(0xAA to "volume", 0xA9 to "game_chat", 0 to NONE)
        private val BUTTON_ACTIONS = linkedMapOf(0xAB to "mic_mute", 0xAC to "led", 0 to NONE)
        const val ADAPTIVE_ANC = "adaptive_anc"
        const val ANC_STYLE = "anc_style"
        const val ANC_STYLE_KEY = "jbl_anc_style"
        // ANCSubModes: 0 off and 2 everyday show as Everyday, 1 sports and 4 active as Active, 3 travel, 5 adaptive (ln.r.o).
        private const val STYLE_EVERYDAY = 2
        private const val STYLE_ACTIVE = 4
        private val STYLE_NAMES = linkedMapOf(5 to "adaptive", 4 to "active", 3 to "travel", 2 to "everyday", 1 to "active", 0 to "everyday")
        private val STYLE_ORDER = listOf("adaptive", "everyday")
        const val LOW_VOLUME_EQ = "low_volume_eq"
        const val LOW_EQ_KEY = "jbl_low_volume_eq"
        const val AUTO_COMPENSATION = "auto_compensation"
        const val ANC_LEVEL = "anc_level"
        const val LEAKAGE_COMP = "leakage_comp"
        const val EAR_CANAL_COMP = "ear_canal_comp"
        const val LEAKAGE_KEY = "jbl_leakage_comp"
        const val EAR_CANAL_KEY = "jbl_ear_canal_comp"
        const val AA_LEVEL = "aa_level"
        const val ADAPTIVE_KEY = "jbl_adaptive_anc"
        const val COMPENSATION_KEY = "jbl_auto_compensation"

        // Advanced noise cancelling on command 91 (AdvancedAncCmd): its sub-commands and the two types PairFree sets.
        private const val ADVANCED_SET = 0x20
        private const val ADVANCED_READ = 0x21
        private const val ADVANCED_RET = 0x22
        private const val ADVANCED_ADAPTIVE = 0x01
        private const val ADVANCED_AUTO_COMPENSATION = 0x08
        private const val ADVANCED_MANUAL_LEVEL = 0x04
        private const val ADVANCED_LEAKAGE = 0x05
        private const val ADVANCED_EAR_CANAL = 0x06
        private const val ADVANCED_AA_LEVEL = 0xA1

        // The rows' keys.
        const val SMART_KEY = "jbl_smart_audio_video"
        const val PROMPTS_KEY = "voice_prompts"
        const val BALANCE_KEY = "balance"
        const val VOICE_AWARE_KEY = "jbl_voice_aware"
        const val SAFE_SOUND_KEY = "jbl_safe_sound"
        const val SPATIAL_KEY = "jbl_spatial"
        const val EFFECT_KEY = "jbl_call_effect"
        const val LIMITER_KEY = "jbl_audio_limiter"
        const val TALK_KEY = "jbl_speak_to_chat"
        const val HI_RES_KEY = "jbl_hi_res"
        const val FIND_KEY = "find"
        const val MUTE_LEFT = "find_mute_left"
        const val MUTE_RIGHT = "find_mute_right"
        const val OFF = "off"
        const val UI4_BUTTON = "jbl_ui4_button"
        const val UI4_PANEL = "jbl_ui4_panel"

        /** The protocol 4 feature of each gesture (`getFeature4ByGestureId`). */
        private val P4_GESTURE = mapOf(1 to 0x0F04, 3 to 0x0F05, 7 to 0x0F06, 49 to 0x0F0A, 2 to 0x0F07, 4 to 0x0F08, 8 to 0x0F09, 50 to 0x0F0C)

        const val TOUCH_LEFT = "jbl_touch_left"
        const val TOUCH_RIGHT = "jbl_touch_right"
        private val TOUCH_KEYS = mapOf("left" to TOUCH_LEFT, "right" to TOUCH_RIGHT)

        // The touch sets (CustomGesture), the ones JBL's gesture page offers first.
        const val PLAYBACK = "playback"
        const val AMBIENT = "ambient"
        const val VOLUME = "volume"
        const val NONE = "none"
        const val OTHER = "other"
        private val TOUCH_SETS = listOf(PLAYBACK, AMBIENT, VOLUME, NONE)

        // The older variant: the settings page's sets, the enable byte of a write, the Live 300TWS' tap for the ambient set and the gesture bytes read (left and right forward swipe, right double and triple tap).
        private val OLD_SETS = listOf(PLAYBACK, AMBIENT, VOLUME, VOICE_ASSISTANT, NONE)
        private const val OLD_ENABLE = 1
        private const val OLD_AMBIENT_TAP = 3
        private const val OLD_RIGHT_DOUBLE = 0x0A
        private val OLD_READS = listOf(0x02, 0x04, OLD_RIGHT_DOUBLE, 0x0B)

        // JBL's gesture ids for each side's tap, double tap, triple tap and hold, and their bytes on the wire
        // (GestureType's order through CmdBase.values).
        private val SIDE_GESTURES = mapOf("left" to listOf(1, 3, 7, 49), "right" to listOf(2, 4, 8, 50))
        private val ID_WIRE = mapOf(1 to 0x06, 3 to 0x07, 7 to 0x08, 49 to 0x0C, 2 to 0x09, 4 to 0x0A, 8 to 0x0B, 50 to 0x0E)
        private val WIRE_GESTURES = ID_WIRE.entries.associate { it.value to it.key }
        private const val ALL_GESTURES = 0xFF

        // Actions (GestureActionType by JBL's ids).
        private const val ACTION_VOLUME_UP = 1
        private const val ACTION_VOLUME_DOWN = 2
        private const val ACTION_TALK_THRU = 4
        private const val ACTION_NEXT = 5
        private const val ACTION_PREVIOUS = 6
        private const val ACTION_PLAY_PAUSE = 8
        private const val ACTION_PLAY_PAUSE_VA = 10
        private const val ACTION_SPORTS = 15
        private const val ACTION_ASSISTANT = 161
        private const val ACTION_GOOGLE = 164
        private const val ACTION_ALEXA = 166
        private const val ACTION_XIAOWEI = 168
        private const val ASSISTANT_GOOGLE = 1
        private const val ASSISTANT_ALEXA = 2
        private const val ASSISTANT_XIAOWEI = 3
        private const val ASSISTANT_AIROHA_XIAOWEI = 4
        private const val ASSISTANT_PHONE = 0xDF
        // Noise cancelling and Ambient Aware, noise cancelling and ambient sound, noise cancelling and off, Ambient Aware and off.
        private val NOISE_CYCLES = setOf(9, 11, 12, 13)
        private val ASSISTANTS = setOf(160, 164, 166, 168)

        /** The feature records and protocol 4 features these settings are read from. */
        val FEATURE_IDS = setOf(JblFeature.SOUND_EFFECT, JblFeature.AUDIO_LIMITER, JblFeature.HI_RES, JblFeature.LOW_VOLUME_EQ)
        val P4_IDS = JblHarmanKit4.IDS + setOf(
            JblP4.FEATURE_SMART_SWITCH, JblP4.FEATURE_VOICE_PROMPT, JblP4.FEATURE_BALANCE, JblP4.FEATURE_SIDETONE,
            JblP4.FEATURE_MAX_VOLUME_LIMIT, JblP4.FEATURE_SPATIAL_SCENE, JblP4.FEATURE_SOUND_EFFECT, JblP4.FEATURE_AUDIO_LIMITER,
            JblP4.FEATURE_SMART_TALK, JblP4.FEATURE_HI_RES, JblP4.FEATURE_ADAPTIVE_ANC, JblP4.FEATURE_AUTO_COMPENSATION,
            JblP4.FEATURE_LOW_VOLUME_EQ,
            JblP4.FEATURE_LEFT_TOUCH_SENSITIVITY, JblP4.FEATURE_RIGHT_TOUCH_SENSITIVITY,
        )

        private val AA_COMMANDS = setOf(
            JblCommand.FUNCTION_BUTTON, JblCommand.TOUCH_PANEL,
            JblCommand.FIND_ME_STATUS,
            JblCommand.SMART_SWITCH, JblCommand.SMART_SWITCH_BES_REPLY, JblCommand.VOICE_PROMPTS, JblCommand.BALANCE, JblCommand.VOICE_AWARE,
            JblCommand.SAFE_SOUND, JblCommand.SPATIAL, JblCommand.SPEAK_TO_CHAT, JblCommand.GESTURES, JblCommand.LOW_VOLUME_EQ,
            JblCommand.GESTURE_OLD_GET_REPLY, JblCommand.HOTWORD,
        )

        // The sub-commands of these Harman commands (CmdBase): 00 set, 01 read, 02 reply; voice prompts 03, 04 and 05.
        private const val SET = 0
        private const val READ = 1
        private const val RET = 2
        private const val PROMPT_SET = 3
        private const val PROMPT_READ = 4
        private const val PROMPT_RET = 5

        // Smart Audio & Video's modes, as JBL's app names them (f0: normal, music, video), and the empty latency.
        private val SMART_ORDER = listOf("normal", "audio", "video")
        private val SMART_NAMES = mapOf("normal" to "standard", "audio" to "audio", "video" to "video")
        private const val NO_LATENCY = 0xFFFF

        // Balance: 84 (left) to 116 (right), 100 in the middle (LeftRightBalanceCard); its record ids.
        private const val BALANCE_MIN = 84
        private const val BALANCE_MAX = 116
        private const val BALANCE_MIDDLE = 100
        private const val P4_BALANCE_OFFSET = 50
        private const val BALANCE_STATUS = 1
        private const val BALANCE_VALUE = 2
        private const val SAFE_SOUND_STATUS = 1

        // VoiceAware's levels (VoiceAwareCard).
        private const val LEVEL_MID = 2
        private val LEVELS = mapOf(1 to "low", LEVEL_MID to "mid", 3 to "high")

        // 3D spatial sound's types (Spatial3DCard), and protocol 4's numbers for them.
        private const val MOVIE = 2
        private val SPATIAL_TYPES = mapOf(1 to "music", MOVIE to "movie", 3 to "game")
        private val P4_SPATIAL = mapOf(1 to 2, MOVIE to 1, 3 to 3)

        // The sound effect's types (SoundEffectType: Standard, TrebleBoost, BassBoost), by the default list.
        private val DEFAULT_EFFECTS = listOf("standard", "treble", "bass")

        // Speak to chat: the seconds before the music comes back (SpeakToChatCard).
        private val TALK_SECONDS = listOf(5, 15, 20)

        // FIND_ME_STATUS's read (BeepingCmd.toBytesReq) and its "leave this earbud" byte.
        private val FIND_STATUS_READ = JblPacket.of(JblCommand.FIND_ME_STATUS, 0x01)
        private const val FIND_LEAVE = 0xFF

        // Command 36's values (CmdBase.values_ear_beeping by BesBeepingType).
        private const val STOP_RIGHT = 0x00
        private const val STOP_LEFT = 0x01
        private const val BEEP_RIGHT = 0x10
        private const val BEEP_LEFT = 0x11
    }
}
