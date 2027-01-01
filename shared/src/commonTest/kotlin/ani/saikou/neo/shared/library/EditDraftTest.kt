package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.EntryDate
import ani.saikou.neo.shared.account.ListDate
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.account.MalChange
import ani.saikou.neo.shared.catalogue.AnimeTitle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditDraftTest {
    private val show =
        LibraryShow(
            id = 7,
            title = AnimeTitle(null, "Show", null),
            coverImageUrl = null,
            status = ListStatus.WATCHING,
            progress = 9,
            score = 8.0,
            episodes = 12,
            airing = false,
            nextEpisode = null,
            nextAiringAt = null,
            updatedAt = null,
        )
    private val draft = EditDraft(show, ScoreFormat.POINT_10)
    private val today = ListDate(2027, 1, 1)

    private class Recording(
        val refuse: String? = null,
    ) : EntryEdits {
        val calls = mutableListOf<String>()

        private fun call(
            name: String,
            vararg args: Any,
        ): Boolean {
            calls += "$name ${args.joinToString(" ")}"
            return name != refuse
        }

        override suspend fun changeStatus(
            animeId: Int,
            to: ListStatus,
            forUser: Int,
        ) = call("status", animeId, to, forUser)

        override suspend fun changeProgress(
            animeId: Int,
            to: Int,
            forUser: Int,
        ) = call("progress", animeId, to, forUser)

        override suspend fun changeScore(
            animeId: Int,
            score: Int,
            forUser: Int,
        ) = call("score", animeId, score, forUser)

        override suspend fun changeEntry(
            animeId: Int,
            changes: List<MalChange>,
            forUser: Int,
        ) = call("entry", animeId, changes, forUser)

        override suspend fun remove(
            animeId: Int,
            forUser: Int,
        ) = call("remove", animeId, forUser)
    }

    @Test
    fun `a new draft is the entry as it was`() {
        assertFalse(draft.changed)
    }

    @Test
    fun `score and progress step and stop at their ends`() {
        assertEquals(9.0, draft.scoreMoved(1).score)
        assertEquals(10.0, draft.scoreMoved(5).score)
        assertEquals(0.0, draft.scoreMoved(-20).score)
        assertEquals(10, draft.progressMoved(1).progress)
        assertEquals(12, draft.progressMoved(30).progress)
        assertEquals(0, draft.progressMoved(-30).progress)
    }

    @Test
    fun `progress has no top where the total isn't known`() {
        val open = draft.copy(show = show.copy(episodes = null))

        assertEquals(109, open.progressMoved(100).progress)
    }

    @Test
    fun `a sent draft keeps its picks with nothing left to send`() {
        val picked = draft.scoreMoved(1).progressMoved(1).copy(status = ListStatus.PAUSED)

        assertTrue(picked.changed)
        assertFalse(picked.sent(today).changed)
        assertEquals(listOf(ListStatus.PAUSED, 9.0, 10), picked.sent(today).run { listOf(status, score, progress) })
    }

    @Test
    fun `saving sends only what changed, status first and score last`() =
        runTest {
            val edits = Recording()

            assertTrue(
                draft
                    .rewatchesMoved(2)
                    .scoreMoved(2)
                    .progressMoved(-3)
                    .copy(status = ListStatus.COMPLETED)
                    .save(edits, userId = 1),
            )

            // The score goes out of 100.
            val changes =
                listOf(MalChange.Status(ListStatus.COMPLETED), MalChange.MovedBack(6), MalChange.Scored(100), MalChange.Rewatched(2))
            assertEquals(listOf("entry 7 $changes 1"), edits.calls)
        }

    @Test
    fun `dates and private are sent, with a date taken off as none`() =
        runTest {
            val edits = Recording()
            val dated = draft.copy(show = show.copy(details = EntryDetails(started = EntryDate(2026, 1, 16))))
            val picked = dated.copy(details = EntryDetails(finished = EntryDate(2026, 3, null), private = true))

            assertTrue(picked.save(edits, userId = 1))

            val changes = listOf(MalChange.Started(null), MalChange.Finished(ListDate(2026, 3, 1)), MalChange.Private(true))
            assertEquals(listOf("entry 7 $changes 1"), edits.calls)
        }

    @Test
    fun `moving to Completed fills in what AniList will have`() {
        val sent = draft.copy(status = ListStatus.COMPLETED).sent(today)

        assertFalse(sent.changed)
        assertEquals(12, sent.progress)
        assertEquals(EntryDetails(EntryDate(2027, 1, 1), EntryDate(2027, 1, 1)), sent.details)
    }

    @Test
    fun `finishing a rewatch counts it and keeps the dates`() {
        val was = EntryDetails(EntryDate(2026, 1, 16), EntryDate(2026, 3, 9), rewatches = 1)
        val again = EditDraft(show.copy(status = ListStatus.REWATCHING, details = was), ScoreFormat.POINT_10)

        assertEquals(was.copy(rewatches = 2), again.copy(status = ListStatus.COMPLETED).sent(today).details)
        // One picked in the panel is what's saved.
        assertEquals(
            4,
            again
                .rewatchesMoved(3)
                .copy(status = ListStatus.COMPLETED)
                .sent(today)
                .details.rewatches,
        )
    }

    @Test
    fun `rewatches stop at none`() {
        assertEquals(0, draft.rewatchesMoved(-1).details.rewatches)
    }

    @Test
    fun `a date moves by day, month and year up to today`() {
        fun EntryDate?.to(
            part: DatePart,
            by: Int,
        ) = moved(part, by, today)

        assertEquals(EntryDate(2026, 2, 1), EntryDate(2026, 1, 31).to(DatePart.DAY, 1))
        assertEquals(EntryDate(2024, 2, 29), EntryDate(2024, 3, 1).to(DatePart.DAY, -1))
        assertEquals(EntryDate(2026, 2, 28), EntryDate(2026, 1, 31).to(DatePart.MONTH, 1))
        assertEquals(EntryDate(2025, 12, 5), EntryDate(2026, 1, 5).to(DatePart.MONTH, -1))
        assertEquals(EntryDate(2023, 2, 28), EntryDate(2024, 2, 29).to(DatePart.YEAR, -1))
        assertEquals(EntryDate(2027, 1, 1), EntryDate(2026, 12, 20).to(DatePart.MONTH, 1))
        assertEquals(EntryDate(2026, 2, 1), EntryDate(2026, null, null).to(DatePart.MONTH, 1))
        assertEquals(EntryDate(2027, 1, 1), null.to(DatePart.YEAR, -1))
    }

    @Test
    fun `saving nothing sends nothing`() =
        runTest {
            val edits = Recording()

            assertTrue(draft.save(edits, userId = 1))
            assertTrue(edits.calls.isEmpty())
        }

    @Test
    fun `an edit AniList refuses is not saved`() =
        runTest {
            val edits = Recording(refuse = "entry")

            assertFalse(draft.scoreMoved(1).progressMoved(1).save(edits, userId = 1))
            assertEquals(1, edits.calls.size)
        }
}
