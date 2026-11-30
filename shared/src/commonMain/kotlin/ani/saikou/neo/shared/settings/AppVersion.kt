package ani.saikou.neo.shared.settings

/**
 * The version the apps show for a [channel] build: "0.1.0 Alpha" or "0.2.0 Beta" for previews, and just the number
 * for stable. The version itself never names the channel (ADR 0069). Alpha and Beta are names, like the app's, so
 * they aren't translated.
 */
public fun appVersion(
    version: String,
    channel: String,
): String =
    when (channel) {
        "alpha" -> "$version Alpha"
        "beta" -> "$version Beta"
        else -> version
    }
