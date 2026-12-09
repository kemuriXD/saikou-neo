package ani.saikou.neo.shared.discord.status

/**
 * What your Discord status shows, chosen on the phone and sent to each connected TV (ADR 0045). Everything is shown
 * until you change it. To add a setting, give it a default here and a key in [toMap] and [fromMap]: phones and TVs that
 * don't know the key keep the default.
 */
public data class DiscordStatusSettings(
    /** The show's name. Hidden, the status says "Watching anime". */
    val title: Boolean = true,
    /**
     * The status named after the show, where Discord shows "Watching Saikou Neo" in the card and the member list. Off
     * until you turn it on, and never while the title is hidden.
     */
    val showAsName: Boolean = false,
    /** The show's poster. Hidden, the app's logo shows instead. */
    val cover: Boolean = true,
    /** The episode number, and how many there are. */
    val episode: Boolean = true,
    /** How far into the episode you are. */
    val progress: Boolean = true,
    /** A View on AniList button. It shows only with the title, since the link names the show. */
    val aniListButton: Boolean = true,
) {
    /** Whether the AniList button shows: never while the title is hidden. */
    val showsAniListButton: Boolean get() = title && aniListButton

    /** Whether the status is named after the show: never while the title is hidden. */
    val namesTheShow: Boolean get() = title && showAsName

    /** The settings by name, for storing and sending. */
    public fun toMap(): Map<String, Boolean> =
        mapOf(
            TITLE to title,
            SHOW_AS_NAME to showAsName,
            COVER to cover,
            EPISODE to episode,
            PROGRESS to progress,
            ANILIST_BUTTON to aniListButton,
        )

    public companion object {
        private const val TITLE = "title"
        private const val SHOW_AS_NAME = "showName"
        private const val COVER = "cover"
        private const val EPISODE = "episode"
        private const val PROGRESS = "progress"
        private const val ANILIST_BUTTON = "aniList"

        /** Settings from [toMap]. A missing name keeps its default, and a name this app doesn't know is ignored. */
        public fun fromMap(map: Map<String, Boolean>): DiscordStatusSettings {
            val defaults = DiscordStatusSettings()
            return DiscordStatusSettings(
                title = map[TITLE] ?: defaults.title,
                showAsName = map[SHOW_AS_NAME] ?: defaults.showAsName,
                cover = map[COVER] ?: defaults.cover,
                episode = map[EPISODE] ?: defaults.episode,
                progress = map[PROGRESS] ?: defaults.progress,
                aniListButton = map[ANILIST_BUTTON] ?: defaults.aniListButton,
            )
        }
    }
}

/** What's playing, as the status needs it. What isn't known is null and left out. */
public data class DiscordWatching(
    val title: String,
    val episode: Int,
    /** How many episodes the show has. */
    val episodes: Int? = null,
    val coverUrl: String? = null,
    val aniListId: Int? = null,
    /** How far into the episode, when the player knows. */
    val positionMillis: Long? = null,
    /** How long the episode is. */
    val durationMillis: Long? = null,
)

/** The status's words and logo, from the app's string resources, so the preview and the TV say the same. */
public class DiscordStatusText(
    /** The app's name, which Discord shows as "Watching Saikou Neo". */
    public val appName: String,
    /** The logo's image, shown in place of a hidden or missing cover. */
    public val logoImage: String,
    /** The line in place of a hidden title. */
    public val watchingAnime: String,
    /** "Episode 5 of 28", or "Episode 5" when how many isn't known. */
    public val episode: (number: Int, total: Int?) -> String,
    public val viewOnAniList: String,
    /** The site button every status has (#777), which opens saikou.tv. */
    public val watchOnSaikouNeo: String,
)

/**
 * The status for [watching] with [settings], at [nowMillis]. The phone's preview and the TV's real status both come from
 * here, so the preview shows exactly what friends will see.
 */
public fun discordActivity(
    watching: DiscordWatching,
    settings: DiscordStatusSettings,
    text: DiscordStatusText,
    nowMillis: Long,
): DiscordActivity {
    val cover = watching.coverUrl.takeIf { settings.cover }
    val start = watching.positionMillis?.takeIf { settings.progress }?.let { nowMillis - it }
    val aniListId = watching.aniListId.takeIf { settings.showsAniListButton }
    val details = if (settings.title) watching.title else text.watchingAnime
    return DiscordActivity(
        // Discord shows the name in the card's heading and under your name in the member list.
        name = if (settings.namesTheShow) watching.title else text.appName,
        details = details,
        state = if (settings.episode) text.episode(watching.episode, watching.episodes) else null,
        largeImage = cover ?: text.logoImage,
        // Hovering an image shows its text (#777): the cover names the show as the status does, and the logo the app.
        largeText = if (cover != null) details else text.appName,
        // The logo sits on the cover's corner, as Discord shows a small image.
        smallImage = text.logoImage.takeIf { cover != null },
        smallText = text.appName.takeIf { cover != null },
        startMillis = start,
        endMillis = start?.let { from -> watching.durationMillis?.let { from + it } },
        // Discord shows two buttons at most: the site's always, first, then AniList's while it's on (#777).
        buttons =
            listOfNotNull(
                DiscordButton(text.watchOnSaikouNeo, SITE),
                aniListId?.let {
                    DiscordButton(text.viewOnAniList, "$ANILIST_ANIME$it")
                },
            ),
    )
}

private const val SITE = "https://saikou.tv"
private const val ANILIST_ANIME = "https://anilist.co/anime/"
