package ani.saikou.neo.shared.discord.status

import kotlin.math.abs

/**
 * Turns what the TV's player shows into the Discord status (ADR 0045), sending only what changed. A new show, episode
 * or setting goes to [show] at once, and nothing on screen goes to [clear] at once. Progress isn't resent as it plays,
 * since Discord counts the time itself: only a jump, such as a seek, moves the timer, and at most every 15 seconds.
 *
 * Call it from one thread. It only compares and hands over, so it never holds the player up.
 */
public class DiscordNowPlaying(
    private val show: (DiscordActivity) -> Unit,
    private val clear: () -> Unit,
    /** The last settings a phone sent. Read on each call, so it must be quick. */
    private val settings: () -> DiscordStatusSettings,
    private val text: DiscordStatusText,
    private val nowMillis: () -> Long,
) {
    // The player that last said what's on screen, and what went to Discord for it.
    private var from: Any? = null
    private var shown: DiscordActivity? = null
    private var shownAt = 0L

    /**
     * [watching] is on screen for player [from], or nothing is when null. A player that's no longer the latest, such as
     * the one before the next episode, can't clear what the latest shows.
     */
    public fun watching(
        from: Any,
        watching: DiscordWatching?,
    ) {
        if (watching == null) {
            if (from !== this.from) return
            this.from = null
            if (shown != null) clear()
            shown = null
            return
        }
        this.from = from
        val now = nowMillis()
        val activity = discordActivity(watching, settings(), text, now)
        val last = shown
        if (last != null && last.sameApartFromTimer(activity) && !timerMoved(last, activity, now)) return
        shown = activity
        shownAt = now
        show(activity)
    }

    private fun timerMoved(
        last: DiscordActivity,
        activity: DiscordActivity,
        now: Long,
    ): Boolean {
        val drift = abs((activity.startMillis ?: 0) - (last.startMillis ?: 0))
        return drift > TIMER_DRIFT_MILLIS && now - shownAt >= TIMER_GAP_MILLIS
    }

    private fun DiscordActivity.sameApartFromTimer(other: DiscordActivity) =
        copy(startMillis = null, endMillis = null) == other.copy(startMillis = null, endMillis = null) &&
            (startMillis == null) == (other.startMillis == null) &&
            (endMillis == null) == (other.endMillis == null)

    private companion object {
        const val TIMER_DRIFT_MILLIS = 10_000L
        const val TIMER_GAP_MILLIS = 15_000L
    }
}
