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
