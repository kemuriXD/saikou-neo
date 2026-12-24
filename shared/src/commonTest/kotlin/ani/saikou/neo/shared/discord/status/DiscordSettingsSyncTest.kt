package ani.saikou.neo.shared.discord.status

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DiscordSettingsSyncTest {
    private val hidden = DiscordStatusSettings(title = false, cover = false)
    private val noProgress = DiscordStatusSettings(progress = false)

    private class MemoryStore(
        var saved: PhoneDiscordSettings = PhoneDiscordSettings(),
    ) : DiscordSettingsStore {
        override fun read() = saved

        override fun save(settings: PhoneDiscordSettings) {
            saved = settings
        }
    }

    /** A TV for each ID. One in [outOfReach] can't be reached; one in [refusing] answers that it kept nothing. */
    private class Tvs {
        val outOfReach = mutableSetOf<String>()
        val refusing = mutableSetOf<String>()
        val got = mutableMapOf<String, DiscordStatusSettings>()
        val sends = mutableListOf<String>()
        var gate: CompletableDeferred<Unit>? = null

        suspend fun send(
            tvId: String,
            settings: DiscordStatusSettings,
        ): Boolean {
            sends += tvId
            gate?.await()
            if (tvId in outOfReach) throw IOException("Out of reach")
            if (tvId in refusing) return false
            got[tvId] = settings
            return true
        }
    }

    private val store = MemoryStore(PhoneDiscordSettings(tvs = mapOf(LIVING_ROOM to null, DEN to null)))
    private val tvs = Tvs()

    private fun TestScope.sync() = DiscordSettingsSync(store, StandardTestDispatcher(testScheduler), tvs::send)

    @Test
    fun aChangeReachesEveryConnectedTv() =
        runTest {
            val sync = sync()

            sync.change(hidden)

            assertEquals(mapOf(LIVING_ROOM to hidden, DEN to hidden), tvs.got)
            assertTrue(sync.state.value.upToDate(LIVING_ROOM))
            assertTrue(sync.state.value.upToDate(DEN))
            assertEquals(hidden, store.saved.settings)
        }

    @Test
    fun aTvOutOfReachMissesTheUpdateAndGetsItNextTime() =
        runTest {
            val sync = sync()
            tvs.outOfReach += DEN

            sync.change(hidden)

            assertTrue(sync.state.value.upToDate(LIVING_ROOM))
            assertFalse(sync.state.value.upToDate(DEN))
            assertFalse(store.saved.upToDate(DEN))

            tvs.outOfReach.clear()
            tvs.sends.clear()
            sync.catchUp()

            assertEquals(listOf(DEN), tvs.sends)
            assertEquals(hidden, tvs.got[DEN])
            assertTrue(sync.state.value.upToDate(DEN))
        }

    @Test
    fun aTvThatKeptNothingStaysBehind() =
        runTest {
            val sync = sync()
            tvs.refusing += DEN

            sync.change(hidden)

            assertFalse(sync.state.value.upToDate(DEN))
        }

    @Test
    fun whetherEachTvIsUpToDateOutlivesTheApp() =
        runTest {
            tvs.outOfReach += DEN
            sync().change(hidden)

            val later = sync()

            assertEquals(hidden, later.state.value.settings)
            assertTrue(later.state.value.upToDate(LIVING_ROOM))
            assertFalse(later.state.value.upToDate(DEN))
        }

    // #778: a TV on an older version says it kept settings it doesn't know, and can only use them once it's updated.
    @Test
    fun aTvThatSeemsUpToDateGetsTheSettingsOnceMoreEachTimeTheAppRuns() =
        runTest {
            sync().change(hidden)
            tvs.sends.clear()

            val later = sync()
            later.catchUp()
            later.catchUp()

            assertEquals(listOf(LIVING_ROOM, DEN), tvs.sends)
        }

    @Test
    fun aTvThatSeemsUpToDateStaysSoWhileItIsOutOfReach() =
        runTest {
            sync().change(hidden)
            tvs.outOfReach += DEN

            val later = sync()
            later.catchUp()

            assertTrue(later.state.value.upToDate(DEN))
        }

    @Test
    fun aChangeWhileATvIsStillTakingTheLastOneEndsWithTheNewest() =
        runTest {
            store.saved = PhoneDiscordSettings(tvs = mapOf(LIVING_ROOM to null))
            val slow = CompletableDeferred<Unit>()
            tvs.gate = slow
            val sync = sync()

            launch { sync.change(hidden) }
            runCurrent()
            launch { sync.change(noProgress) }
            runCurrent()
            slow.complete(Unit)
            runCurrent()

            assertEquals(noProgress, tvs.got[LIVING_ROOM])
            assertTrue(sync.state.value.upToDate(LIVING_ROOM))
            assertEquals(noProgress, sync.state.value.settings)
        }

    @Test
    fun aNewlyConnectedTvIsBehindUntilItGetsTheSettings() =
        runTest {
            val sync = sync()
            sync.change(hidden)

            sync.addTv(BEDROOM)

            assertFalse(sync.state.value.upToDate(BEDROOM))
            sync.catchUp()
            assertEquals(hidden, tvs.got[BEDROOM])
            assertTrue(sync.state.value.upToDate(BEDROOM))
        }

    @Test
    fun connectingATvAgainKeepsWhatItHas() =
        runTest {
            val sync = sync()
            sync.change(hidden)

            sync.addTv(DEN)

            assertTrue(sync.state.value.upToDate(DEN))
        }

    @Test
    fun aDisconnectedTvIsForgottenAndNotSentTo() =
        runTest {
            val sync = sync()

            sync.removeTv(DEN)
            sync.change(hidden)

            assertEquals(setOf(LIVING_ROOM), tvs.got.keys)
            assertEquals(setOf(LIVING_ROOM), store.saved.tvs.keys)
            assertFalse(sync.state.value.upToDate(DEN))
        }

    @Test
    fun aTvDisconnectedWhileItIsSentToStaysForgotten() =
        runTest {
            store.saved = PhoneDiscordSettings(tvs = mapOf(DEN to null))
            val slow = CompletableDeferred<Unit>()
            tvs.gate = slow
            val sync = sync()

            launch { sync.change(hidden) }
            runCurrent()
            sync.removeTv(DEN)
            slow.complete(Unit)
            runCurrent()

            assertEquals(emptySet(), store.saved.tvs.keys)
        }

    private companion object {
        const val LIVING_ROOM = "tv-living-room"
        const val DEN = "tv-den"
        const val BEDROOM = "tv-bedroom"
    }
}
