package ani.saikou.neo.tv

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Alpha and beta go out as the preview Discord app, so the logo is their green icon. Discord's headless sessions don't look art assets up by name, so it's a web address, as the cover is.
@RunWith(RobolectricTestRunner::class)
class DiscordLogoTest {
    @Test
    fun logoIsThisChannelsIconOnTheWeb() {
        val logo = ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.discord_logo)
        assertTrue(logo, logo.startsWith("https://") && "/app/src/preview/res/" in logo)
    }
}
