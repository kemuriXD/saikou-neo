package ani.saikou.neo.shared.account

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * How many requests to a service sending waiting changes may add (#785). At most [limit] go out in any [window], counting
 * every request to the service, the catalogue's too, so sending gives way when the app is busy. A service that answered
 * 429 is left alone until its Retry-After is over, and one whose own count says it's nearly out of requests is too.
 * [now] is in milliseconds.
 */
public class RequestBudget(
    private val limit: Int,
    private val window: Duration = 1.minutes,
    /** Sending waits once the service says this few requests are left in the window. */
    private val lowAt: Int = LOW_REMAINING,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private data class Counted(
        val sent: List<Long> = emptyList(),
        val blockedUntil: Long = 0,
    )

    private val counted = MutableStateFlow(Counted())

    /** A request went out, from anywhere in the app. */
    public fun record() {
        val at = now()
        counted.update { it.copy(sent = it.sent.filter { time -> time > at - window.inWholeMilliseconds } + at) }
    }

    /** The service said to wait [wait] before asking again. */
    public fun blockFor(wait: Duration) {
        val until = now() + wait.inWholeMilliseconds
        counted.update { it.copy(blockedUntil = maxOf(it.blockedUntil, until)) }
    }

    /** The service says [remaining] requests are left in this window, from `X-RateLimit-Remaining`. */
    public fun observe(remaining: Int?) {
        if (remaining != null && remaining <= lowAt) blockFor(window)
    }

    /** How long until sending may make one more request: zero if it may now. */
    public fun waitTime(): Duration {
        val at = now()
        val windowMs = window.inWholeMilliseconds
        val state = counted.value
        val recent = state.sent.filter { it > at - windowMs }
        val spent = if (recent.size >= limit) recent[recent.size - limit] + windowMs - at else 0L
        return maxOf(spent, state.blockedUntil - at, 0L).milliseconds
    }

    /** Waits until sending may make a request. */
    public suspend fun await() {
        while (true) {
            val wait = waitTime()
            if (wait <= Duration.ZERO) return
            delay(wait)
        }
    }
}

// AniList sends 90 a minute but the app is held to 30 (ADR 0090), so keep well away from the line.
private const val LOW_REMAINING = 5
