package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock

/** The list services the TV writes to. */
public enum class Service { ANILIST, MYANIMELIST }

/** Whether a [Service] answers right now, as every request to it has shown (ADR 0090). */
public sealed interface ServiceState {
    public data object Up : ServiceState

    /** Nothing useful came back since [since], in milliseconds. */
    public data class Down(
        val since: Long,
    ) : ServiceState

    /** It asked for fewer requests, until [until], in milliseconds. */
    public data class RateLimited(
        val until: Long,
    ) : ServiceState
}

/**
 * The one place that decides whether AniList or MyAnimeList is down, rate-limited or up (#787). Every request reports its
 * outcome here, the catalogue's too, so screens and waiting changes act on the same answer instead of each running into a
 * dead service. [now] is in milliseconds.
 */
public class ServiceHealth(
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val states = MutableStateFlow(Service.entries.associateWith { ServiceState.Up as ServiceState })
    private val comebacks = mutableListOf<(Service) -> Unit>()

    /** Each service's state as last reported. A rate limit that has run out still shows here until [state] is asked. */
    public val all: StateFlow<Map<Service, ServiceState>> = states.asStateFlow()

    /** The state of [service] now. A rate limit that has run out is up again. */
    public fun state(service: Service): ServiceState {
        val state = states.value.getValue(service)
        return if (state is ServiceState.RateLimited && now() >= state.until) ServiceState.Up else state
    }

    /** [service] answered properly. */
    public fun succeeded(service: Service) {
        set(service) { ServiceState.Up }
    }

    /**
     * A request to [service] failed with [error]. Only an outage or a rate limit changes the state: a refusal of the change
     * itself shows the service is answering. [notJson] when the answer wasn't the service's own, such as a maintenance page.
     */
    public fun failed(
        service: Service,
        error: AniListError,
        notJson: Boolean = false,
    ) {
        when {
            notJson || error is AniListError.Network -> down(service)

            error is AniListError.RateLimited -> limited(service, error)

            error is AniListError.Http -> if (error.outage(service)) down(service) else succeeded(service)

            // A refused token says nothing about the service.
            error is AniListError.SignedOut -> Unit

            // MyAnimeList's answers are read as its own JSON, so anything else is something in front of it.
            service == Service.MYANIMELIST -> down(service)

            // AniList answered, just not with the show asked for.
            else -> succeeded(service)
        }
    }

    /**
     * Whether a token [service] refused means the user is signed out: only while it's otherwise answering, as a service
     * under strain refuses good tokens (ADR 0090).
     */
    public fun tokenRefusalMeansSignedOut(service: Service): Boolean = state(service) is ServiceState.Up

    /** [listener] hears each time a service that was down or rate-limited answers again, once per outage. */
    public fun onComeback(listener: (Service) -> Unit) {
        synchronized(comebacks) { comebacks += listener }
    }

    private fun down(service: Service) {
        set(service) { if (it is ServiceState.Down) it else ServiceState.Down(now()) }
    }

    private fun limited(
        service: Service,
        error: AniListError.RateLimited,
    ) {
        set(service) { ServiceState.RateLimited(now() + error.retryAfter.inWholeMilliseconds) }
    }

    private fun set(
        service: Service,
        change: (ServiceState) -> ServiceState,
    ) {
        var before: ServiceState = ServiceState.Up
        states.update { map ->
            before = map.getValue(service)
            map + (service to change(before))
        }
        val wasOut = before is ServiceState.Down || (before is ServiceState.RateLimited)
        if (wasOut && states.value.getValue(service) is ServiceState.Up) {
            synchronized(comebacks) { comebacks.toList() }.forEach { it(service) }
        }
    }
}

// 5xx and 408 are the service struggling. MyAnimeList also throttles with 403 and answers maintenance with a redirect.
private fun AniListError.Http.outage(service: Service): Boolean =
    statusCode >= SERVER_ERROR || statusCode == REQUEST_TIMEOUT ||
        (service == Service.MYANIMELIST && (statusCode == FORBIDDEN || statusCode in REDIRECTS))

private const val SERVER_ERROR = 500
private const val REQUEST_TIMEOUT = 408
private const val FORBIDDEN = 403
private val REDIRECTS = 300..399

/** Reports each MyAnimeList call's outcome to [health] (#787). */
public class HealthReportingMalClient(
    private val inner: MalListClient,
    private val health: ServiceHealth,
) : MalListClient {
    override suspend fun show(
        token: String,
        malId: Int,
    ): AniListResult<ShowEntry> = inner.show(token, malId).reported()

    override suspend fun save(
        token: String,
        malId: Int,
        update: ProgressUpdate,
    ): AniListResult<Unit> = inner.save(token, malId, update).reported()

    override suspend fun restore(
        token: String,
        malId: Int,
        entry: ListEntry,
    ): AniListResult<Unit> = inner.restore(token, malId, entry).reported()

    override suspend fun remove(
        token: String,
        malId: Int,
    ): AniListResult<Unit> = inner.remove(token, malId).reported()

    private fun <T> AniListResult<T>.reported(): AniListResult<T> {
        when (this) {
            is AniListResult.Success -> health.succeeded(Service.MYANIMELIST)
            is AniListResult.Failure -> health.failed(Service.MYANIMELIST, error)
        }
        return this
    }
}
