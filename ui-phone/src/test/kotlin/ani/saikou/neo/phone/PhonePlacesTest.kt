package ani.saikou.neo.phone

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhonePlacesTest {
    private val start = PhonePlaces()

    @Test
    fun itStartsOnHomeWhereBackLeavesTheApp() {
        assertEquals(PhoneScreen.Home, start.screen)
        assertFalse(start.canGoBack)
    }

    @Test
    fun theBarOnlyShowsTabsWithAScreen() {
        assertEquals(listOf(PhoneTab.Home, PhoneTab.Profile), PhoneTab.shown)
    }

    @Test
    fun aTabIsFoundAsItWasLeft() {
        val inDiscord = start.select(PhoneTab.Profile).open(PhoneScreen.Discord)

        val home = inDiscord.select(PhoneTab.Home)
        assertEquals(PhoneScreen.Home, home.screen)
        assertEquals(PhoneScreen.Discord, home.select(PhoneTab.Profile).screen)
    }

    @Test
    fun theTabOnShowGoesToItsFirstScreen() {
        val status = start.select(PhoneTab.Profile).open(PhoneScreen.Discord).open(PhoneScreen.DiscordStatus)

        assertEquals(PhoneScreen.Account, status.select(PhoneTab.Profile).screen)
    }

    @Test
    fun backGoesThroughTheTabThenHome() {
        val discord = start.select(PhoneTab.Profile).open(PhoneScreen.Discord)

        val profile = discord.back()
        assertEquals(PhoneScreen.Account, profile.screen)
        assertTrue(profile.canGoBack)
        assertEquals(PhoneScreen.Home, profile.back().screen)
        assertFalse(profile.back().canGoBack)
    }

    // A TV connects while the phone is on another tab: its picker still closes, and the tab on show stays.
    @Test
    fun leavingAScreenFindsItsTab() {
        val away =
            start
                .select(PhoneTab.Profile)
                .open(PhoneScreen.Discord)
                .open(PhoneScreen.DiscordPicker)
                .select(PhoneTab.Home)

        val left = away.leave(PhoneScreen.DiscordPicker)
        assertEquals(PhoneScreen.Home, left.screen)
        assertEquals(PhoneScreen.Discord, left.select(PhoneTab.Profile).screen)
        assertEquals(left, left.leave(PhoneScreen.DiscordPicker))
    }

    @Test
    fun pairingTakesTheWholeScreenAndEndsOnHome() {
        val pairing = start.select(PhoneTab.Profile).home(PhoneScreen.Pair)

        assertEquals(PhoneScreen.Pair, pairing.screen)
        assertFalse(pairing.showsBar)
        assertEquals(PhoneScreen.Home, pairing.home().screen)
        assertTrue(pairing.home().showsBar)
    }

    // The same screen on two tabs keeps two scrolls.
    @Test
    fun eachPlaceHasItsOwnKey() {
        val both = start.open(PhoneScreen.Updates).select(PhoneTab.Profile).open(PhoneScreen.Updates)

        assertEquals(4, both.keys.size)
        assertTrue(both.key in both.keys)
        assertFalse(both.back().keys.contains(both.key))
    }

    @Test
    fun everyTabComesBackAfterTheAppIsRestored() {
        val places = start.open(PhoneScreen.Updates).select(PhoneTab.Profile).open(PhoneScreen.Discord)

        @Suppress("UNCHECKED_CAST")
        val saver = PhonePlaces.Saver as androidx.compose.runtime.saveable.Saver<PhonePlaces, Any>
        val saved = with(saver) { SaverScope { true }.save(places) }

        assertEquals(places, saver.restore(requireNotNull(saved)))
    }
}
