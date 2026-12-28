package io.github.omegadestroyer.pairfree.protocol.edifier

/**
 * The two things the EC v8.5.8 app decides per model before it frames a byte (CommandManager.kt bleVersion and
 * encryption), from its own decrypted products_release.json catalogue (docs/edifier/PROTOCOL.md): not generated,
 * since the shared brand-table schema (tools/new_brand.py) carries no per-model wire details.
 */
public object EdifierDevices {
    /** CommandManager.setBleVersion(1): the app's older single-byte-length frame (not built: data/completeness.json edifier-v1-frame). */
    public val V1: Set<String> = setOf("Air+", "BH10", "DreamPods 2", "DreamPods Pro", "Ejoy5", "FitPods", "FitPods DSP", "FitPods 冇心版", "FunBuds 小黄人", "Lolli Pods Pro", "Lolli Pro 2S", "NeoBuds Pro", "Retro pro", "TWS NB2 Pro", "TWS NB3", "W200BT Plus", "W280NB", "W300BT Plus", "W820NB", "W820NB 双金标版", "W820NB经典版")

    /** EncryptionCode.Encryption10: CommandManager XORs every payload byte with 0xA5. */
    public val ENCRYPTED: Set<String> = setOf("Atom ANC", "Atom CC", "Atom Lace", "Auro Clip", "BH 8", "Comfo Clip", "Comfo Clip Q", "Comfo Clip Q2", "Comfo Clip Ultra", "Comfo Fit", "Comfo Fit Ⅱ", "Comfo Run", "Comfo SE", "Comfo Solo", "Evo Open", "Evo Pro", "Evo Space", "FitBuds Pro", "FitClip Ultra", "FitFree Turbo", "GT3", "GX07", "H1000 光年", "Halo Clip", "Halo Space", "K750W", "K750W Air", "LS820NB PRO", "LS880NB Pro 龙吟版", "Lolli 3", "Lolli ANC", "Lolli Pro 2", "Lolli Pro 3", "Lolli Spark", "Lolli3 ANC", "LolliClip", "LolliClip AI", "LolliClip SE", "MT6", "Magic ANC", "MiniBuds2", "NeoBuds Evo", "NeoBuds Planar", "NeoBuds Pro 3", "NeoBuds Pro 5", "NeoBuds S", "NeoDots", "NewSound Clip", "Retro Pro 2", "STAX SPIRIT S10", "STAX SPIRIT S3", "STAX SPIRIT S5", "Shiny 流光", "TWS1 ANC", "TWS1 Air", "TWS1 Pro 2", "TWS5 Pro", "W200BT Free", "W210BT", "W280NB Pro", "W820NB三金标版", "W820NB空间音频版", "W820NB臻品版", "W830NB", "W860NB Pro", "W900NB", "WE-BASS", "X Clip", "X Fit", "X200BT", "Z3 Pro", "Zero Clip", "Zero Open", "Zero Pro", "悦影耳夹")

    public fun isV1(name: String): Boolean = name in V1
    public fun isEncrypted(name: String): Boolean = name in ENCRYPTED
}
