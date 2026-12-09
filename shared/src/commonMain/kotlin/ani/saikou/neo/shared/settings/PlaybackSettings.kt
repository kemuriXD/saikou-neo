package ani.saikou.neo.shared.settings

/** Up next counts down this many [seconds] before the next episode plays, or with null, waits for Play. */
public enum class NextEpisode(
    public val seconds: Int?,
) {
    AFTER_5(5),
    AFTER_10(10),
    AFTER_15(15),
    OFF(null),
}

/** Resuming starts this many [seconds] before where the episode stopped. */
public enum class Rewind(
    public val seconds: Int,
) {
    OFF(0),
    S5(5),
    S10(10),
    S15(15),
}

/** The audio an episode starts with, when its stream has more than one: the server's own pick, or a language. */
public enum class AudioDefault(
    private val names: List<String>,
) {
    SERVER(emptyList()),
    JAPANESE(listOf("japanese", "jpn", "ja")),
    ENGLISH(listOf("english", "eng", "en")),
    ;

    /** Where this language is in [tracks], by name or code, or null when it isn't there or the server picks. */
    public fun pick(tracks: List<String>): Int? =
        tracks
            .indexOfFirst { track ->
                val words = track.lowercase().split(Regex("[^a-z]+"))
                names.any { it in words }
            }.takeIf { it >= 0 }

    /** The language code players use for it, or null when the server picks. */
    public val language: String? get() = names.lastOrNull()
}

/** Whether an episode starts with subtitles on, as the server marks them, or off. */
public enum class SubtitlesDefault { ON, OFF }

/** The subtitle language an episode starts on when its server has it, or with [SERVER], the server's first language. */
public enum class SubtitleLanguage(
    private val names: List<String>,
) {
    SERVER(emptyList()),
    ENGLISH(listOf("english", "eng", "en")),
    SPANISH(listOf("spanish", "español", "spa", "es")),
    PORTUGUESE(listOf("portuguese", "português", "por", "pt")),
    FRENCH(listOf("french", "fre", "fra", "fr")),
    GERMAN(listOf("german", "deutsch", "ger", "deu", "de")),
    ITALIAN(listOf("italian", "italiano", "ita", "it")),
    ARABIC(listOf("arabic", "ara", "ar")),
    RUSSIAN(listOf("russian", "rus", "ru")),
    ;

    /** Whether a track with [language], a code such as "pt-BR", or else [label] is in this language. */
    public fun matches(
        language: String?,
        label: String,
    ): Boolean {
        val code = language?.lowercase()?.split('-', '_')?.firstOrNull()
        val word = label.lowercase().split(Regex("[^\\p{L}]+")).firstOrNull { it.isNotEmpty() }
        return (code != null && code in names) || (word != null && word in names)
    }
}

/** The quality an episode starts at: the best there is, or the best at or under a [height]. */
public enum class QualityDefault(
    public val height: Int?,
) {
    BEST(null),
    P1080(1080),
    P720(720),
    P480(480),
    ;

    /** The height to play out of [heights]: the tallest at or under this one, or else the shortest. Null plays the best. */
    public fun pick(heights: List<Int>): Int? {
        val most = height ?: return null
        return heights.filter { it <= most }.maxOrNull() ?: heights.minOrNull()
    }
}
