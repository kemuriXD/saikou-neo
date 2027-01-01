package ani.saikou.neo.shared.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.account.ListedProgress
import ani.saikou.neo.shared.account.WatchedEpisodes
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniListClient
import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AniZipClient
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.ChiakiEntry
import ani.saikou.neo.shared.catalogue.ChiakiKind
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.catalogue.ShowArt
import ani.saikou.neo.shared.catalogue.art
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.PickUp
import ani.saikou.neo.shared.home.PickUpSides
import ani.saikou.neo.shared.home.RETRY_EVERY
import ani.saikou.neo.shared.home.USUAL_EPISODE
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.home.airedEpisodes
import ani.saikou.neo.shared.home.pickUp
import ani.saikou.neo.shared.home.picksUpAt
import ani.saikou.neo.shared.home.upNext
import ani.saikou.neo.shared.playback.EpisodeAiring
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.LastServer
import ani.saikou.neo.shared.playback.NextPlay
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.sources.InstalledSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// On a first visit the art takes about twice as long as AniList's details, so Details waits this long for it.
internal val ART_WAIT = 3.seconds

private const val CARDS_PER_ASK = 50

public sealed interface DetailsState {
    public data object Loading : DetailsState

    public data class Loaded(
        val details: AnimeDetails,
        val synopsis: Synopsis = parseSynopsis(details.description),
        /** The show's backdrop, or AniList's art without one. Null until its art is found, so it fades in once. */
        val backdrop: String? = null,
        /** The title logo, found with the backdrop. */
        val logo: Logo = Logo.Loading,
        /** Null until AniZip has answered, or couldn't be reached. */
        val episodes: EpisodeList? = null,
        /** AniList's score at first. The other sites' join as they answer. */
        val ratings: Ratings = Ratings(details.card.averageScore),
        /** How far this TV got in the show, or null if it hasn't been watched here. */
        val progress: WatchProgress? = null,
        /** Where AniList has the signed-in user in the show, if it's on their Watching or Rewatching list. */
        val listed: ListedProgress? = null,
        /** The signed-in user's AniList progress, whatever the show's status. Null signed out or when it can't be read. */
        val aniList: AniListWatched? = null,
        /** False in private mode, where this TV's place wins without asking (ADR 0053). */
        val asks: Boolean = true,
        /** True when AniList failed and [details] is what it last sent for the show (#319). */
        val saved: Boolean = false,
        /** Chiaki's watch order for the whole series. Null until it answers, or when it doesn't list the show (ADR 0088). */
        val chiaki: List<ChiakiStep>? = null,
        /** What the main button plays on. Null until a server has played the show, or when its source is gone. */
        val playsFrom: PlaysFrom? = null,
        /** What the show's studio also made, its best known first. Empty until Recommendations is shown. */
        val fromStudio: List<AnimeCard> = emptyList(),
        /** The shows in the watch order the signed-in user has watched. Null while that isn't known, as when signed out. */
        val seriesWatched: Set<Int>? = null,
    ) : DetailsState {
        /** Whether [episode] is watched, or how much of it is (ADR 0052). */
        public fun markFor(episode: Int): EpisodeMark? = episodeMark(episode, place, aniList?.progress, aniList?.sendsWatching == false)

        /** Where to pick up from this TV's place and AniList's, and whether to ask (ADR 0050). */
        val pickUp: PickUp?
            get() = pickUp(progress, listed).let { if (!asks && it is PickUp.Ask) PickUp.At(it.thisTv) else it }

        /** The place Details carries on from until the viewer picks another. */
        val place: WatchProgress? get() = pickUp?.place

        /** Where to carry on: [place], or the next episode once it's watched to the end. Null with nothing left that's out. */
        val upNext: WatchProgress? get() = place?.upNext(airedEpisodes(details.card.episodes, details.nextEpisode?.number))

        /**
         * [upNext] while there's saved progress in it to resume, so the main button says Resume. An episode never started,
         * such as the one after AniList's place or after one watched to the end, plays from its start instead (#608).
         */
        val resume: WatchProgress? get() = upNext?.takeIf { it.resumeAtMs(it.episode) != null }

        /** The episode the main button plays, which it names (#761): [upNext], or else the first not yet watched. */
        val playsEpisode: Int get() = upNext?.episode ?: episodes?.nextToWatch(null) ?: 1

        /**
         * When [episode] is to air by AniList's schedule, for the streams page to wait for (#721). Null when that isn't
         * known, or when [details] is a saved copy, whose schedule may be long past. An episode before AniList's next one,
         * or of a show with no next one, is out whatever the TV's clock says, so a clock that's behind can't hold it back.
         */
        public fun airing(episode: Int): EpisodeAiring? {
            val next = details.nextEpisode
            if (saved || next == null || episode < next.number) return null
            val at = details.airingAt[episode] ?: next.takeIf { it.number == episode }?.airingAtEpochSeconds
            return at?.let { EpisodeAiring(it, episodes?.episodes?.firstOrNull { e -> e.number == episode }?.airDate) }
        }
    }

    /** AniList's details didn't load, [offline] when that was for the network. */
    public data class Failed(
        val offline: Boolean = false,
    ) : DetailsState
}

/** The [source]'s and the [server]'s names. */
public data class PlaysFrom(
    val source: String,
    val server: String,
)

/** How many episodes of the show [userId] has watched on AniList: 0 when it isn't on their list. */
public data class AniListWatched(
    val userId: Int,
    val progress: Int,
    /** False when watching on this TV doesn't update AniList for the show, so this TV's finished episodes show too (#722). */
    val sendsWatching: Boolean = true,
)

/**
 * Loads one anime's details from AniList, and its backdrop and logo from [library] at the same time. Art found while the
 * viewer rested on the show's card is there at once; otherwise Details waits up to [ART_WAIT] for it. The title is the
 * logo only if the art came by then, so the title never swaps in front of the viewer. A backdrop found later still fades
 * in. The episodes come from AniZip once AniList's details are in, with AniList's dates where AniZip has none, read on
 * a clock [zoneOffsetSeconds] ahead of UTC. Those after [today] haven't aired, and they're left out of the list unless
 * [showUpcomingEpisodes]. The [raters] are asked once AniList's details are in, and for IMDb once AniZip gives its id.
 * MAL's filler and recap episodes join the list when MAL answers.
 * [progress] is how far this TV got in the show, if anywhere, and again each time the player saves more.
 * Opening it calls [warmSources], so the sources' sites are ready by the time an episode is played.
 * The main button plays on the show's [lastServer], while its source is among those [installed] and usable (#499).
 * If the details fail to load, [retry] loads them again. Failed for the network, Details tries again by itself every 30
 * seconds while the failure is on screen, as Home does (#598).
 */
public class DetailsViewModel(
    private val client: AniListClient,
    private val library: ArtLibrary,
    private val aniZip: AniZipClient,
    private val raters: Raters,
    private val animeId: Int,
    private val today: AirDate,
    private val showUpcomingEpisodes: Boolean = true,
    private val progress: Flow<WatchProgress?> = flowOf(null),
    private val listed: suspend () -> ListedProgress? = { null },
    private val sides: PickUpSides? = null,
    private val marks: WatchedEpisodes? = null,
    private val zoneOffsetSeconds: Int = 0,
    warmSources: () -> Unit = {},
    private val asksWhereToPickUp: Boolean = true,
    lastServer: Flow<LastServer?> = flowOf(null),
    installed: Flow<List<InstalledSource>?> = flowOf(null),
    private val chiaki: suspend (malId: Int) -> List<ChiakiEntry>? = { null },
    /** MAL's cover for an entry, for the few in Chiaki's order that AniList doesn't have. */
    private val malCover: suspend (malId: Int) -> String? = { null },
    /** Whether watching on this TV updates [animeId] on the AniList list of the user given, and again when that changes. */
    private val sendsWatching: (userId: Int) -> Flow<Boolean> = { flowOf(true) },
) : ViewModel() {
    private val mutableState = MutableStateFlow<DetailsState>(DetailsState.Loading)
    public val state: StateFlow<DetailsState> = mutableState.asStateFlow()

    // The show's last server, standing in until its source names it for the episode, with the audio it played.
    private val playsOn =
        combine(lastServer, installed) { last, sources ->
            last ?: return@combine null
            val source = sources?.firstOrNull { it.id == last.sourceId && it.problem == null } ?: return@combine null
            PlayServer(source, FoundServer("", last.name, last.edition, null), 1) to last.audio
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun playsFrom(): PlaysFrom? = playsOn.value?.let { (server) -> PlaysFrom(server.source.name, server.server.name) }

    private var failedInView = false
    private var retrying: Job? = null

    init {
        warmSources()
        load()
    }

    /** Loads the details again after they failed. */
    public fun retry() {
        if (state.value !is DetailsState.Failed) return
        mutableState.value = DetailsState.Loading
        load()
    }

    /** Call with true while the failure is shown, and false once it isn't, so Details only tries again while seen. */
    public fun watchFailed(inView: Boolean) {
        failedInView = inView
        retryLater()
    }

    /** Starts the 30 second timer over, if Details failed for the network and that's on screen. */
    private fun retryLater() {
        retrying?.cancel()
        if (!failedInView || (state.value as? DetailsState.Failed)?.offline != true) return
        retrying =
            viewModelScope.launch {
                delay(RETRY_EVERY)
                retry()
            }
    }

    private fun load() {
        val details = viewModelScope.async { client.details(animeId) }
        // A film's title is only needed when TMDB can't find it by its IMDb id.
        val art =
            viewModelScope.async {
                library.art(animeId) { (details.await() as? AniListResult.Success)?.value?.card }
            }
        viewModelScope.launch {
            val result = details.await()
            if (result !is AniListResult.Success) {
                art.cancel()
                mutableState.value = DetailsState.Failed(offline = (result as? AniListResult.Failure)?.error is AniListError.Network)
                retryLater()
                return@launch
            }
            // The episodes and ratings can come before or after Details shows, so they're kept here as well as in the state.
            var episodes: EpisodeList? = null
            var kinds = emptyMap<Int, EpisodeKind>()
            var ratings = Ratings(result.value.card.averageScore)

            fun rate(change: (Ratings) -> Ratings) {
                ratings = change(ratings)
                mutableState.update { (it as? DetailsState.Loaded)?.copy(ratings = ratings) ?: it }
            }

            fun show(list: EpisodeList) {
                val shown = list.copy(kinds = kinds)
                episodes = shown
                mutableState.update { (it as? DetailsState.Loaded)?.copy(episodes = shown) ?: it }
            }
            launch { raters.mal(result.value)?.let { score -> rate { it.copy(mal = score) } } }
            // MAL can take a few seconds for a long show, so its filler and recaps join the list once it answers.
            launch {
                kinds = raters.episodeKinds(result.value) ?: return@launch
                episodes?.let(::show)
            }
            launch {
                val aniZipEpisodes = aniZip.episodes(animeId)
                show(episodeList(result.value, aniZipEpisodes, today, showUpcomingEpisodes, zoneOffsetSeconds))
                val omdb = aniZipEpisodes?.imdbId?.let { raters.omdb(result.value, it) } ?: return@launch
                rate { it.copy(imdb = omdb.imdb, rottenTomatoes = omdb.rottenTomatoes) }
            }
            // The list is read while the art is found. It can come before or after Details shows.
            var onList: ListedProgress? = null
            launch {
                onList = listed() ?: return@launch
                mutableState.update { (it as? DetailsState.Loaded)?.copy(listed = onList) ?: it }
            }
            // So is the entry the marks come from, which then follows each change the TV makes to it (ADR 0052).
            var watched: AniListWatched? = null
            launch {
                val read = marks?.entry(animeId) ?: return@launch
                watched = AniListWatched(read.userId, read.show.entry?.progress ?: 0)
                mutableState.update { (it as? DetailsState.Loaded)?.copy(aniList = watched) ?: it }
                // Answering the question in the player, or the setting, can change it while Details is open.
                launch {
                    sendsWatching(read.userId).collect { sends ->
                        watched = watched?.copy(sendsWatching = sends)
                        mutableState.update { state ->
                            (state as? DetailsState.Loaded)?.let { it.copy(aniList = it.aniList?.copy(sendsWatching = sends)) } ?: state
                        }
                    }
                }
                marks.changes.filter { it.animeId == animeId && it.userId == read.userId }.collect { change ->
                    val progress = if (change.status == null) 0 else change.progress ?: return@collect
                    watched = watched?.copy(progress = progress)
                    mutableState.update { (it as? DetailsState.Loaded)?.withAniList(progress) ?: it }
                }
            }
            val found = withTimeoutOrNull(ART_WAIT) { art.await() }
            val saved = progress.stateIn(this)
            launch { saved.collect { now -> mutableState.update { (it as? DetailsState.Loaded)?.copy(progress = now) ?: it } } }
            launch {
                playsOn.collect { mutableState.update { now -> (now as? DetailsState.Loaded)?.copy(playsFrom = playsFrom()) ?: now } }
            }
            val loaded =
                DetailsState.Loaded(
                    result.value,
                    episodes = episodes,
                    ratings = ratings,
                    progress = saved.value,
                    listed = onList,
                    aniList = watched,
                    asks = asksWhereToPickUp,
                    saved = result.saved,
                    playsFrom = playsFrom(),
                )
            if (found != null) {
                mutableState.value = loaded.withArt(found)
                return@launch
            }
            mutableState.value = loaded.copy(logo = Logo.None)
            val shown = art.await()
            mutableState.update { (it as DetailsState.Loaded).withArt(shown, logo = Logo.None) }
        }
    }

    private var seriesAsked = false

    // Chiaki's answer, kept so that asking AniList again for its cards doesn't ask Chiaki again.
    private var chiakiAnswer: List<ChiakiEntry>? = null

    /**
     * Asks Chiaki for the series' watch order the first time Watch order is shown, and adds it with AniList's cards for
     * its entries once they're in. Chiaki blocks an address after about 15 quick requests, so it isn't asked for every
     * show that's opened (ADR 0088). When AniList can't give the cards, showing Watch order again asks it again.
     */
    public fun showWatchOrder() {
        val loaded = state.value as? DetailsState.Loaded ?: return
        if (seriesAsked) return
        seriesAsked = true
        viewModelScope.launch { addWatched(loaded.details.watchOrder().map { it.card.id }) }
        viewModelScope.launch {
            val series = chiakiOrder(loaded.details) ?: return@launch
            launch { addWatched(series.filter { it.openable }.map { it.card.id }) }
            mutableState.update { (it as? DetailsState.Loaded)?.copy(chiaki = series) ?: it }
        }
    }

    // Asks which of [ids] the signed-in user has watched, for the dots on the watch order.
    private suspend fun addWatched(ids: List<Int>) {
        for (some in ids.distinct().chunked(CARDS_PER_ASK)) {
            val watched = client.completed(some) ?: return
            mutableState.update { (it as? DetailsState.Loaded)?.run { copy(seriesWatched = seriesWatched.orEmpty() + watched) } ?: it }
        }
    }

    private var studioAsked = false

    /** Asks what else the show's studio made, the first time Recommendations is shown. */
    public fun showRecommendations() {
        val details = (state.value as? DetailsState.Loaded)?.details ?: return
        val studio = details.studioId ?: return
        if (studioAsked) return
        studioAsked = true
        viewModelScope.launch {
            val made = client.studioAnime(studio)
            // Showing Recommendations again asks again.
            if (made !is AniListResult.Success) studioAsked = false
            val recommended = details.recommendations.mapTo(mutableSetOf(details.card.id)) { it.id }
            val others = (made as? AniListResult.Success)?.value.orEmpty().filter { it.id !in recommended }
            mutableState.update { (it as? DetailsState.Loaded)?.copy(fromStudio = others) ?: it }
        }
    }

    /**
     * Chiaki's order for the show's series, with AniList's cards for its entries, or null without one. Also null while
     * AniList can't give a card it has, as that entry would show Chiaki's title instead of the one the app shows (#733).
     */
    private suspend fun chiakiOrder(details: AnimeDetails): List<ChiakiStep>? {
        val malId = details.malId ?: return null
        val order = chiakiAnswer ?: chiaki(malId)?.also { chiakiAnswer = it } ?: return null
        val ids = order.filter { it.kind != ChiakiKind.Extra }.mapNotNull { it.aniListId }.distinct()
        // AniList gives up to 50 cards an ask.
        val answers = ids.chunked(CARDS_PER_ASK).map { client.cards(it) }
        val cards =
            answers
                .flatMap { (it as? AniListResult.Success)?.value.orEmpty() }
                .associate { it.card.id to it.card } + (details.card.id to details.card)
        // AniList's own answer leaves out only what it doesn't have. A failed or saved one can leave out what it does.
        val missing = ids.any { it !in cards }
        if (missing && answers.any { it !is AniListResult.Success || it.saved }) {
            seriesAsked = false
            return null
        }
        // Chiaki's own covers turn app requests away, so the few entries AniList lacks take MAL's.
        val covers =
            order
                .filter { it.kind != ChiakiKind.Extra && it.aniListId?.let(cards::containsKey) != true }
                .map { it.malId }
                .distinct()
                .mapNotNull { id -> malCover(id)?.let { id to it } }
                .toMap()
        return chiakiSteps(order, cards, animeId, malId, covers)
    }

    /**
     * What the main button does: play the episode it names on the show's last server, from where this TV stopped, or
     * open that episode's servers when there's no server to play on (#499). After "where to pick up", it's the place
     * picked. Play in an episode's menu does the same for that [episode].
     */
    public fun play(episode: Int? = null): NextPlay? {
        val loaded = state.value as? DetailsState.Loaded ?: return null
        val episode = episode ?: loaded.playsEpisode
        val (server, audio) = playsOn.value ?: return NextPlay.Choose(episode)
        val title =
            loaded.episodes
                ?.episodes
                ?.firstOrNull { it.number == episode }
                ?.title
        return NextPlay.Play(
            PlayRequest(
                loaded.details,
                episode,
                title,
                listOf(server),
                0,
                loaded.backdrop,
                loaded.episodes,
                loaded.place,
                audio = audio,
                findServer = true,
                resume = true,
                // Only the show's last server plays, as before (#760).
                triesNext = false,
                logo = loaded.logo,
            ),
        )
    }

    /** AniList's place was picked: this TV carries on there. */
    public fun keepAniList() {
        val asked = (state.value as? DetailsState.Loaded)?.pickUp as? PickUp.Ask ?: return
        mutableState.update { (it as? DetailsState.Loaded)?.copy(progress = asked.aniList) ?: it }
        sides?.saveHere(animeId, asked.aniList)
    }

    /** This TV's place was picked: AniList moves to the episodes watched here. */
    public fun keepThisTv() {
        val loaded = state.value as? DetailsState.Loaded ?: return
        val asked = loaded.pickUp as? PickUp.Ask ?: return
        val listed = loaded.listed ?: return
        val watched = asked.thisTv.picksUpAt - 1
        mutableState.update { (it as? DetailsState.Loaded)?.withAniList(watched)?.copy(listed = listed.copy(progress = watched)) ?: it }
        viewModelScope.launch { sides?.moveAniList(animeId, watched, listed) }
    }

    /** Forgets how far this TV got in [episode], so it plays from its start. What's watched before it stays. */
    public fun resetProgress(episode: Int) {
        val here = (state.value as? DetailsState.Loaded)?.progress ?: return
        if (here.resumeAtMs(episode) == null) return
        val reset = here.copy(watched = Duration.ZERO)
        mutableState.update { (it as? DetailsState.Loaded)?.copy(progress = reset) ?: it }
        sides?.saveHere(animeId, reset)
    }

    /** Mark watched up to here: AniList, and this TV's place, move to [episode] (ADR 0052). */
    public fun markWatched(episode: Int): Unit = mark(episode, watched = true)

    /** Mark unwatched: AniList goes back to the episode before [episode], and so does a place here past it. */
    public fun markUnwatched(episode: Int): Unit = mark(episode, watched = false)

    // Shows straight away, and goes back if AniList doesn't take it.
    private fun mark(
        episode: Int,
        watched: Boolean,
    ) {
        val marks = marks ?: return
        val loaded = state.value as? DetailsState.Loaded ?: return
        val before = loaded.aniList ?: return
        val title = loaded.details.card.title
        if (watched == (loaded.markFor(episode) == EpisodeMark.Watched)) return
        // Only finished here, with AniList already behind it: only this TV's place goes back.
        if (!watched && episode > before.progress) {
            moveHere(episode, watched = false, userId = null, progress = before.progress)
            return
        }
        val to = if (watched) episode else episode - 1
        mutableState.update { (it as? DetailsState.Loaded)?.withAniList(to) ?: it }
        // Its notice, with Undo, can show before AniList's answer comes back (#722).
        sides?.marking(animeId, before.userId, to)
        viewModelScope.launch {
            val sent =
                if (watched) {
                    marks.markWatched(animeId, episode, before.userId, title)
                } else {
                    marks.markUnwatched(animeId, episode, before.userId, title)
                }
            if (!sent) {
                sides?.markFailed(animeId, before.userId, to)
                // Unless another mark has shown since.
                mutableState.update {
                    (it as? DetailsState.Loaded)?.takeIf { it.aniList?.progress == to }?.withAniList(before.progress)
                        ?: it
                }
                return@launch
            }
            moveHere(episode, watched, before.userId, to)
        }
    }

    // This TV's place moves with a mark, so the two agree and Details doesn't ask where to pick up. A mark AniList took, for
    // [userId] at [progress], keeps the place before it, so Undo on its notice can put it back (#722).
    private fun moveHere(
        episode: Int,
        watched: Boolean,
        userId: Int?,
        progress: Int,
    ) {
        val loaded = state.value as? DetailsState.Loaded ?: return
        val here = loaded.progress
        val length = here?.length ?: loaded.details.episodeMinutes?.minutes ?: USUAL_EPISODE
        val moved =
            when {
                watched && (here == null || here.picksUpAt <= episode) -> WatchProgress(episode, length, length, null)
                !watched && here != null && here.picksUpAt > episode -> WatchProgress(episode, Duration.ZERO, length, null)
                else -> null
            }
        moved?.let { place -> mutableState.update { (it as? DetailsState.Loaded)?.copy(progress = place) ?: it } }
        when {
            userId != null -> sides?.markedHere(animeId, userId, progress, here, moved)
            moved != null -> sides?.saveHere(animeId, moved)
        }
    }
}

private fun DetailsState.Loaded.withAniList(progress: Int) =
    copy(aniList = aniList?.copy(progress = progress), listed = listed?.copy(progress = progress))

private fun DetailsState.Loaded.withArt(
    art: ShowArt,
    logo: Logo = art.logo,
) = copy(backdrop = art.backdrop ?: details.card.art, logo = logo)
