package io.github.omegadestroyer.pairfree.protocol.tozo

/**
 * The earbuds' product from their Bluetooth name when it is the name the app's own product list gives (`TOZO AeroSound6 Pro`), where only one earbud product
 * has it. The app tells a pair apart by its server's table, which PairFree does not have for the names, so a name that is not exactly a product name, or is
 * shared by several marks (the T10, T6 and others), leaves the product to the mark in the earbuds' advert. PR #479 found the advert is not sent while the
 * earbuds are connected, so for the products that answer to their list name this skips an 8 s scan that finds nothing.
 */
public object TozoNames {
    public fun byName(name: String): TozoModel? {
        val clean = name.trim()
        val same = TozoModels.ALL.filter { it.kind == "earbuds" && it.name.equals(clean, ignoreCase = true) }
        return same.singleOrNull()
    }
}
