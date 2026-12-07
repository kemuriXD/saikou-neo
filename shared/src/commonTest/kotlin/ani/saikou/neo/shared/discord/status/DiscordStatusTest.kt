package ani.saikou.neo.shared.discord.status

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DiscordStatusTest {
    private val a = DiscordActivity(name = "A")
    private val b = DiscordActivity(name = "B")
    private val c = DiscordActivity(name = "C")

    private data class Call(
        val what: String,
        val token: String,
        val session: String?,
        val at: Long,
    )

    /** Answers each call with the next scripted answer, or success when none is left. */
    private class FakeServer(
        private val now: () -> Long,
    ) : DiscordStatusApi {
        val calls = mutableListOf<Call>()
        val shows = ArrayDeque<suspend () -> HeadlessResult>()
        val deletes = ArrayDeque<suspend () -> HeadlessResult>()
        private var sessions = 0

        override suspend fun show(
            accessToken: String,
            activity: DiscordActivity,
            session: String?,
        ): HeadlessResult {
            calls += Call(activity.name, accessToken, session, now())
            // A resend keeps its session; a first show starts one.
            return shows.removeFirstOrNull()?.invoke() ?: HeadlessResult.Done(session ?: "session-${++sessions}")
        }

        override suspend fun delete(
            accessToken: String,
            session: String,
        ): HeadlessResult {
            calls += Call("delete", accessToken, session, now())
            return deletes.removeFirstOrNull()?.invoke() ?: HeadlessResult.Done()
        }
    }

    private class FakeAccess(
        var token: String? = "a1",
        var refreshed: String? = "a2",
    ) : DiscordAccess {
        var refreshes = 0
        var failOnce: Exception? = null

        override suspend fun accessToken(): String? {
            failOnce?.let {
                failOnce = null
                throw it
            }
            return token
        }

        override suspend fun refresh(): String? {
            refreshes++
            token = refreshed
            return refreshed
        }
    }

    private class FakeStore(
        var saved: String? = null,
    ) : DiscordSessionStore {
        override fun read() = saved

        override fun write(session: String?) {
            saved = session
        }
    }

    private class Setup(
        scope: TestScope,
        saved: String? = null,
    ) {
        val server = FakeServer { scope.testScheduler.currentTime }
        val access = FakeAccess()
        val store = FakeStore(saved)
        val status = DiscordStatus(server, access, store, scope.backgroundScope, StandardTestDispatcher(scope.testScheduler))
    }

    private fun TestScope.started(saved: String? = null) =
        Setup(this, saved).also {
            it.status.start()
            runCurrent()
        }

    @Test
    fun showPostsTheActivityAndKeepsTheSession() =
        runTest {
            val s = started()

            s.status.show(a)
            runCurrent()

            assertEquals(listOf(Call("A", "a1", null, 0)), s.server.calls)
            assertEquals("session-1", s.store.saved)
            assertEquals(DiscordStatusState.Showing, s.status.state.value)
        }

    @Test
    fun theSessionIsResentEveryNineMinutes() =
        runTest {
            val s = started()

            s.status.show(a)
            advanceTimeBy(18.minutes + 1.seconds)

            assertEquals(
                listOf(Call("A", "a1", null, 0), Call("A", "a1", "session-1", 540_000), Call("A", "a1", "session-1", 1_080_000)),
                s.server.calls,
            )
        }

    @Test
    fun clearDeletesTheSessionAndStopsResending() =
        runTest {
            val s = started()
            s.status.show(a)
            runCurrent()

            s.status.clear()
            advanceTimeBy(20.minutes)

            assertEquals(listOf(Call("A", "a1", null, 0), Call("delete", "a1", "session-1", 0)), s.server.calls)
            assertNull(s.store.saved)
            assertEquals(DiscordStatusState.Off, s.status.state.value)
        }

    @Test
    fun aQueuedOlderUpdateIsDropped() =
        runTest {
            val s = started()
            val answer = CompletableDeferred<HeadlessResult>()
            s.server.shows += { answer.await() }

            s.status.show(a)
            runCurrent()
            s.status.show(b)
            s.status.show(c)
            runCurrent()
            answer.complete(HeadlessResult.Done("session-1"))
            runCurrent()

            assertEquals(listOf("A", "C"), s.server.calls.map { it.what })
            assertEquals(
                "session-1",
                s.server.calls
                    .last()
                    .session,
            )
        }

    @Test
    fun clearGoesOutStraightAwayMidRequest() =
        runTest {
            val s = started()
            s.status.show(a)
            runCurrent()
            val answer = CompletableDeferred<HeadlessResult>()
            s.server.shows += { answer.await() }
            s.status.show(b)
            runCurrent()

            s.status.clear()
            runCurrent()
            val beforeTheAnswer = s.server.calls.toList()
            answer.complete(HeadlessResult.Done("session-2"))
            advanceTimeBy(20.minutes)

            assertEquals(Call("delete", "a1", "session-1", 0), beforeTheAnswer.last())
            // The session the late answer started is cleared too, and nothing is shown again.
            assertEquals(Call("delete", "a1", "session-2", 0), s.server.calls.last())
            assertEquals(4, s.server.calls.size)
            assertNull(s.store.saved)
            assertEquals(DiscordStatusState.Off, s.status.state.value)
        }

    @Test
    fun clearGoesOutStraightAwayMidRetryWait() =
        runTest {
            val s = started()
            s.status.show(a)
            runCurrent()
            s.server.shows += { HeadlessResult.Later(10_000) }
            s.status.show(b)
            advanceTimeBy(1_000)

            s.status.clear()
            advanceTimeBy(20.minutes)

            assertEquals(listOf("A", "B", "delete"), s.server.calls.map { it.what })
            assertEquals(Call("delete", "a1", "session-1", 1_000), s.server.calls.last())
        }

    @Test
    fun aLaterAnswerWaitsRetryAfterThenResends() =
        runTest {
            val s = started()
            s.server.shows += { HeadlessResult.Later(3_000) }

            s.status.show(a)
            advanceTimeBy(3_001)

            assertEquals(listOf(Call("A", "a1", null, 0), Call("A", "a1", null, 3_000)), s.server.calls)
            assertEquals(DiscordStatusState.Showing, s.status.state.value)
        }

    @Test
    fun aLaterAnswerDoesNotHoldBackANewerState() =
        runTest {
            val s = started()
            s.server.shows += { HeadlessResult.Later(10_000) }
            s.status.show(a)
            advanceTimeBy(1_000)

            s.status.show(b)
            advanceTimeBy(20_000)

            assertEquals(listOf(Call("A", "a1", null, 0), Call("B", "a1", null, 1_000)), s.server.calls)
        }

    @Test
    fun anUnauthorizedAnswerRefreshesOnceAndRetries() =
        runTest {
            val s = started()
            s.server.shows += { HeadlessResult.Unauthorized }

            s.status.show(a)
            runCurrent()

            assertEquals(listOf(Call("A", "a1", null, 0), Call("A", "a2", null, 0)), s.server.calls)
            assertEquals(1, s.access.refreshes)
            assertEquals(DiscordStatusState.Showing, s.status.state.value)
        }

    @Test
    fun anUnauthorizedAnswerARefreshCantFixReportsDisconnected() =
        runTest {
            val s = started()
            s.server.shows += { HeadlessResult.Unauthorized }
            s.server.shows += { HeadlessResult.Unauthorized }

            s.status.show(a)
            advanceTimeBy(20.minutes)

            assertEquals(2, s.server.calls.size)
            assertEquals(1, s.access.refreshes)
            assertEquals(DiscordStatusState.Disconnected, s.status.state.value)
        }

    @Test
    fun aRefreshThatFailsReportsDisconnected() =
        runTest {
            val s = started()
            s.access.refreshed = null
            s.server.shows += { HeadlessResult.Unauthorized }

            s.status.show(a)
            advanceTimeBy(20.minutes)

            assertEquals(1, s.server.calls.size)
            assertEquals(DiscordStatusState.Disconnected, s.status.state.value)
        }

    @Test
    fun noAccessTokenReportsDisconnectedWithoutCallingDiscord() =
        runTest {
            val s = started()
            s.access.token = null

            s.status.show(a)
            runCurrent()

            assertEquals(emptyList(), s.server.calls)
            assertEquals(DiscordStatusState.Disconnected, s.status.state.value)
        }

    @Test
    fun aFailedShowTriesAgainAfterAMinute() =
        runTest {
            val s = started()
            s.server.shows += { HeadlessResult.Failed }

            s.status.show(a)
            advanceTimeBy(1.minutes + 1.seconds)

            assertEquals(listOf(Call("A", "a1", null, 0), Call("A", "a1", null, 60_000)), s.server.calls)
        }

    @Test
    fun aSessionLeftByACrashIsClearedOnStart() =
        runTest {
            val s = started(saved = "old")

            assertEquals(listOf(Call("delete", "a1", "old", 0)), s.server.calls)
            assertNull(s.store.saved)
        }

    @Test
    fun aDeleteThatFailsKeepsTheSessionForTheNextStart() =
        runTest {
            val s = Setup(this, saved = "old")
            s.server.deletes += { HeadlessResult.Failed }

            s.status.start()
            runCurrent()

            assertEquals("old", s.store.saved)
        }

    @Test
    fun anUnauthorizedDeleteRefreshesOnceAndRetries() =
        runTest {
            val s = started()
            s.status.show(a)
            runCurrent()
            s.server.deletes += { HeadlessResult.Unauthorized }

            s.status.clear()
            runCurrent()

            assertEquals(listOf(Call("delete", "a1", "session-1", 0), Call("delete", "a2", "session-1", 0)), s.server.calls.drop(1))
            assertNull(s.store.saved)
        }

    @Test
    fun aSessionLeftByARefreshIsDeleted() =
        runTest {
            val s = started()
            s.status.show(a)
            runCurrent()
            s.server.shows += { HeadlessResult.Unauthorized }

            advanceTimeBy(9.minutes + 1.seconds)

            assertEquals(Call("delete", "a2", "session-1", 540_000), s.server.calls.single { it.what == "delete" })
            assertEquals("session-2", s.store.saved)
        }

    @Test
    fun aClearOvertakenByANewerShowKeepsTheSession() =
        runTest {
            val s = started()
            s.status.show(a)
            runCurrent()

            s.status.clear()
            s.status.show(b)
            runCurrent()

            assertEquals(listOf(Call("A", "a1", null, 0), Call("B", "a1", "session-1", 0)), s.server.calls)
            assertEquals(DiscordStatusState.Showing, s.status.state.value)
        }

    @Test
    fun anUnexpectedErrorDoesNotStopTheStatus() =
        runTest {
            val s = started()
            s.access.failOnce = IllegalStateException("broken")

            s.status.show(a)
            advanceTimeBy(1.minutes + 1.seconds)

            assertEquals(listOf(Call("A", "a1", null, 60_000)), s.server.calls)
        }

    @Test
    fun clearWithDeletesTheSessionWithAGrantAlreadyGone() =
        runTest {
            val s = started()
            s.status.show(a)
            runCurrent()
            // Disconnect deletes the grant first, then clears with its token.
            s.access.token = null

            s.status.clearWith("a1")
            advanceTimeBy(20.minutes)

            assertEquals(listOf(Call("A", "a1", null, 0), Call("delete", "a1", "session-1", 0)), s.server.calls)
            assertNull(s.store.saved)
            assertEquals(DiscordStatusState.Off, s.status.state.value)
        }

    @Test
    fun clearWithDeletesASessionLeftByAnEarlierRun() =
        runTest {
            val s = Setup(this, saved = "left")
            s.access.token = null

            s.status.clearWith("a1")
            runCurrent()

            assertEquals(listOf(Call("delete", "a1", "left", 0)), s.server.calls)
            assertNull(s.store.saved)
        }

    @Test
    fun clearWithDeletesASessionThatComesBackAfterIt() =
        runTest {
            val s = started()
            val answer = CompletableDeferred<HeadlessResult>()
            s.server.shows += { answer.await() }
            s.status.show(a)
            runCurrent()

            // Disconnect clears while the show is still on its way, then the grant is gone.
            s.access.token = null
            s.status.clearWith("a1")
            answer.complete(HeadlessResult.Done("late"))
            advanceTimeBy(20.minutes)

            assertEquals(listOf(Call("A", "a1", null, 0), Call("delete", "a1", "late", 0)), s.server.calls)
            assertNull(s.store.saved)
        }
}
