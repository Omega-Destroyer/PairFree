package io.github.omegadestroyer.pairfree.protocol.jbl

/**
 * The voice assistant the earbuds are set to and what JBL's app does to the touch sets when it changes (docs/jbl/PROTOCOL.md section 4.20): `gs.m` (and its twin `gs.e`)
 * write the choice with `setMultiAIStatus`, after rewriting the holds of the touch sets (`sp.a.b`, `xp.p.e`) and, for Alexa on the models that support the hot word, writing
 * the hot word mode. The numbers are `EnumMultiAIStatus` through `CmdBase.values_multi_ai`: 01 Google Assistant, 02 Alexa, 03 and 04 Xiaowei, DF the phone's own.
 */
internal object JblAssistant {
    const val PHONE = 0xDF
    const val GOOGLE = 1
    const val ALEXA = 2
    const val XIAOWEI = 3
    const val AIROHA_XIAOWEI = 4

    /** The choices of the page by name, with the number each is written as. */
    val CODES: Map<String, Int> = linkedMapOf("phone" to PHONE, "google" to GOOGLE, "alexa" to ALEXA, "xiaowei" to XIAOWEI)

    /** The name of the number the earbuds report: the phone's own for 0 (off) and DF, null for one the page does not know. */
    fun name(raw: Int): String? = when (raw) {
        0, PHONE -> "phone"
        GOOGLE -> "google"
        ALEXA -> "alexa"
        XIAOWEI, AIROHA_XIAOWEI -> "xiaowei"
        else -> null
    }

    /** `AppUtils.isDefaultMultiAi`: the phone's own assistant is the choice (off, the default, and Xiaowei's first number on Airoha, whose Xiaowei is 4). */
    fun isPhone(raw: Int?, airoha: Boolean): Boolean = raw == null || raw == 0 || raw == 5 || raw == PHONE || (raw == XIAOWEI && airoha)

    /** The playback set's hold for the assistant (`xp.p.b`, `sp.a.b`): Google Assistant 164, Alexa 166, Xiaowei 168, else the phone's own 161. */
    fun playbackHold(raw: Int?): Int = when (raw) {
        GOOGLE -> 164
        ALEXA -> 166
        XIAOWEI, AIROHA_XIAOWEI -> 168
        else -> 161
    }

    // The sets of `sp.a.C0768a`, which `sp.a.f` names a side by.
    const val PLAYBACK = "playback"
    const val AMBIENT = "ambient"
    const val VOLUME = "volume"
    const val PLAY_PAUSE = "play_pause"
    const val ASSISTANT = "voice_assistant"
    const val SPORTS = "sports"
    const val NONE = "none"

    /** `CustomGesture.generateName`'s name of an action: 0 none, 1 volume, 15 sports, 160 and the assistants' holds the voice assistant, 8 play/pause, 9 to 13 noise control, 10 playback. */
    private fun nameOf(action: Int?): String = when (action) {
        1 -> VOLUME
        15 -> SPORTS
        160, 164, 166, 168 -> ASSISTANT
        8 -> PLAY_PAUSE
        9, 11, 12, 13 -> AMBIENT
        10 -> PLAYBACK
        else -> NONE
    }

    /** The set a side holds: by its tap, else by its hold (`sp.a.d` takes the hold's name for a side whose tap is none). Null when nothing of the side is known. */
    fun setName(tap: Int?, hold: Int?): String? {
        if (tap == null && hold == null) return null
        return nameOf(tap).takeIf { it != NONE } ?: nameOf(hold)
    }

    /**
     * A set's tap, double tap, triple tap and hold for the assistant [raw] (`sp.a.b`): the hold is the phone's own assistant's (161) while that is the choice, the playback set's
     * and the voice assistant's the chosen assistant's. [ull] puts the low latency switch on the triple tap of the noise and volume sets (the Quantum TWS), [tap] keeps the noise cycle
     * the side's tap already has. Null for a set `sp.a.b` does not know, which it writes as four zeros.
     */
    fun actions(set: String, raw: Int, airoha: Boolean, ull: Boolean, tap: Int?): List<Int> {
        val phone = isPhone(raw, airoha)
        val phoneHold = if (phone) 161 else 0
        val noise = if (ull) 14 else 0
        return when (set) {
            PLAYBACK -> listOf(10, 5, 6, playbackHold(raw))
            ASSISTANT -> when (raw) {
                GOOGLE -> listOf(162, 163, 0, 164)
                ALEXA -> listOf(0, 0, 0, 166)
                XIAOWEI, AIROHA_XIAOWEI -> listOf(167, 0, 0, 168)
                else -> listOf(160, 0, 0, 161)
            }
            VOLUME -> listOf(1, 2, noise, phoneHold)
            PLAY_PAUSE -> listOf(8, 5, 6, phoneHold)
            AMBIENT -> listOf(tap?.takeIf { it in NOISE_CYCLES } ?: 11, 4, noise, phoneHold)
            else -> listOf(0, 0, 0, 0)
        }
    }

    private val NOISE_CYCLES = setOf(9, 11, 12, 13)

    /**
     * The gestures JBL's page writes when the assistant becomes [raw] (`gs.m` onOK): with the phone's own assistant both sides' sets are written again for it, with another only the
     * sides on the playback set (the others keep the hold they have). [current] gives each gesture's action by JBL's gesture id (1 left tap, 2 right tap, 3 and 4 double tap, 7 and 8
     * triple tap, 49 and 50 hold); a side nothing is known of is left alone, and so is one on the sports set, which JBL's page would write as zeros. The Airoha models' second long press
     * (5 and 6) is written as 0, after the hold.
     */
    fun rewrite(raw: Int, airoha: Boolean, ull: Boolean, current: (Int) -> Int?): List<Pair<Int, Int>> {
        val phone = isPhone(raw, airoha)
        val out = mutableListOf<Pair<Int, Int>>()
        for (ids in listOf(listOf(1, 3, 7, 49, 5), listOf(2, 4, 8, 50, 6))) {
            val name = setName(current(ids[0]), current(ids[3])) ?: continue
            if (name == SPORTS || !phone && name != PLAYBACK) continue
            val actions = actions(name, raw, airoha, ull, current(ids[0]))
            for (i in 0..3) out += ids[i] to actions[i]
            if (airoha) out += ids[4] to 0
        }
        return out
    }

    /** The right side's playback set on the headphones whose product entry has a customized gesture page (`xp.p.e` with `playbackVoiceAssistantControl`): the product list's actions and the assistant's hold. */
    fun headband(raw: Int): List<Pair<Int, Int>> = listOf(2 to 10, 4 to 5, 8 to 6, 50 to playbackHold(raw))
}
