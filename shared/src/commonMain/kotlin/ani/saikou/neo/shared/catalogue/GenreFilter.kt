package ani.saikou.neo.shared.catalogue

/** How a genre's shows are sorted. */
public enum class GenreOrder { POPULAR, TRENDING }

/** What a genre's shows are narrowed to. Null leaves that part open. */
public data class GenreFilter(
    val season: AnimeSeason? = null,
    val year: Int? = null,
    /** TV takes in TV shorts, as Search's does. */
    val format: ShowFormat? = null,
) {
    public val isEmpty: Boolean get() = this == NONE

    internal val formats: List<ShowFormat>?
        get() = format?.let { if (it == ShowFormat.TV) listOf(it, ShowFormat.TV_SHORT) else listOf(it) }

    public companion object {
        public val NONE: GenreFilter = GenreFilter()
    }
}
