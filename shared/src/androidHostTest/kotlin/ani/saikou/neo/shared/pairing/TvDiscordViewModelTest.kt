package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.discord.DiscordProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class TvDiscordViewModelTest {
    private val main = StandardTestDispatcher()
    private val profile = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")
    private val connected = TvDiscord.Connected(profile)

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun showsWhatTheTvKeepsThenWhatDiscordSays() =
        runTest(main) {
            val discordAnswers = CompletableDeferred<TvDiscord>()
            val model = TvDiscordViewModel({ connected }, { discordAnswers.await() }, {}, io = main)
            advanceUntilIdle()
            // Nothing's read, and Discord isn't asked, until Settings opens.
            assertNull(model.state.value)

            model.refresh()

            advanceUntilIdle()
            assertEquals(connected, model.state.value)

            discordAnswers.complete(TvDiscord.NotConnected(endedByDiscord = true))
            advanceUntilIdle()
            assertEquals(TvDiscord.NotConnected(endedByDiscord = true), model.state.value)
        }

    @Test
    fun refreshReadsAgain() =
        runTest(main) {
            var kept: TvDiscord = TvDiscord.NotConnected(endedByDiscord = false)
            val model = TvDiscordViewModel({ kept }, { kept }, {}, io = main)
            model.refresh()
            advanceUntilIdle()

            kept = connected
            model.refresh()
            advanceUntilIdle()

            assertEquals(connected, model.state.value)
        }

    @Test
    fun disconnectEndsNotConnectedEvenWhileDiscordIsStillBeingAsked() =
        runTest(main) {
            var disconnects = 0
            val neverAnswers = CompletableDeferred<TvDiscord>()
            val model = TvDiscordViewModel({ connected }, { neverAnswers.await() }, { disconnects++ }, io = main)
            model.refresh()
            advanceUntilIdle()

            model.disconnect()
            advanceUntilIdle()
            // A late answer from the check doesn't bring the account back.
            neverAnswers.complete(connected)
            advanceUntilIdle()

            assertEquals(1, disconnects)
            assertEquals(TvDiscord.NotConnected(endedByDiscord = false), model.state.value)
        }
}
