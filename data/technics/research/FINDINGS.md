# Technics Audio Connect 5.0.1 research

**Vendor and app.** Technics Audio Connect, Android package `com.panasonic.technicsaudioconnect`, version 5.0.1, version code 104. The reference download and the local analysis copy are byte-identical. APK SHA-256 `20bc4ceab726768fd8eb806e408fb1ec7c516deb29a97fd3815d8c94f8e671ae`. This is one APK, with resources, multiple DEX files, and bundled native libraries. The APK digest covers the embedded Java bytecode and resource files. The ARM64 legacy PEQ library digest is `e46d1ec5e60c26f4c1bf780d48e2ba6510dfa6b1f75292a2f0b33fdc277865b3` and the ARM64 current PEQ library digest is `ffa603fecd3e496a12c5b1f541b56b2c83566801f19200db9ed92cc27bb0ee68`.

- **Coverage.** Nine model families, 32 regional wire IDs, seven earbud models and two headphone models. The Technics product catalogue and MMI selection have no speaker models.
- **Transport.** Known Airoha RACE framing with Panasonic customer commands across five app generations. Audio Connect uses Classic RFCOMM and selects the Airoha GATT link on generations 3–5 when Android reports a live LE Audio connection.
- **Commands.** 108 IDs in the Panasonic inventory, with 150 total rows including the active common RACE transactions and the administrative exclusions documented here.
- **Controls.** 59 settings, informational rows and workflows, including the per-context action labels and ordering for earbuds and A800. The A1000 retail app's button actions and audio inputs have their own model gates.
- **New findings.** Auracast uses device-side RACE broadcast commands. AZ100 One-touch Conversation uses preset 0 of command 98. The A1000 hides the gesture editor. A1000's leakage-prevention declaration has a disabled retail feature gate. USB and analog on A1000 are audio input states.
- **Verification.** JADX model/UI and both legacy and current SDK trees were cross-referenced. The core layout was checked in builders and consumers. This audit used static sources and earlier native output and virtual-peer fixtures. No production headphones were checked in this audit.
- **Limits.** [OPEN.md](OPEN.md) identifies physical verification, firmware-owned defaults, hidden resources and diagnostic/public-feature boundaries.

## Files

- [Models](models.json) lists names, regional model IDs, categories and feature gates.
- [Routing](routing.json) identifies the handset names and control transports, including the EQ route.
- [Protocol](../../../docs/technics/PROTOCOL.md) documents framing, transport, session acquisition, custom EQ, bulk reads and broadcast control.
- [Commands](commands.json) records the Panasonic table plus shared transactions used by the settings and the administrative exclusions.
- [Settings](settings.md) gives the app-facing settings by screen and the read/write paths.
- [Controls](controls.json) gives choice values, sensor slots, action menus, side layout, ranges and applicability.
- [Vectors](vectors.json) gives 15 hand-built frames and prior native encoder blocks with their inputs.
- [Open items](OPEN.md) records what can only be verified from additional evidence.
