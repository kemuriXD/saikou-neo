package ani.saikou.neo.shared.sources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClearedTokenTest {
    @Test
    fun aCookieSetWhileTheChallengeIsRunningDoesNotCount() {
        // Cloudflare sets cf_clearance about a second in, long before its check is over.
        assertNull(clearedToken("cf_clearance=early", onChallengePage = true))
    }

    @Test
    fun theCookieCountsOnceThePageHasLeftTheChallenge() {
        assertEquals("real", clearedToken("a=b; cf_clearance=real; c=d", onChallengePage = false))
    }

    @Test
    fun aPageWithoutTheCookieHasNoClearance() {
        assertNull(clearedToken("a=b", onChallengePage = false))
        assertNull(clearedToken(null, onChallengePage = false))
        assertNull(clearedToken("cf_clearance=", onChallengePage = false))
    }

    @Test
    fun aDocumentStillLoadingCountsAsTheChallengePage() {
        // Just after a reload starts, the new document has run no script, so the challenge marker isn't there yet.
        assertTrue("document.readyState === 'loading'" in ON_CHALLENGE_PAGE)
        assertTrue("window._cf_chl_opt" in ON_CHALLENGE_PAGE)
    }

    @Test
    fun aClearanceSeenDuringAReloadIsNotKept() {
        // The script answers true for a loading document, and the answer true means still on the challenge.
        assertNull(clearedToken("cf_clearance=refused", onChallengePage = challengeAnswerMeansChallenge("true")))
        assertNull(clearedToken("cf_clearance=refused", onChallengePage = challengeAnswerMeansChallenge(null)))
        assertEquals("ok", clearedToken("cf_clearance=ok", onChallengePage = challengeAnswerMeansChallenge("false")))
    }
}
