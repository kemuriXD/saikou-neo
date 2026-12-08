package ani.saikou.neo.shared.sources

import ani.saikou.neo.extension.api.Anime
import ani.saikou.neo.extension.api.AnimeIds
import ani.saikou.neo.extension.api.AnimeTitles
import ani.saikou.neo.extension.api.Episode
import ani.saikou.neo.extension.api.HostRequest
import ani.saikou.neo.extension.api.HostServices
import ani.saikou.neo.extension.api.Season
import ani.saikou.neo.extension.api.Server
import ani.saikou.neo.extension.api.SourceException
import ani.saikou.neo.extension.api.SourceExtension
import ani.saikou.neo.shared.playback.ANSWER_WITHIN
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.SourceFailure
import ani.saikou.neo.shared.playback.failReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The steps of a source check, in the order they run. */
public enum class CheckStep {
    /** Load the source. */
    START,

    /** Request the source's site. Skipped when it doesn't name one. */
    SITE,

    /** Ask for servers for a known episode, which also covers the source's own search. */
    SERVERS,

    /** Get the stream for the first server. */
    STREAM,
}

/** How a step went. */
public sealed interface StepOutcome {
    public data object Passed : StepOutcome

    /** The step didn't apply, such as the site step for a source that names no site. */
    public data object Skipped : StepOutcome

    /** The step failed for [reason], the same reasons the app shows when finding servers. */
    public data class Failed(
        val reason: FailReason,
    ) : StepOutcome
}

/** One step of a check, how it went and how long it [took]. */
public data class StepResult(
    val step: CheckStep,
    val outcome: StepOutcome,
    val took: Duration,
)

// How long loading a source can take before it counts as no answer. Reaching the site can include its browser check,
// which a slow TV can take over a minute to pass (#356). A refused visit waits for a check still running and then
// visits again, which can run a check of its own (#600). Servers and the stream get what the streams page and the
// player give them, so a source too slow for those can't pass the check (#729).
internal val STEP_LIMIT = 30.seconds
private val SITE_STEP_LIMIT = SITE_CHECK_LIMIT + (SITE_CHECK_LIMIT + STEP_LIMIT) * 2

/**
 * Checks an installed source from loading to stream, without playing anything. It walks the path playback takes and
 * stops at the first step that fails. [load] gives the source with [host] already attached, as playback does, and the
 * site is requested through [host] so a Cloudflare check doesn't make a working site look down. Sources run in [work].
 * [siteChecking] says while a site's browser check runs, so a refused visit can wait for it before calling the site blocked.
 */
public class SourceChecker(
    private val load: suspend (InstalledSource) -> SourceExtension?,
    private val host: HostServices,
    private val work: CoroutineContext = EmptyCoroutineContext,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val siteChecking: StateFlow<Boolean> = MutableStateFlow(false),
) {
    /** Checks [source], handing each step to [onStep] as it finishes, and returns them all. */
    public suspend fun check(
        source: InstalledSource,
        onStep: (StepResult) -> Unit = {},
    ): List<StepResult> {
        val steps = mutableListOf<StepResult>()

        // Runs one step and records it. A step whose block gives null was skipped. A source's own timeout means it's
        // down, as on the streams page, while running out of the step's time is no answer.
        suspend fun <T> run(
            step: CheckStep,
            block: suspend () -> T,
        ): T? {
            val started = timeSource.markNow()
            var value: T? = null
            val outcome =
                try {
                    value = block()
                    if (value == null) StepOutcome.Skipped else StepOutcome.Passed
                } catch (e: CancellationException) {
                    // A source can throw one while nothing is cancelled. Only a real stop ends the check quietly.
                    currentCoroutineContext().ensureActive()
                    StepOutcome.Failed(FailReason.SourceDown)
                } catch (e: SourceFailure) {
                    StepOutcome.Failed(e.reason)
                } catch (e: Throwable) {
                    StepOutcome.Failed(e.failReason())
                }
            val result = StepResult(step, outcome, started.elapsedNow())
            steps += result
            onStep(result)
            return value
        }

        val extension = run(CheckStep.START) { answer(STEP_LIMIT) { start(source) } } ?: return steps
        run(CheckStep.SITE) { answer(SITE_STEP_LIMIT) { extension.siteUrl?.let { visit(it) } } }
        if (steps.last().outcome is StepOutcome.Failed) return steps
        val servers = run(CheckStep.SERVERS) { findServers(extension) } ?: return steps
        // The player sends back only what the server list keeps of a server, so the source gets the same here.
        val server = servers.first().copy(runtime = null, qualities = emptyList())
        run(CheckStep.STREAM) { answer(ANSWER_WITHIN) { extension.stream(server) } }
        return steps
    }

    /**
     * [call]'s answer, run in [work], or no answer after [limit]. With [allowSiteChecks], a site's browser check running
     * at the limit gets waited out, as the streams page does.
     */
    private suspend fun <T> answer(
        limit: Duration,
        allowSiteChecks: Boolean = false,
        call: suspend () -> T,
    ): T =
        coroutineScope {
            val asked = async(work) { call() }
            val answer =
                if (allowSiteChecks) {
                    asked.awaitAllowingSiteChecks(limit, siteChecking)
                } else {
                    withTimeoutOrNull(limit) { Answer(asked.await()) }
                }
            if (answer == null) {
                asked.cancel()
                throw SourceFailure(FailReason.NoAnswer)
            }
            answer.value
        }

    private suspend fun start(source: InstalledSource): SourceExtension =
        try {
            load(source)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw SourceFailure(FailReason.WontStart, e)
        } ?: throw SourceFailure(FailReason.WontStart)

    private suspend fun visit(site: String) {
        // Only a web address is requested, whatever the source names.
        if (!site.startsWith("https://") && !site.startsWith("http://")) throw SourceFailure(FailReason.SourceDown)
        var reason = reach(site) ?: return
        if (reason == FailReason.Blocked) {
            // A visit can be refused before a browser check has finished, as on a fresh install (#600). Wait for any
            // check still running, then visit once more, so the site counts as blocked only if it still is.
            withTimeoutOrNull(SITE_CHECK_LIMIT) { siteChecking.first { !it } }
            reason = reach(site) ?: return
        }
        throw SourceFailure(reason)
    }

    /** Why [site] didn't answer, or null when it did. */
    private suspend fun reach(site: String): FailReason? =
        try {
            when (host.http(HostRequest(site)).status) {
                in 200..399 -> null
                403 -> FailReason.Blocked
                429 -> FailReason.RateLimited(null)
                else -> FailReason.SourceDown
            }
        } catch (e: SourceException.Blocked) {
            FailReason.Blocked
        }

    // A source can miss one show, so it counts as not found only when every show comes back empty. Each show gets the
    // time the streams page gives, and any other error reads as it does there: an expired link means the site is down.
    private suspend fun findServers(extension: SourceExtension): List<Server> {
        for (show in KNOWN_SHOWS) {
            val servers =
                try {
                    answer(ANSWER_WITHIN, allowSiteChecks = true) { extension.servers(Episode(show, 1)) }
                } catch (e: SourceException.NotFound) {
                    emptyList()
                } catch (e: SourceException.LinkExpired) {
                    throw SourceFailure(FailReason.SourceDown, e)
                }
            if (servers.isNotEmpty()) return servers
        }
        throw SourceFailure(FailReason.NotFound)
    }
}

// Well-known finished shows that most sites carry, tried in order.
private val KNOWN_SHOWS =
    listOf(
        Anime(
            ids = AnimeIds(anilist = 1, mal = 1, anidb = null, kitsu = null),
            titles = AnimeTitles("Cowboy Bebop", "Cowboy Bebop", "カウボーイビバップ", emptyList()),
            season = Season.Spring,
            year = 1998,
        ),
        Anime(
            ids = AnimeIds(anilist = 5114, mal = 5114, anidb = null, kitsu = null),
            titles =
                AnimeTitles(
                    romaji = "Hagane no Renkinjutsushi: FULLMETAL ALCHEMIST",
                    english = "Fullmetal Alchemist: Brotherhood",
                    native = "鋼の錬金術師 FULLMETAL ALCHEMIST",
                    synonyms = emptyList(),
                ),
            season = Season.Spring,
            year = 2009,
        ),
        Anime(
            ids = AnimeIds(anilist = 1535, mal = 1535, anidb = null, kitsu = null),
            titles = AnimeTitles("DEATH NOTE", "Death Note", "デスノート", emptyList()),
            season = Season.Fall,
            year = 2006,
        ),
    )
