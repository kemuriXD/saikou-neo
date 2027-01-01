package ani.saikou.neo.shared.home

import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.art
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

// Long enough to pass over cards moving along a row, short enough for the art to seem to follow focus.
internal val REST = 250.milliseconds

/** The show focus rests on, for the screen to show larger, with its art once that's found. */
public data class RestedShow(
    val card: AnimeCard,
    val logo: Logo = Logo.Loading,
    /** Null until its art is found, so it fades in once, and for a show without any. */
    val backdrop: String? = null,
)

/**
 * Finds the art of the card focus rests on, so the screen can show it and its Details opens with the logo ready. Cards
 * focus only passes over are never asked about. [onRested] gets the rested show, first without its art, or null once
 * focus leaves the cards.
 */
internal class Resting(
    private val scope: CoroutineScope,
    private val library: ArtLibrary,
    private val onRested: (RestedShow?) -> Unit,
) {
    private var waiting: Job? = null

    fun on(card: AnimeCard?) {
        waiting?.cancel()
        if (card == null) {
            onRested(null)
            return
        }
        waiting =
            scope.launch {
                delay(REST)
                onRested(RestedShow(card))
                val art = library.art(card)
                onRested(RestedShow(card, art.logo, art.backdrop ?: card.art))
            }
    }
}
