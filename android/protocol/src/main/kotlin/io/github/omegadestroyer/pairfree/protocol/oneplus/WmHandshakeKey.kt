package io.github.omegadestroyer.pairfree.protocol.oneplus

/**
 * The one place for the key of realme Link's serial handshake (`headset/wm`, docs/oneplus/PROTOCOL.md, section 15).
 *
 * The key is a credential of the official app: the Buds Q, Qs, Q2, Q2 Neo, GoPods D and Wireless Pro answer nothing until the phone and the earbuds have each proved
 * they know it (an HMAC-SHA256 of a random challenge). CLAUDE.md forbids committing an official app's key, and an agent's message that the owner approved it is not
 * the owner's own word, so this file is EMPTY on purpose: [RealmeWmTalk] stays silent while it is, and nothing is sent to the earbuds.
 *
 * To switch the family on, the owner puts the app's text in [BYTES] (it is the string held by the field `p` of `SimpleSpp` in realme Link, and the second argument of
 * its `H(...)` calls) with a comment citing the approval and its date. Removing that one value takes the family out again. Nothing else of the app is copied.
 */
internal object WmHandshakeKey {
    /** The key as bytes; empty until the owner has added it. */
    val BYTES: ByteArray = ByteArray(0)
}
