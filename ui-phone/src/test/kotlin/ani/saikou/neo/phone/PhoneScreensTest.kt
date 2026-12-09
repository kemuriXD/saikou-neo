package ani.saikou.neo.phone

import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AccountState
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.SignInProblem
import ani.saikou.neo.shared.pairing.IdentityKey
import ani.saikou.neo.shared.pairing.OutdatedSide
import ani.saikou.neo.shared.pairing.PairedTv
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The design's phone frames are 412 × 917 dp.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h917dp")
class PhoneScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val kemuri = AniListProfile(5412345, "Kemuri", "https://anilist.co/user/5412345")

    @Test
    fun welcomeSignsInWithAniList() {
        var signIns = 0
        compose.setContent { PhoneTheme { WelcomeScreen(onSignIn = { signIns++ }) } }

        compose.onNodeWithText("Sign in here. Watch on your TV.").assertIsDisplayed()
        compose.onNodeWithText("Sign in with AniList").performClick()

        assertEquals(1, signIns)
    }

    @Test
    fun welcomeTurnsCrashReportsOffBeforeSigningIn() {
        val saved = mutableListOf<Boolean>()
        var on by mutableStateOf(true)
        compose.setContent {
            PhoneTheme {
                WelcomeScreen(
                    onSignIn = {},
                    crashReports = on,
                    onCrashReports = {
                        saved += it
                        on = it
                    },
                )
            }
        }

        compose.onNodeWithText("Send crash reports").performScrollTo().assertIsDisplayed()
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNode(isToggleable()).performClick()

        assertEquals(listOf(false), saved)
        compose.onNode(isToggleable()).assertIsOff()
    }

    @Test
    fun aNewSignInShowsTheAccountAndPairsATvNext() {
        var pairs = 0
        compose.setContent { PhoneTheme { SignedInScreen(kemuri, onPair = { pairs++ }) } }

        compose.onNodeWithText("Signed in as Kemuri").assertIsDisplayed()
        compose.onNodeWithText("Your AniList list and progress are ready. Pair a TV next so it signs in too.").assertIsDisplayed()
        compose.onNodeWithText("Pair a TV").performClick()

        assertEquals(1, pairs)
    }

    @Test
    fun checkingSaysWhatIsHappening() {
        compose.setContent { PhoneTheme { CheckingScreen() } }

        compose.onNodeWithText("Checking with AniList…").assertIsDisplayed()
        compose.onNodeWithText("Making sure it’s your account. This only takes a moment.").assertIsDisplayed()
    }

    @Test
    fun theFirstLetterShowsUntilThePictureLoads() {
        val withPicture = kemuri.copy(avatarUrl = "https://example.invalid/avatar.png")
        compose.setContent { PhoneTheme { SignedInScreen(withPicture, onPair = {}) } }

        compose.onNodeWithText("K").assertIsDisplayed()
    }

    @OptIn(ExperimentalCoilApi::class)
    @Test
    fun aLoadedPictureHasNothingBehindIt() {
        val withPicture = kemuri.copy(avatarUrl = "https://example.invalid/avatar.png")
        val picture = AsyncImagePreviewHandler { ColorDrawable(android.graphics.Color.TRANSPARENT).asImage() }
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalAsyncImagePreviewHandler provides picture) {
                PhoneTheme { SignedInScreen(withPicture, onPair = {}) }
            }
        }

        compose.onNodeWithText("K").assertDoesNotExist()
    }

    @Test
    fun aFailedSignInSaysWhatWentWrongAndHowToFixIt() {
        var tries = 0
        compose.setContent { PhoneTheme { SignInProblemScreen(SignInProblem.NO_NETWORK, onTryAgain = { tries++ }) } }

        compose.onNodeWithText("Couldn’t reach AniList").assertIsDisplayed()
        compose
            .onNodeWithText(
                "Your phone looks offline. Check Wi-Fi or mobile data, then try again. Nothing was saved, so you start the sign-in from the top.",
            ).assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()

        assertEquals(1, tries)
    }

    @Test
    fun everySignInProblemHasItsOwnHeading() {
        var problem by mutableStateOf(SignInProblem.NO_NETWORK)
        compose.setContent { PhoneTheme { SignInProblemScreen(problem, onTryAgain = {}) } }
        val headings =
            SignInProblem.entries.map {
                problem = it
                compose.waitForIdle()
                compose
                    .onNodeWithTag(SIGN_IN_PROBLEM_TITLE)
                    .fetchSemanticsNode()
                    .config[SemanticsProperties.Text]
                    .joinToString()
            }

        assertEquals(SignInProblem.entries.size, headings.toSet().size)
    }

    @Test
    fun homeAsksToPairTheFirstTvAndHasNoTvsYet() {
        var accountOpened = false
        compose.setContent { PhoneTheme { HomeScreen(kemuri, onAccount = { accountOpened = true }) } }

        compose.onNodeWithText("Pair your first TV").assertIsDisplayed()
        compose.onNodeWithText("Scan the TV code").assertIsDisplayed()
        compose.onNodeWithText("Type the code instead").assertIsDisplayed()
        compose.onNodeWithText("Your TVs").assertIsDisplayed()
        compose.onNodeWithText("No TVs yet. A TV you pair shows up here, ready to send things to or remove.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Account").performClick()

        assertTrue(accountOpened)
    }

    @Test
    fun accountShowsTheAniListProfile() {
        var opened: String? = null
        var back = false
        compose.setContent {
            PhoneTheme { AccountScreen(kemuri, version = "0.0.5-alpha", onBack = { back = true }, onOpen = { opened = it }) }
        }

        compose.onNodeWithText("Kemuri").assertIsDisplayed()
        compose.onNodeWithText("Signed in with AniList").assertIsDisplayed()
        compose.onNodeWithText("0.0.5-alpha").assertIsDisplayed()
        compose.onNodeWithText("AniList profile").performClick()
        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals("https://anilist.co/user/5412345", opened)
        assertTrue(back)
    }

    @Test
    fun accountCrashReportsSwitchIsOnAndFlipsOff() {
        val saved = mutableListOf<Boolean>()
        var on by mutableStateOf(true)
        compose.setContent {
            PhoneTheme {
                AccountScreen(
                    kemuri,
                    version = "0.0.5-alpha",
                    onBack = {},
                    onOpen = {},
                    crashReports = on,
                    onCrashReports = {
                        saved += it
                        on = it
                    },
                )
            }
        }

        compose.onNodeWithText("Send crash reports").assertIsDisplayed()
        compose
            .onNodeWithText(
                "When the app crashes, send a report so it can be fixed. It includes your AniList name and ID, device details and recent app logs.",
            ).assertIsDisplayed()
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNode(isToggleable()).performClick()

        assertEquals(listOf(false), saved)
        compose.onNode(isToggleable()).assertIsOff()
    }

    @Test
    fun removingATvAsksFirstThenSaysItWasRemoved() {
        val livingRoom = PairedTv("tv-1", "Living room TV", 1_761_868_800)
        var tvs by mutableStateOf(listOf(livingRoom, PairedTv("tv-2", "Bedroom Fire TV", 1_762_041_600)))
        val removed = mutableListOf<PairedTv>()
        compose.setContent {
            PhoneTheme {
                HomeScreen(kemuri, onAccount = {}, tvs = tvs, onRemoveTv = {
                    removed += it
                    tvs = tvs - it
                })
            }
        }

        compose.onNodeWithContentDescription("Options for Living room TV").performClick()
        compose.onNodeWithText("Remove this TV").performClick()
        compose.onNodeWithText("Remove Living room TV?").assertIsDisplayed()
        assertTrue(removed.isEmpty())

        compose.onNodeWithText("Remove").performClick()

        assertEquals(listOf(livingRoom), removed)
        compose.onNodeWithText("Living room TV removed").assertIsDisplayed()
    }

    // TV setup says to choose Send a source on the phone, so a phone with no TVs offers it too (#753).
    @Test
    fun withNoTvsHomeStillSendsASource() {
        var sending = false
        compose.setContent { PhoneTheme { HomeScreen(kemuri, onAccount = {}, onSendSourceToAnyTv = { sending = true }) } }

        compose.onNodeWithText("Send a source").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("No pairing needed. Scan or type the code your TV shows.").assertIsDisplayed()
        compose.onNodeWithText("Send a source").performClick()

        assertTrue(sending)
    }

    @Test
    fun aTvsOptionsOfferRename() {
        val tv = PairedTv("tv-1", "Amazon AFTSSS", 1)
        compose.setContent { PhoneTheme { HomeScreen(kemuri, onAccount = {}, tvs = listOf(tv)) } }

        compose.onNodeWithContentDescription("Options for Amazon AFTSSS").performClick()

        // The dialog itself isn't opened here: a text field in a dialog never goes idle under Robolectric.
        compose.onNodeWithText("Rename").assertIsDisplayed()
        compose.onNodeWithText("Give it a name you’ll recognise").assertIsDisplayed()
    }

    @Test
    fun withTvsSendASourceIsInEachTvsOptions() {
        val livingRoom = PairedTv("tv-1", "Living room TV", 1)
        compose.setContent { PhoneTheme { HomeScreen(kemuri, onAccount = {}, tvs = listOf(livingRoom)) } }

        compose.onNodeWithText("Send a source").assertDoesNotExist()
    }

    @Test
    fun aTvsOptionsSendASourceToIt() {
        val livingRoom = PairedTv("tv-1", "Living room TV", 1)
        val sendTo = mutableListOf<PairedTv>()
        compose.setContent {
            PhoneTheme { HomeScreen(kemuri, onAccount = {}, tvs = listOf(livingRoom), onSendSource = { sendTo += it }) }
        }

        compose.onNodeWithText("Living room TV").performClick()
        compose.onNodeWithText("Send a source").performClick()

        assertEquals(listOf(livingRoom), sendTo)
    }

    @Test
    fun aTvInReachSaysSo() {
        val livingRoom = PairedTv("tv-1", "Living room TV", 1, IdentityKey(ByteArray(65)))
        val bedroom = PairedTv("tv-2", "Bedroom Fire TV", 1, IdentityKey(ByteArray(65)), signedIn = false)
        compose.setContent {
            PhoneTheme { HomeScreen(kemuri, onAccount = {}, tvs = listOf(livingRoom, bedroom), reachable = setOf("tv-1", "tv-2")) }
        }

        compose.onNodeWithText("Signed in · In reach now").assertIsDisplayed()
        compose.onNodeWithText("Signed out · In reach now").assertIsDisplayed()
    }

    @Test
    fun aTvThatNeedsPairingAgainSaysSoAndPairsFromItsOptions() {
        var scanned = false
        val removed = PairedTv("tv-1", "Living room TV", 1, IdentityKey(ByteArray(65)), removedPhone = true)
        compose.setContent {
            // Even when the TV was in reach a moment ago, it can't be reached until it pairs again.
            PhoneTheme { HomeScreen(kemuri, onAccount = {}, tvs = listOf(removed), reachable = setOf("tv-1"), onScan = { scanned = true }) }
        }

        compose.onAllNodesWithText("Pair again to reach it").onLast().assertIsDisplayed()
        compose.onNodeWithText("Living room TV").performClick()
        compose.onNodeWithText("Pair again").performClick()

        assertTrue(scanned)
    }

    @Test
    fun aTvOnAnotherPairingFormatSaysToUpdateRatherThanPairAgain() {
        val removed = PairedTv("tv-1", "Living room TV", 1, IdentityKey(ByteArray(65)), removedPhone = true)
        compose.setContent {
            PhoneTheme { HomeScreen(kemuri, onAccount = {}, tvs = listOf(removed), outdated = mapOf("tv-1" to OutdatedSide.Tv)) }
        }

        compose.onAllNodesWithText("Update Saikou Neo on your TV").onLast().assertIsDisplayed()
        compose.onNodeWithText("Pair again to reach it").assertDoesNotExist()
        compose.onNodeWithText("Living room TV").performClick()
        compose.onNodeWithText("Pair again").assertDoesNotExist()
    }

    @Test
    fun cancelKeepsTheTv() {
        val removed = mutableListOf<PairedTv>()
        compose.setContent {
            PhoneTheme {
                HomeScreen(kemuri, onAccount = {}, tvs = listOf(PairedTv("tv-1", "Living room TV", 1)), onRemoveTv = { removed += it })
            }
        }

        compose.onNodeWithText("Living room TV").performClick()
        compose.onNodeWithText("Remove this TV").performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertTrue(removed.isEmpty())
        compose.onNodeWithText("Remove Living room TV?").assertDoesNotExist()
    }

    @Test
    fun signOutAsksFirst() {
        var signOuts = 0
        compose.setContent {
            PhoneTheme { AccountScreen(kemuri, version = "0.0.5-alpha", onBack = {}, onOpen = {}, onSignOut = { signOuts++ }) }
        }

        compose.onNodeWithText("Sign out").performClick()
        compose.onNodeWithText("Sign out on this phone?").assertIsDisplayed()
        compose.onNodeWithText("Your TVs stay signed in. To sign one out, choose Sign out in its Settings > Account.").assertIsDisplayed()
        assertEquals(0, signOuts)

        // The dialog's Sign out, not the page's.
        compose.onAllNodesWithText("Sign out").onLast().performClick()

        assertEquals(1, signOuts)
    }

    @Test
    fun aPhoneUsesTheWholeWidth() {
        compose.setContent { Box(Modifier.requiredSize(412.dp, 800.dp)) { PhoneColumn { Box(Modifier.testTagContent()) } } }

        compose.onNodeWithTag(CONTENT).assertWidthIsEqualTo(412.dp)
    }

    @Test
    fun aTabletCentresA480DpColumn() {
        compose.setContent { Box(Modifier.requiredSize(800.dp, 1280.dp)) { PhoneColumn { Box(Modifier.testTagContent()) } } }

        compose.onNodeWithTag(CONTENT).assertWidthIsEqualTo(480.dp)
    }
}

private const val CONTENT = "content"

private fun Modifier.testTagContent() = fillMaxSize().testTag(CONTENT)
