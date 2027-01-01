package ani.saikou.neo.phone

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue

/** Where the phone is: the [tab] on show, and every tab's own back stack, so going back to a tab finds it as it was left. */
internal data class PhonePlaces(
    val tab: PhoneTab = PhoneTab.Home,
    private val stacks: Map<PhoneTab, List<PhoneScreen>> = PhoneTab.shown.associateWith { listOf(requireNotNull(it.root)) },
) {
    private val stack get() = stacks.getValue(tab)

    /** The screen on show. */
    val screen get() = stack.last()

    /** Pairing, sending and reporting have the whole screen, with their own buttons at the foot. */
    val showsBar get() = screen !in WHOLE_SCREEN

    /** False on Home itself, where Back leaves the app. */
    val canGoBack get() = stack.size > 1 || tab != PhoneTab.Home

    /** Names this screen's place in its tab, to keep its scroll and choices under. */
    val key get() = key(tab, stack.lastIndex)

    /** Every place a tab still holds. */
    val keys get() = stacks.flatMap { (tab, screens) -> screens.indices.map { key(tab, it) } }.toSet()

    fun open(screen: PhoneScreen) = with(tab, stack + screen)

    /** The screen before this one, or Home from another tab's first screen. */
    fun back() = if (stack.size > 1) with(tab, stack.dropLast(1)) else copy(tab = PhoneTab.Home)

    /** Back from [screen] if its tab is still showing it, whichever tab is on show now. */
    fun leave(screen: PhoneScreen): PhonePlaces {
        val holder = stacks.entries.firstOrNull { it.value.size > 1 && it.value.last() == screen } ?: return this
        return with(holder.key, holder.value.dropLast(1))
    }

    /** Another tab as it was left, or this tab's first screen when it's already on show. */
    fun select(next: PhoneTab) = if (next == tab) with(tab, stack.take(1)) else copy(tab = next)

    /** The Home tab, with only [screen] over Home. */
    fun home(screen: PhoneScreen? = null) = with(PhoneTab.Home, listOfNotNull(PhoneScreen.Home, screen)).copy(tab = PhoneTab.Home)

    private fun with(
        tab: PhoneTab,
        stack: List<PhoneScreen>,
    ) = copy(stacks = stacks + (tab to stack))

    private fun key(
        tab: PhoneTab,
        index: Int,
    ) = "$tab/$index/${stacks.getValue(tab)[index]}"

    companion object {
        /** Each tab with its screens, such as "Home/Home/Updates", the one on show first. */
        val Saver: Saver<PhonePlaces, *> =
            listSaver<PhonePlaces, String>(
                save = { places ->
                    val onShow = places.stacks.entries.sortedByDescending { it.key == places.tab }
                    onShow.map { (tab, screens) -> (listOf(tab.name) + screens.map { it.name }).joinToString("/") }
                },
                restore = { saved ->
                    val stacks =
                        saved.associate { line ->
                            val names = line.split("/")
                            PhoneTab.valueOf(names.first()) to names.drop(1).map(PhoneScreen::valueOf)
                        }
                    // A tab switched on by an update since then starts on its first screen.
                    PhonePlaces(stacks.keys.first(), PhonePlaces().stacks + stacks)
                },
            )

        private val WHOLE_SCREEN =
            setOf(
                PhoneScreen.Scan,
                PhoneScreen.Type,
                PhoneScreen.Pair,
                PhoneScreen.SendScan,
                PhoneScreen.SendType,
                PhoneScreen.Send,
                PhoneScreen.Report,
                PhoneScreen.Finish,
            )
    }
}

/** Shows [screen] for where [places] is, and keeps the scroll and choices of every screen a tab still holds. */
@Composable
internal fun KeptPlaces(
    places: PhonePlaces,
    screen: @Composable (PhoneScreen) -> Unit,
) {
    val holder = rememberSaveableStateHolder()
    var held by remember { mutableStateOf(places.keys) }
    holder.SaveableStateProvider(places.key) { screen(places.screen) }
    LaunchedEffect(places) {
        (held - places.keys).forEach(holder::removeState)
        held = places.keys
    }
}
