package com.realworldmagic.core.color

/** A human-readable color name with its sRGB value and precomputed CIELAB coordinates. */
data class NamedColor(val name: String, val color: Int) {
    val lab: Lab = ColorSpaces.rgbToLab(color)
    val hex: String get() = ColorSpaces.toHex(color)
}

/**
 * Curated color names: every CSS Color Module Level 4 named color (with the `grey` spellings and the
 * `aqua`/`fuchsia` aliases folded into `Gray`/`Cyan`/`Magenta`), plus common paint, pigment and
 * fashion names. Names are unique; values may coincide only where the vocabulary genuinely overlaps.
 */
object NamedColors {
    private fun c(name: String, rgb: Int) = NamedColor(name, rgb or (0xFF shl 24))

    val CSS: List<NamedColor> = listOf(
        c("Alice Blue", 0xF0F8FF), c("Antique White", 0xFAEBD7), c("Aquamarine", 0x7FFFD4),
        c("Azure", 0xF0FFFF), c("Beige", 0xF5F5DC), c("Bisque", 0xFFE4C4), c("Black", 0x000000),
        c("Blanched Almond", 0xFFEBCD), c("Blue", 0x0000FF), c("Blue Violet", 0x8A2BE2),
        c("Brown", 0xA52A2A), c("Burlywood", 0xDEB887), c("Cadet Blue", 0x5F9EA0),
        c("Chartreuse", 0x7FFF00), c("Chocolate", 0xD2691E), c("Coral", 0xFF7F50),
        c("Cornflower Blue", 0x6495ED), c("Cornsilk", 0xFFF8DC), c("Crimson", 0xDC143C),
        c("Cyan", 0x00FFFF), c("Dark Blue", 0x00008B), c("Dark Cyan", 0x008B8B),
        c("Dark Goldenrod", 0xB8860B), c("Dark Gray", 0xA9A9A9), c("Dark Green", 0x006400),
        c("Dark Khaki", 0xBDB76B), c("Dark Magenta", 0x8B008B), c("Dark Olive Green", 0x556B2F),
        c("Dark Orange", 0xFF8C00), c("Dark Orchid", 0x9932CC), c("Dark Red", 0x8B0000),
        c("Dark Salmon", 0xE9967A), c("Dark Sea Green", 0x8FBC8F), c("Dark Slate Blue", 0x483D8B),
        c("Dark Slate Gray", 0x2F4F4F), c("Dark Turquoise", 0x00CED1), c("Dark Violet", 0x9400D3),
        c("Deep Pink", 0xFF1493), c("Deep Sky Blue", 0x00BFFF), c("Dim Gray", 0x696969),
        c("Dodger Blue", 0x1E90FF), c("Firebrick", 0xB22222), c("Floral White", 0xFFFAF0),
        c("Forest Green", 0x228B22), c("Gainsboro", 0xDCDCDC), c("Ghost White", 0xF8F8FF),
        c("Gold", 0xFFD700), c("Goldenrod", 0xDAA520), c("Gray", 0x808080), c("Green", 0x008000),
        c("Green Yellow", 0xADFF2F), c("Honeydew", 0xF0FFF0), c("Hot Pink", 0xFF69B4),
        c("Indian Red", 0xCD5C5C), c("Indigo", 0x4B0082), c("Ivory", 0xFFFFF0), c("Khaki", 0xF0E68C),
        c("Lavender", 0xE6E6FA), c("Lavender Blush", 0xFFF0F5), c("Lawn Green", 0x7CFC00),
        c("Lemon Chiffon", 0xFFFACD), c("Light Blue", 0xADD8E6), c("Light Coral", 0xF08080),
        c("Light Cyan", 0xE0FFFF), c("Light Goldenrod Yellow", 0xFAFAD2), c("Light Gray", 0xD3D3D3),
        c("Light Green", 0x90EE90), c("Light Pink", 0xFFB6C1), c("Light Salmon", 0xFFA07A),
        c("Light Sea Green", 0x20B2AA), c("Light Sky Blue", 0x87CEFA), c("Light Slate Gray", 0x778899),
        c("Light Steel Blue", 0xB0C4DE), c("Light Yellow", 0xFFFFE0), c("Lime", 0x00FF00),
        c("Lime Green", 0x32CD32), c("Linen", 0xFAF0E6), c("Magenta", 0xFF00FF), c("Maroon", 0x800000),
        c("Medium Aquamarine", 0x66CDAA), c("Medium Blue", 0x0000CD), c("Medium Orchid", 0xBA55D3),
        c("Medium Purple", 0x9370DB), c("Medium Sea Green", 0x3CB371), c("Medium Slate Blue", 0x7B68EE),
        c("Medium Spring Green", 0x00FA9A), c("Medium Turquoise", 0x48D1CC),
        c("Medium Violet Red", 0xC71585), c("Midnight Blue", 0x191970), c("Mint Cream", 0xF5FFFA),
        c("Misty Rose", 0xFFE4E1), c("Moccasin", 0xFFE4B5), c("Navajo White", 0xFFDEAD),
        c("Navy", 0x000080), c("Old Lace", 0xFDF5E6), c("Olive", 0x808000), c("Olive Drab", 0x6B8E23),
        c("Orange", 0xFFA500), c("Orange Red", 0xFF4500), c("Orchid", 0xDA70D6),
        c("Pale Goldenrod", 0xEEE8AA), c("Pale Green", 0x98FB98), c("Pale Turquoise", 0xAFEEEE),
        c("Pale Violet Red", 0xDB7093), c("Papaya Whip", 0xFFEFD5), c("Peach Puff", 0xFFDAB9),
        c("Peru", 0xCD853F), c("Pink", 0xFFC0CB), c("Plum", 0xDDA0DD), c("Powder Blue", 0xB0E0E6),
        c("Purple", 0x800080), c("Rebecca Purple", 0x663399), c("Red", 0xFF0000),
        c("Rosy Brown", 0xBC8F8F), c("Royal Blue", 0x4169E1), c("Saddle Brown", 0x8B4513),
        c("Salmon", 0xFA8072), c("Sandy Brown", 0xF4A460), c("Sea Green", 0x2E8B57),
        c("Seashell", 0xFFF5EE), c("Sienna", 0xA0522D), c("Silver", 0xC0C0C0), c("Sky Blue", 0x87CEEB),
        c("Slate Blue", 0x6A5ACD), c("Slate Gray", 0x708090), c("Snow", 0xFFFAFA),
        c("Spring Green", 0x00FF7F), c("Steel Blue", 0x4682B4), c("Tan", 0xD2B48C), c("Teal", 0x008080),
        c("Thistle", 0xD8BFD8), c("Tomato", 0xFF6347), c("Turquoise", 0x40E0D0), c("Violet", 0xEE82EE),
        c("Wheat", 0xF5DEB3), c("White", 0xFFFFFF), c("White Smoke", 0xF5F5F5), c("Yellow", 0xFFFF00),
        c("Yellow Green", 0x9ACD32),
    )

    /** Paint, pigment and everyday names not covered by CSS. */
    val EXTENDED: List<NamedColor> = listOf(
        c("Amber", 0xFFBF00), c("Apricot", 0xFBCEB1), c("Blush", 0xDE5D83), c("Brick Red", 0xCB4154),
        c("Bronze", 0xCD7F32), c("Burgundy", 0x800020), c("Burnt Orange", 0xCC5500),
        c("Burnt Sienna", 0xE97451), c("Burnt Umber", 0x8A3324), c("Cadmium Orange", 0xED872D),
        c("Cadmium Red", 0xE30022), c("Cadmium Yellow", 0xFFF600), c("Cerulean", 0x007BA7),
        c("Charcoal", 0x36454F), c("Chestnut", 0x954535), c("Cobalt Blue", 0x0047AB),
        c("Copper", 0xB87333), c("Cream", 0xFFFDD0), c("Denim", 0x1560BD), c("Eggplant", 0x614051),
        c("Eggshell", 0xF0EAD6), c("Emerald", 0x50C878), c("Hunter Green", 0x355E3B),
        c("Jade", 0x00A86B), c("Lilac", 0xC8A2C8), c("Mahogany", 0xC04000), c("Mauve", 0xE0B0FF),
        c("Mint", 0x3EB489), c("Moss Green", 0x8A9A5B), c("Mustard", 0xFFDB58), c("Ochre", 0xCC7722),
        c("Off White", 0xFAF9F6), c("Peach", 0xFFE5B4), c("Periwinkle", 0xCCCCFF),
        c("Prussian Blue", 0x003153), c("Raw Umber", 0x826644), c("Rose", 0xFF007F),
        c("Rust", 0xB7410E), c("Saffron", 0xF4C430), c("Sage", 0x9CAF88), c("Sand", 0xC2B280),
        c("Scarlet", 0xFF2400), c("Sepia", 0x704214), c("Taupe", 0x483C32),
        c("Terracotta", 0xE2725B), c("Ultramarine", 0x120A8F), c("Vermilion", 0xE34234),
        c("Viridian", 0x40826D), c("Wine", 0x722F37), c("Lemon", 0xFFF44F), c("Olive Green", 0xBAB86C),
        c("Slate", 0x6D8196), c("Champagne", 0xF7E7CE), c("Coffee", 0x6F4E37), c("Cocoa", 0x875F42),
        c("Caramel", 0xC68E17), c("Honey", 0xEBA937), c("Ruby", 0xE0115F), c("Sapphire", 0x0F52BA),
        c("Amethyst", 0x9966CC), c("Lavender Gray", 0xC4C3D0), c("Seafoam", 0x93E9BE),
    )

    /** All curated names. */
    val ALL: List<NamedColor> = CSS + EXTENDED

    private val byName: Map<String, NamedColor> by lazy { ALL.associateBy { normalize(it.name) } }

    /** Case-, space- and `grey`/`gray`-insensitive lookup, e.g. "lightgrey" finds "Light Gray". */
    fun byName(name: String): NamedColor? {
        val key = normalize(name)
        return byName[ALIASES[key] ?: key]
    }

    private val ALIASES = mapOf("aqua" to "cyan", "fuchsia" to "magenta")

    private fun normalize(s: String): String =
        s.lowercase().filter { it.isLetterOrDigit() }.replace("grey", "gray")
}
