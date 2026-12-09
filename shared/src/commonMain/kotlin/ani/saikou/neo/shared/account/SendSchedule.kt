package ani.saikou.neo.shared.account

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** How a try at sending the waiting changes ended. */
internal sealed interface Attempt {
    /** Nothing more can go for now, for a reason that a try later won't fix, such as being signed out. */
    data object Stalled : Attempt

    /** One show's changes went, and more may be waiting, so the next goes at once. */
    data object More : Attempt

    /** Everything that could go, went. Changes may still wait, for a show whose ID isn't known yet. */
    data object Sent : Attempt

    /** The service can't be reached or is failing. */
    data object Down : Attempt

    /** The service asked for fewer requests until [until], in milliseconds. */
    data class Limited(
        val until: Long,
    ) : Attempt
}

/**
 * Keeps trying to send what waits for one service, for as long as something does (#784). While the service is down it
 * backs off from [FIRST_WAIT] to [LONGEST_WAIT] with jitter and asks one cheap question with [probe], not the whole
 * queue. A rate limit waits it out. [poke], for a new change, a network change or the app coming to the front, tries at
 * once. [now] is in milliseconds.
 */
internal class SendSchedule(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val waiting: suspend () -> Boolean,
    private val attempt: suspend () -> Attempt,
    private val probe: suspend () -> Boolean,
    /** The service answered the [probe] with changes waiting, after being down. */
    private val cameBack: suspend () -> Unit = {},
    private val failed: (Exception) -> Unit = {},
    private val random: () -> Double = { Random.nextDouble() },
) {
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val running = Mutex()

    @Volatile
    private var asked = false

    // Down or told to wait: a new change has no reason to ask again before the wait is over.
    @Volatile
    var holding = false
        private set

    /**
     * Try now, and keep trying while something waits. A [urgent] poke, such as a network change or the app coming to the
     * front, asks again even while backing off.
     */
    fun poke(urgent: Boolean = false) {
        asked = true
        if (urgent || !holding) wake.trySend(Unit)
        scope.launch { drive() }
    }

    // One run at a time. A poke that lands as a run ends, on another thread, finds the lock still held and leaves [asked],
    // so the run that's ending starts again rather than leave the change waiting for the next poke.
    @Suppress("TooGenericExceptionCaught") // Whatever fails, the sender must not die or take the app down with it.
    private suspend fun drive() {
        while (asked && running.tryLock()) {
            try {
                while (asked) {
                    asked = false
                    run()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing that fails here may take the app down. What waits is tried at the next poke.
                failed(e)
            } finally {
                holding = false
                running.unlock()
            }
        }
    }

    private suspend fun run() {
        var wait = FIRST_WAIT
        var down = false
        holding = false
        // A poke that started this run isn't a reason to skip the first try, but a leftover one is.
        wake.tryReceive()
        while (waiting()) {
            if (down) {
                if (probe()) {
                    down = false
                    holding = false
                    wait = FIRST_WAIT
                    cameBack()
                } else {
                    sleep(wait.jittered())
                    wait = minOf(wait * 2, LONGEST_WAIT)
                    continue
                }
            }
            when (val result = attempt()) {
                Attempt.Stalled -> {
                    holding = false
                    return
                }

                Attempt.More -> {
                    continue
                }

                Attempt.Sent -> {
                    if (!waiting()) return else sleep(RECHECK)
                }

                Attempt.Down -> {
                    down = true
                    holding = true
                    sleep(wait.jittered())
                }

                is Attempt.Limited -> {
                    holding = true
                    sleep((result.until - now()).coerceAtLeast(0).milliseconds + SETTLE)
                    holding = false
                }
            }
        }
    }

    // Waits [time], or less if poked.
    private suspend fun sleep(time: Duration) {
        withTimeoutOrNull(time) { wake.receive() }
    }

    private fun Duration.jittered(): Duration = this * (1 - JITTER + 2 * JITTER * random())
}

private val FIRST_WAIT = 30.seconds
private val LONGEST_WAIT = 30.minutes
private val RECHECK = 1.minutes
private val SETTLE = 1.seconds
private const val JITTER = 0.2
