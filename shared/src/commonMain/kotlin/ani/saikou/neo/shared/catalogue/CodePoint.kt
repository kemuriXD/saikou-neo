package ani.saikou.neo.shared.catalogue

private const val MAX_CODE_POINT = 0x10FFFF
private const val FIRST_SUPPLEMENTARY = 0x10000
private const val HIGH_SURROGATE = 0xD800
private const val LOW_SURROGATE = 0xDC00
private const val SURROGATE_BITS = 10
private const val LOW_BITS = 0x3FF
private val SURROGATES = 0xD800..0xDFFF

/**
 * The text of an HTML numeric entity's [digits], such as `128512` or `x1F600` for 😀, or null when they don't name a
 * character: too big, a lone surrogate, or NUL. Characters past U+FFFF, such as emoji, become their two UTF-16 halves.
 */
internal fun numericEntityText(digits: String): String? {
    val code =
        when {
            digits.startsWith("x", ignoreCase = true) -> digits.drop(1).toIntOrNull(16)
            else -> digits.toIntOrNull()
        } ?: return null
    if (code !in 1..MAX_CODE_POINT || code in SURROGATES) return null
    if (code < FIRST_SUPPLEMENTARY) return code.toChar().toString()
    val offset = code - FIRST_SUPPLEMENTARY
    return charArrayOf(
        (HIGH_SURROGATE + (offset shr SURROGATE_BITS)).toChar(),
        (LOW_SURROGATE + (offset and LOW_BITS)).toChar(),
    ).concatToString()
}
