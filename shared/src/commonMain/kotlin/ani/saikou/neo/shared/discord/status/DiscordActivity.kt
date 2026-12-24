package ani.saikou.neo.shared.discord.status

/** A link button under the status. Discord shows at most two. */
public data class DiscordButton(
    val label: String,
    val url: String,
)

/** What the Discord status shows. Text that's null is left out. */
public data class DiscordActivity(
    val name: String,
    val details: String? = null,
    val state: String? = null,
    /** What clicking [details] opens. */
    val detailsUrl: String? = null,
    val largeImage: String? = null,
    val largeText: String? = null,
    /** What clicking the large image opens. */
    val largeUrl: String? = null,
    val smallImage: String? = null,
    val smallText: String? = null,
    /** When the episode started, in epoch milliseconds, for Discord's elapsed timer. */
    val startMillis: Long? = null,
    /** When it ends, for Discord's time left instead. */
    val endMillis: Long? = null,
    val buttons: List<DiscordButton> = emptyList(),
    /** Whether the member list shows [details] in place of [name]. The card keeps [name] either way. */
    val detailsInMemberList: Boolean = false,
) {
    /** What the member list says you're watching. */
    val memberListName: String get() = details.takeIf { detailsInMemberList } ?: name
}
