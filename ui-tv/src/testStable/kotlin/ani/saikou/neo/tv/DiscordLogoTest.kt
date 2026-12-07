package ani.saikou.neo.tv

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Stable goes out as the stable Discord app, so the logo is its icon. Discord's headless sessions don't look art assets up by name, so it's a web address, as the cover is.
@RunWith(RobolectricTestRunner::class)
class DiscordLogoTest {
    @Test
    fun logoIsThisChannelsIconOnTheWeb() {
        val logo = ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.discord_logo)
        assertTrue(logo, logo.startsWith("https://") && "/app/src/main/res/" in logo)
    }
}
