package io.github.omegadestroyer.pairfree.protocol.baseus

import io.github.omegadestroyer.pairfree.protocol.Setting
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.SettingGroup
import io.github.omegadestroyer.pairfree.protocol.SettingTab

/**
 * The settings of Baseus' app's own pages that a few models have (docs/baseus/COMMANDS.md): quick call (`BA 44` to `47`), the
 * hearing break reminder and its quiet hours (`BA A1` to `A4`), personalised noise cancelling (`BA 7C` to `7F`) and the read of
 * whether the high-resolution codec is on (`BA 48`). Each shows once the headphones answer its read.
 */
internal class BaseusExtras(private val product: BaseusProduct) {
    private val quickCall = "Settings" in product.controls || product.modernEarbudPanel
    private val breaks = "Hearing protection" in product.controls
    private val personal = product.modernEarbudPanel && product.hasNoise
    private val codecRead = product.name in CODEC_READ && product.hasEq

    private var callOn: Boolean? = null
    private var callNumber: String? = null
    private var breakOn: Boolean? = null
    private var quiet: Boolean? = null
    private var quietTimes = listOf(22, 0, 7, 0)
    /** 0 off, 1 on; [NEVER] before the first measurement. */
    private var personalState: Int? = null
    private var testing = false
    private var testFailed = false

    /** True while the headphones play a high-resolution codec, which takes no equalizer. */
    var highResolution = false
        private set

    fun start(): List<ByteArray> = buildList {
        if (codecRead) add(ba(0x48))
        if (quickCall) add(ba(0x44))
        if (breaks) {
            add(ba(0xa1))
            add(ba(0xa3))
        }
        if (personal) add(ba(0x7c))
    }

    fun replySize(code: Int): Int? = when {
        codecRead && code == 0x48 -> 1
        quickCall && code in listOf(0x44, 0x45, 0x47) -> 1
        breaks && code in listOf(0xa1, 0xa2, 0xa4) -> 1
        breaks && code == 0xa3 -> 5
        personal && code in 0x7c..0x7f -> 1
        else -> null
    }

    /** Takes a reply of one of these settings; true when it was one. */
    fun receive(opcode: Int, payload: ByteArray, outbox: MutableList<ByteArray>): Boolean {
        val value = payload[0].u8()
        val on = value == 1
        when {
            codecRead && opcode == 0x48 -> highResolution = value == HIGH_RESOLUTION
            quickCall && opcode == 0x44 -> {
                if (callOn != on && on) outbox.add(ba(0x46))
                callOn = on
            }
            quickCall && opcode == 0x46 -> callNumber = payload.map { it.u8() }.takeIf { d -> d.all { it in 0..9 } }?.joinToString("")
            quickCall && (opcode == 0x45 || opcode == 0x47) -> Unit
            breaks && opcode == 0xa1 -> breakOn = on
            breaks && opcode == 0xa3 -> {
                quiet = on
                val times = payload.drop(1).map { it.u8() }
                if (times.size >= 4 && times[0] in 0..23 && times[2] in 0..23 && times[1] in 0..59 && times[3] in 0..59) quietTimes = times.take(4)
            }
            breaks && (opcode == 0xa2 || opcode == 0xa4) -> Unit
            personal && opcode == 0x7c -> personalState = value.takeIf { it in 0..NEVER }
            personal && opcode == 0x7d -> Unit
            personal && opcode == 0x7f -> if (!on) {
                testing = false
                testFailed = true
            }
            personal && opcode == 0x7e -> {
                testing = false
                testFailed = !on
                // The app switches the new result on, then reads the state again.
                if (on) {
                    outbox.add(ba(0x7d, 1))
                    outbox.add(ba(0x7c))
                }
            }
            else -> return false
        }
        return true
    }

    val groups: List<SettingGroup>
        get() = buildList {
            val noise = buildList<Setting> {
                personalState?.let { state ->
                    if (state != NEVER) add(Setting.Toggle("baseus_personal_anc", state == 1))
                    add(Setting.Action("baseus_anc_test", testing))
                    if (testing || testFailed) add(Setting.Information("baseus_anc_test_state", if (testing) "…" else "✕"))
                }
            }
            if (noise.isNotEmpty()) add(SettingGroup("baseus_personal", SettingTab.HOME, noise))
            val rest = buildList<Setting> {
                breakOn?.let { add(Setting.Toggle("baseus_break_reminder", it)) }
                quiet?.takeIf { breakOn == true }?.let { on ->
                    add(Setting.Toggle("baseus_quiet_hours", on))
                    if (on) {
                        add(Setting.Text("baseus_quiet_start", clock(quietTimes[0], quietTimes[1]), 5))
                        add(Setting.Text("baseus_quiet_end", clock(quietTimes[2], quietTimes[3]), 5))
                    }
                }
                callOn?.let { on ->
                    add(Setting.Toggle("baseus_quick_call", on))
                    if (on) add(Setting.Text("baseus_quick_call_number", callNumber.orEmpty(), NUMBER_LENGTH))
                }
            }
            if (rest.isNotEmpty()) add(SettingGroup("baseus_more", SettingTab.DEVICE, rest))
        }

    fun change(change: SettingChange): List<ByteArray>? {
        val setting = groups.flatMap { it.settings }.firstOrNull { it.key == change.key } ?: return null
        return when {
            change is SettingChange.Press && change.key == "baseus_anc_test" -> {
                if (testing) return emptyList()
                testing = true
                testFailed = false
                listOf(ba(0x7f, 1))
            }
            change is SettingChange.Toggle && change.key == "baseus_personal_anc" -> {
                personalState = flag(change.on)
                listOf(ba(0x7d, flag(change.on)), ba(0x7c))
            }
            change is SettingChange.Toggle && change.key == "baseus_break_reminder" -> {
                breakOn = change.on
                listOf(ba(0xa2, flag(change.on)), ba(0xa1))
            }
            change is SettingChange.Toggle && change.key == "baseus_quiet_hours" -> {
                quiet = change.on
                listOf(quietWrite(change.on, quietTimes), ba(0xa3))
            }
            change is SettingChange.Toggle && change.key == "baseus_quick_call" -> {
                callOn = change.on
                listOfNotNull(ba(0x45, flag(change.on)), ba(0x44), ba(0x46).takeIf { change.on })
            }
            change is SettingChange.Choice && setting is Setting.Text && change.key == "baseus_quick_call_number" -> {
                val number = change.option.trim()
                if (number.isEmpty() || number.length > NUMBER_LENGTH || number.any { it !in '0'..'9' }) return null
                callNumber = number
                listOf(ba(0x47, *IntArray(number.length) { number[it] - '0' }), ba(0x46))
            }
            change is SettingChange.Choice && setting is Setting.Text -> {
                val time = time(change.option) ?: return null
                val next = if (change.key == "baseus_quiet_start") time + quietTimes.drop(2) else quietTimes.take(2) + time
                quietTimes = next
                listOf(quietWrite(true, next), ba(0xa3))
            }
            else -> null
        }
    }

    /** Only the writes the rows above would make. */
    fun allowed(message: ByteArray): Boolean {
        val p = message.drop(2).map { it.u8() }
        val bit = p.size == 1 && p[0] in 0..1
        return when (message[1].u8()) {
            0x45 -> bit && callOn != null
            0x47 -> callOn == true && p.size in 1..NUMBER_LENGTH && p.all { it in 0..9 }
            0x7d -> bit && personalState != null
            0x7f -> p == listOf(1) && personalState != null
            0xa2 -> bit && breakOn != null
            0xa4 -> quiet != null && p.size == 5 && p[0] in 0..1
            else -> false
        }
    }

    /** `BA A4`: the switch, then the start and end as hour and minute; four `FF` when switching off, as the app writes. */
    private fun quietWrite(on: Boolean, t: List<Int>): ByteArray =
        if (on) ba(0xa4, 1, t[0], t[1], t[2], t[3]) else ba(0xa4, 0, 0xff, 0xff, 0xff, 0xff)

    private fun flag(on: Boolean): Int = if (on) 1 else 0
    private fun clock(h: Int, m: Int): String = h.toString().padStart(2, '0') + ":" + m.toString().padStart(2, '0')

    private fun time(text: String): List<Int>? {
        val parts = text.trim().split(':')
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val m = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        return listOf(h, m)
    }

    companion object {
        private const val NEVER = 2
        private const val HIGH_RESOLUTION = 0x0a
        private const val NUMBER_LENGTH = 20
        val REPLIES = setOf(0x44, 0x45, 0x48, 0x7c, 0x7d, 0x7e, 0x7f, 0xa1, 0xa2, 0xa3, 0xa4)

        /** `DeviceManager.U`: the models whose equalizer screens first ask whether the high-resolution codec is on. */
        private val CODEC_READ = setOf(
            "Eli Sport 1", "Baseus Eli Sport 1", "Eli Fit", "Baseus Bowie MC1 Pro", "Baseus Bowie MC2 Air",
            "Baseus Bass EH10 NC", "Baseus Bass BF1 Lite", "Baseus Bass TWS 1", "Baseus Bass WM01s", "Baseus Bass WM02s",
            "Baseus Bass BH1 NC", "Baseus Bass BS1 NC", "Baseus Bass BS2 NC", "Baseus Bowie MC2 S 先锋版", "Baseus Bass BC2s",
            "Baseus Bass E19s", "Baseus Bass GH03", "Baseus Bass BC1", "Baseus Bass BC2", "Baseus Bass BF1",
            "Baseus Bass BH1", "Baseus Bass BS1", "Baseus Bass W04", "Baseus Bass EP10 Pro", "Baseus Bass BC1 星光版",
            "Baseus Bass BP1 Ultra", "Baseus Bass BH1 Air", "Baseus Bass BC1 Lite", "Baseus Bass BP1 Pro", "Baseus Eli Sport2",
            "Baseus Bass BH1 Lite", "Baseus Bass EP10 Ultra", "Baseus AS01 Air", "Baseus Bowie MC2 NC", "Baseus EH10 NC Lite",
            "Baseus NoraClip Air", "Baseus FloClip", "Baseus Bowie M3s", "Baseus Bowie M4s", "Baseus Bowie MC2",
            "Baseus Bowie MH1", "Baseus Bowie MP1", "Baseus Bowie MS1", "Baseus Bowie MC2 S", "Baseus Bass BS2 Lite",
            "Baseus Inspire XC1", "Baseus Inspire XH1", "Baseus Inspire XP1", "Baseus BH1 NC Lite", "Baseus AS01",
            "Baseus Flopods air",
        )
    }
}
