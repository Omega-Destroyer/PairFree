package io.github.omegadestroyer.pairfree.ui

import io.github.omegadestroyer.pairfree.protocol.Command
import io.github.omegadestroyer.pairfree.protocol.ReportDetail
import io.github.omegadestroyer.pairfree.protocol.SettingChange
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreButtons
import io.github.omegadestroyer.pairfree.protocol.soundcore.SoundcoreTouch
import io.github.omegadestroyer.pairfree.status.StatusChoice

/** What the connected screens can ask for. The app passes its view model; previews pass [NoActions]. */
interface EarbudsActions {
    /** Sends a SET. The change shows at once and is read back from the earbuds afterwards. */
    fun set(command: Command, vararg payload: Int)

    /** Factory reset. Call only from a confirmation the user has just accepted. */
    fun factoryResetConfirmedByUser()

    /** The probe-style report of what the earbuds answered, for the clipboard, with as much of the connection log as [detail] asks. */
    fun deviceReport(detail: ReportDetail = ReportDetail.CONCISE): String

    /** Back to the list of paired earbuds. */
    fun switchEarbuds()

    /** Opens the EQ capture: recording PeatsAudio's curves for a model (docs/DESIGN.md). */
    fun openCapture()

    /** Starts the ear tip fit test; the result arrives in the earbud state. */
    fun startFitTest()

    /** Changes Soundcore touch controls, made from the last state the earbuds sent. */
    fun changeTouch(make: (SoundcoreTouch) -> SoundcoreButtons.Change?)

    /** Puts Soundcore touch actions back to the model's defaults. Call only from a confirmation. */
    fun resetTouch()

    /** Changes one of the brand's own settings (the connection's settings groups). */
    fun changeSetting(change: SettingChange)

    /** Picks the battery notification for the connected earbuds. */
    fun chooseStatus(choice: StatusChoice)

    /** Sets what the notification's button [n] (1 or 2) does for the connected earbuds: [io.github.omegadestroyer.pairfree.status.StatusSettings.NOISE], NONE or a switch's key (issue 72). */
    fun chooseStatusButton(n: Int, action: String)

    /** After the user answered a notification or companion prompt from the Device tab. */
    fun statusChanged()

    /** Sends [frames] as they are on the open channel (the Galaxy Buds' hearing test). */
    fun sendFrames(frames: List<ByteArray>) = Unit

    /** The open channel's hold for JBL's PersoniFi hearing test, or null where the earbuds have none. */
    fun jblPersonifi(): io.github.omegadestroyer.pairfree.brands.PersonifiHost? = null

    /** The open channel's part in Soundcore's HearID test, or null where the earbuds have none. */
    fun soundcoreHearing(): io.github.omegadestroyer.pairfree.brands.SoundcoreHearingHost? = null

    /** The open channel's part in Soundcore's HearID 5 test, or null where the earbuds have none. */
    fun soundcoreHearId5(): io.github.omegadestroyer.pairfree.brands.SoundcoreHearId5Host? = null

    /** The Sleep A30's sound upload, or null where the earbuds have none. */
    fun sleepUploader(): io.github.omegadestroyer.pairfree.sleep.SleepUploader? = null

    /** A new hearing enhancement test on OnePlus or OPPO earbuds that have it, else null. */
    fun oneplusHearingTest(): io.github.omegadestroyer.pairfree.protocol.oneplus.OneplusHearingTest? = null
}

/** Does nothing. For previews. */
object NoActions : EarbudsActions {
    override fun set(command: Command, vararg payload: Int) = Unit
    override fun factoryResetConfirmedByUser() = Unit
    override fun deviceReport(detail: ReportDetail): String = ""
    override fun switchEarbuds() = Unit
    override fun openCapture() = Unit
    override fun startFitTest() = Unit
    override fun changeTouch(make: (SoundcoreTouch) -> SoundcoreButtons.Change?) = Unit
    override fun resetTouch() = Unit
    override fun changeSetting(change: SettingChange) = Unit
    override fun chooseStatus(choice: StatusChoice) = Unit
    override fun chooseStatusButton(n: Int, action: String) = Unit
    override fun statusChanged() = Unit
}
