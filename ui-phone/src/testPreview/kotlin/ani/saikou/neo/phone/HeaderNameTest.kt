package ani.saikou.neo.phone

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AniListProfile
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Home's header names the build the way the TV does (#741).
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rGB-w412dp-h917dp")
class HeaderNameTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun namesTheChannelAsTheTvDoes() {
        compose.setContent { PhoneTheme { HomeScreen(AniListProfile(1, "Kemuri", "https://anilist.co/user/1"), onAccount = {}) } }

        compose.onNodeWithText(if (BuildConfig.FLAVOR == "alpha") "Saikou Neo Alpha" else "Saikou Neo Beta").assertExists()
    }
}
