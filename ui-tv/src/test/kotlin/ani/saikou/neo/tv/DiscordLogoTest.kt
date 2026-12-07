package ani.saikou.neo.tv

import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordLogoTest {
    // The status goes out through Discord's headless sessions, which don't look art assets up by name, so the logo
    // showed as a "?". A web address shows, as the cover does.
    @Test
    fun logoIsAWebAddress() {
        assertTrue(DISCORD_LOGO, DISCORD_LOGO.startsWith("https://"))
    }
}
