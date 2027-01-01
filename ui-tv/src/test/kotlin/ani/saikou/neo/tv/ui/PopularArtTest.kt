package ani.saikou.neo.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.schedule.ScheduleState
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.setup.SetupState
import ani.saikou.neo.shared.setup.SetupStep
import ani.saikou.neo.tv.schedule.ScheduleScreen
import ani.saikou.neo.tv.setup.SetupActions
import ani.saikou.neo.tv.setup.SetupScreen
import ani.saikou.neo.tv.signin.ProfileSignedOutScreen
import ani.saikou.neo.tv.theme.NeoTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Screens with no show of their own stand on a popular show's picture. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PopularArtTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val picture = MutableStateFlow<String?>(null)
    private var looks = 0
    private lateinit var asked: List<Any>

    @Before
    fun images() {
        asked = fakeImages(compose.activity, 1280, 720)
    }

    @After
    fun forget() = forgetFakeImages()

    private fun show(content: @Composable () -> Unit) =
        compose.setContent {
            CompositionLocalProvider(LocalPopularArt provides PopularArt(picture) { looks++ }) { NeoTheme { content() } }
        }

    /** The screen is ready with no picture, and the picture goes in behind it without moving focus. */
    private fun theScreenDoesntWait(button: String) {
        compose.onNode(hasText(button)).assertIsFocused()
        assertTrue(ART !in asked)
        assertEquals(1, looks)

        picture.value = ART
        compose.waitForIdle()

        assertTrue(ART in asked)
        compose.onNode(hasText(button)).assertIsFocused()
    }

    @Test
    fun welcome() {
        show { SetupScreen(SetupState(false, SetupStep.WELCOME, Settings(), null, emptyList(), null), SetupActions(), {}, {}) }
        theScreenDoesntWait("Set up this TV")
    }

    @Test
    fun theSignedOutList() {
        show { ProfileSignedOutScreen(onSignIn = {}) }
        theScreenDoesntWait("Sign in")
    }

    @Test
    fun aScheduleThatDidntLoad() {
        show { ScheduleScreen(ScheduleState.Failed(LoadProblem.OTHER)) }
        theScreenDoesntWait("Try again")
    }

    @Test
    fun withNothingToAskTheScreenIsPlain() {
        compose.setContent { NeoTheme { ProfileSignedOutScreen(onSignIn = {}) } }
        compose.onNode(hasText("Sign in")).assertIsFocused()
        assertTrue(asked.isEmpty())
    }

    private companion object {
        const val ART = "https://art.test/backdrop.png"
    }
}
