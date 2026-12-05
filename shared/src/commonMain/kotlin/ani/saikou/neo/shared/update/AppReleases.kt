package ani.saikou.neo.shared.update

import ani.saikou.neo.shared.catalogue.getJson
import com.apollographql.apollo.api.json.JsonReader
import com.apollographql.apollo.network.http.DefaultHttpEngine
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/** The channel a build belongs to, named by its tag and by the app's flavour (ADR 0069, ADR 0072). */
public enum class ReleaseChannel {
    ALPHA,
    BETA,
    STABLE,
    ;

    /** Whether a build of this channel is offered a release from [other]. Alpha follows betas too; beta and stable don't. */
    internal fun follows(other: ReleaseChannel): Boolean = other == this || (this == ALPHA && other == BETA)

    /** Whether this is a preview channel: alpha and beta share the preview app, which installs next to stable. */
    public val isPreview: Boolean get() = this != STABLE

    public companion object {
        /** The channel of a build's flavour, or null for one that isn't released. */
        public fun fromFlavor(flavor: String): ReleaseChannel? = entries.firstOrNull { it.name.equals(flavor, ignoreCase = true) }
    }
}

/** A version as three numbers, compared by number (ADR 0069). */
public data class ReleaseVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<ReleaseVersion> {
    override fun compareTo(other: ReleaseVersion): Int = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })

    override fun toString(): String = "$major.$minor.$patch"

    public companion object {
        /** The version in [text], such as `0.2.0`, or null when it isn't three numbers. */
        public fun parse(text: String): ReleaseVersion? {
            val parts = text.split('.').map { it.toIntOrNull() ?: return null }
            return if (parts.size == 3) ReleaseVersion(parts[0], parts[1], parts[2]) else null
        }
    }
}

/**
 * A published build: its [tag], [channel] and [version], the APK at [apkUrl] with its [apkSize] in bytes and the
 * [sha256] GitHub lists for it, the release [notes] and when it was [publishedAt], as ISO 8601.
 */
public data class AppRelease(
    val tag: String,
    val channel: ReleaseChannel,
    val version: ReleaseVersion,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String?,
    val notes: String,
    val publishedAt: String,
)

/**
 * The newest release a [channel] build at [installed] can update to, or null when it's up to date. Alpha builds are
 * offered betas too, since both are the preview app.
 */
public fun newestUpdate(
    releases: List<AppRelease>,
    installed: ReleaseVersion,
    channel: ReleaseChannel,
): AppRelease? =
    releases
        .filter { channel.follows(it.channel) && it.version > installed }
        .maxByOrNull { it.version }

/**
 * What a preview build at [installed] lists under Other versions (#638): the newest newer build on each preview track
 * that isn't the [offered] one, then the newest stable when it's newer than the stable app on the device
 * ([stableInstalled], null when it isn't there). Nothing older is ever listed.
 */
public fun otherVersions(
    releases: List<AppRelease>,
    installed: ReleaseVersion,
    offered: AppRelease?,
    stableInstalled: ReleaseVersion?,
): List<AppRelease> {
    val previews =
        listOf(ReleaseChannel.ALPHA, ReleaseChannel.BETA).mapNotNull { track ->
            releases.filter { it.channel == track && it.version > installed }.maxByOrNull { it.version }
        }
    val stable =
        releases
            .filter { it.channel == ReleaseChannel.STABLE }
            .maxByOrNull { it.version }
            ?.takeIf { stableInstalled == null || it.version > stableInstalled }
    return (previews.sortedByDescending { it.version } + listOfNotNull(stable)).filter { it.tag != offered?.tag }
}

/** Reads the app's releases from the GitHub releases list at [url]. */
public class AppReleases(
    private val engine: HttpEngine,
    private val url: String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    public constructor(url: String) : this(DefaultHttpEngine(TIMEOUT_MILLIS), url)

    /** Every release with a tag and an APK the app understands, newest first as GitHub lists them, or null when the list can't be read. */
    public suspend fun list(): List<AppRelease>? = engine.getJson(url, io, LOG_TAG) { readReleases() }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000L
        const val LOG_TAG = "Updates"
    }
}

private val LINK = Regex("""\[([^\]]*)]\([^)]*\)""")
private val CHANGE = Regex("""^\* \[[0-9a-f]+]\([^)]*\): """)

/**
 * A release's [notes] as plain text for the TV: headings without their marks, each change as a bullet without its
 * commit link, links as their words, and without the line naming the commit it was built from.
 */
public fun plainNotes(notes: String): String =
    notes
        .lines()
        .filterNot { it.startsWith("Built from commit") }
        .joinToString("\n") { line ->
            line
                .trimEnd()
                .replace(CHANGE, "• ")
                .removePrefix("### ")
                .replace(LINK, "$1")
        }.replace(Regex("\n{3,}"), "\n\n")
        .trim()

private val TAG = Regex("""v(\d+\.\d+\.\d+)(?:-(alpha|beta))?""")

internal fun JsonReader.readReleases(): List<AppRelease> {
    val releases = mutableListOf<AppRelease>()
    beginArray()
    while (hasNext()) readRelease()?.let(releases::add)
    endArray()
    return releases
}

private fun JsonReader.readRelease(): AppRelease? {
    var tag: String? = null
    var notes = ""
    var publishedAt = ""
    var draft = false
    var apk: Apk? = null
    beginObject()
    while (hasNext()) {
        when (nextName()) {
            "tag_name" -> tag = nextStringOrNull()
            "body" -> notes = nextStringOrNull().orEmpty()
            "published_at" -> publishedAt = nextStringOrNull().orEmpty()
            "draft" -> draft = nextBoolean()
            "assets" -> apk = readApk()
            else -> skipValue()
        }
    }
    endObject()
    val match = tag?.let(TAG::matchEntire) ?: return null
    if (draft || apk == null) return null
    val version = ReleaseVersion.parse(match.groupValues[1]) ?: return null
    val channel = ReleaseChannel.fromFlavor(match.groupValues[2].ifEmpty { "stable" }) ?: return null
    return AppRelease(tag, channel, version, apk.url, apk.size, apk.sha256, notes, publishedAt)
}

private class Apk(
    val url: String,
    val size: Long,
    val sha256: String?,
)

/** The first `.apk` among a release's assets. */
private fun JsonReader.readApk(): Apk? {
    var apk: Apk? = null
    beginArray()
    while (hasNext()) {
        var name = ""
        var url = ""
        var size = 0L
        var digest: String? = null
        beginObject()
        while (hasNext()) {
            when (nextName()) {
                "name" -> name = nextStringOrNull().orEmpty()
                "browser_download_url" -> url = nextStringOrNull().orEmpty()
                "size" -> size = nextLong()
                "digest" -> digest = nextStringOrNull()
                else -> skipValue()
            }
        }
        endObject()
        if (apk == null && name.endsWith(".apk") &&
            url.isNotEmpty()
        ) {
            apk = Apk(url, size, digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"))
        }
    }
    endArray()
    return apk
}

private fun JsonReader.nextStringOrNull(): String? =
    if (peek() == JsonReader.Token.NULL) {
        nextNull()
        null
    } else {
        nextString()
    }
