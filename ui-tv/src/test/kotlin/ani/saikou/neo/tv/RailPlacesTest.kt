package ani.saikou.neo.tv

import ani.saikou.neo.shared.catalogue.GenreOrder
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.tv.ui.Section
import org.junit.Assert.assertEquals
import org.junit.Test

class RailPlacesTest {
    private val discover = Screen.Section(Section.DISCOVER)
    private val schedule = Screen.Section(Section.SCHEDULE)
    private val genre = Screen.Genre(SearchGenre.FANTASY, GenreOrder.TRENDING)

    @Test
    fun aPageMarksTheSectionItWasOpenedFrom() {
        assertEquals(Section.HOME, listOf(Screen.Home).railSection())
        assertEquals(Section.HOME, listOf(Screen.Home, Screen.SeeMore(HomeRow.TRENDING)).railSection())
        assertEquals(Section.DISCOVER, listOf(Screen.Home, discover, genre).railSection())
        assertEquals(Section.SETTINGS, listOf(Screen.Home, Screen.Details(1), Screen.Sources).railSection())
        assertEquals(Section.PROFILE, listOf(Screen.Home, Screen.SignedOutProfile).railSection())
    }

    @Test
    fun aSectionTakesThePlaceOfTheLastOne() {
        val stack = mutableListOf(Screen.Home, discover, genre)

        stack.goTo(schedule)

        assertEquals(listOf(Screen.Home, schedule), stack)
    }

    @Test
    fun goingBackToTheSectionOnlyClosesWhatsOverIt() {
        val stack = mutableListOf(Screen.Home, discover, genre)

        stack.goTo(discover)

        assertEquals(listOf(Screen.Home, discover), stack)
    }

    @Test
    fun homeClosesEverything() {
        val stack = mutableListOf(Screen.Home, discover, Screen.Details(1), discover)

        stack.goTo(Screen.Home)

        assertEquals(listOf<Screen>(Screen.Home), stack)
    }

    // Two of the same section can't both be on the stack, as they'd share their saved state.
    @Test
    fun aSectionIsOnlyEverThereOnce() {
        val stack = mutableListOf(discover, discover).apply { add(0, Screen.Section(Section.PROFILE)) }.toMutableList<Screen>()
        stack.add(0, Screen.Home)

        stack.goTo(discover)

        assertEquals(listOf(Screen.Home, discover), stack)
    }
}
