package io.github.omegadestroyer.pairfree.protocol

/**
 * What Android says about a paired device PairFree does not list (issues #95 and #103), for a public issue: enough to see why it was left out,
 * or what a new brand would be told apart by. It takes the device's own Bluetooth name, never the one the user gave it, and masks the owner's
 * name and the address as the other reports do ([ReportPrivacy]). In English on purpose, like every report.
 */
public object UnlistedReport {
    /** Android's words for a device: [deviceClass] and [majorClass] as the platform numbers them, [type] classic, LE or both, [services] its cached UUIDs. */
    public data class Device(
        val name: String?,
        val address: String,
        val majorClass: Int?,
        val deviceClass: Int?,
        val type: String,
        val services: List<String>,
    )

    /** [verdict] says why the device is not listed. */
    public fun text(device: Device, verdict: String, app: String, phone: String, issues: String, scan: String? = null): String = listOf(
        "PairFree report of a paired device it does not list",
        "Paste this whole report into a new issue at",
        "$issues to help find out why, or to ask for the model.",
        "It holds no serial number or full address.",
        "",
        "Bluetooth name:  ${device.name?.let(ReportPrivacy::name) ?: "(none)"}",
        "Address:         ${ReportPrivacy.addresses(device.address)}",
        "Android class:   ${classText(device.majorClass, device.deviceClass)}",
        "Type:            ${device.type}",
        "Its services:    ${device.services.map { it.lowercase() }.sorted().joinToString().ifEmpty { "none known to Android" }}",
        "Why not listed:  $verdict",
        // What the scan for renamed earbuds saw, counts only (AdvertScanSummary): tells no adverts from adverts of another address.
        "Scan:            ${scan ?: "not run"}",
        "App:             $app",
        "Phone:           $phone",
    ).joinToString("\n", postfix = "\n")

    private fun classText(major: Int?, full: Int?): String {
        if (major == null) return "not given"
        // Android's BluetoothClass.Device.Major values.
        val name = when (major) {
            0x0000 -> "miscellaneous"
            0x0100 -> "computer"
            0x0200 -> "phone"
            0x0300 -> "network"
            0x0400 -> "audio/video"
            0x0500 -> "peripheral"
            0x0600 -> "imaging"
            0x0700 -> "wearable"
            0x0800 -> "toy"
            0x0900 -> "health"
            0x1f00 -> "uncategorised"
            else -> "other"
        }
        return full?.let { "$name (0x${it.toString(16).padStart(4, '0')})" } ?: name
    }
}
