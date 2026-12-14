package net.kdt.pojavlaunch.fragments

internal object TouchSizing {
    fun scale(width: Float, height: Float, size: Int, inset: Int, lift: Int): Float {
        val shortSide = minOf(width, height)
        val base = (shortSide / 320f).coerceIn(1f, 1.10f)
        // Leave space between the D-pad and action cluster and below the top row.
        return minOf(base * size / 100f, (width - 2 * inset - 12) / 225f,
            (height - lift - 18) / 141f).coerceAtLeast(.5f)
    }

    // TouchController's builtin D-pad key occupies about 16% of the short edge.
    // Cap the default in dp and pixels, keeping a usable minimum on dense phones.
    fun modScale(shortPx: Int, density: Float, size: Int): Float {
        require(shortPx > 0 && density > 0f)
        val limit = minOf(64f * density, 176f).coerceAtLeast(52f * density)
        val base = (limit / (.162f * shortPx)).coerceIn(.25f, 1f)
        return (base * size / 100f).coerceIn(.25f, 1.25f)
    }

    // Null leaves existing game preferences untouched. New touch profiles start with auto-jump.
    fun jump(version: String, existing: String?, override: Boolean?, preset: Boolean): String? {
        val minor = Regex("""^1\.(\d+)(?:\D|$)""").find(version)?.groupValues?.get(1)?.toIntOrNull()
        if (minor != null && minor < 10) return null
        if (minor == null && existing == null && !version.matches(Regex("""\d{2}\..*"""))) return null
        val enabled = override ?: if (existing == null && preset) true else return null
        return enabled.toString().takeUnless { it == existing }
    }
}
