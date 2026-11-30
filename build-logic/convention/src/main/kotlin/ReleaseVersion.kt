// Three numbers with no leading zeros, such as 0.1.0 or 1.12.3.
private val THREE_NUMBERS = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)""")

/**
 * The app's version name, from the `neo.versionName` Gradle property. ADR 0069 makes every version three numbers and
 * keeps the channel out of it, so anything else fails the build.
 */
internal fun releaseVersionName(raw: String?): String {
    requireNotNull(raw) { "Set neo.versionName in gradle.properties, such as 0.1.0 (ADR 0069)." }
    require(THREE_NUMBERS.matches(raw)) {
        "neo.versionName must be three numbers, such as 0.1.0, not '$raw' (ADR 0069)."
    }
    return raw
}

// A whole number with no sign or leading zero, at most ten digits.
private val WHOLE_NUMBER = Regex("""[1-9]\d{0,9}""")

// Google Play's largest version code. Nothing publishes there, but staying under it costs nothing.
private const val MAX_VERSION_CODE = 2_100_000_000

/**
 * The app's version code, from the `neo.versionCode` Gradle property. ADR 0069 makes it one counter for every channel
 * that goes up with each published build, so a newer alpha, beta or stable build always installs over an older one.
 */
internal fun releaseVersionCode(raw: String?): Int {
    requireNotNull(raw) { "Set neo.versionCode in gradle.properties, such as 1 (ADR 0069)." }
    val code = raw.takeIf { WHOLE_NUMBER.matches(it) }?.toLong()
    require(code != null && code <= MAX_VERSION_CODE) {
        "neo.versionCode must be a whole number from 1 to $MAX_VERSION_CODE, not '$raw' (ADR 0069)."
    }
    return code.toInt()
}
