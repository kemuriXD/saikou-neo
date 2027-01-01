package ani.saikou.neo.shared.details

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RatingsTest {
    @Test
    fun theHeadlineIsTheMiddleOfThreeRatings() {
        assertEquals(86, Ratings(aniList = 84, mal = 89, imdb = 86).headline)
        // One site being far off doesn't decide it.
        assertEquals(84, Ratings(aniList = 84, mal = 86, imdb = 31).headline)
    }

    @Test
    fun withTwoItIsHalfwayBetweenRoundedUp() {
        assertEquals(73, Ratings(aniList = 74, mal = 72).headline)
        assertEquals(79, Ratings(aniList = null, mal = 77, imdb = 80).headline)
    }

    @Test
    fun oneRatingLeadsOnItsOwn() {
        assertEquals(79, Ratings(aniList = 79).headline)
        assertEquals(80, Ratings(aniList = null, imdb = 80).headline)
    }

    @Test
    fun rottenTomatoesHasNoSay() {
        assertEquals(86, Ratings(aniList = 86, mal = 88, imdb = 86, rottenTomatoes = 99).headline)
        assertNull(Ratings(aniList = null, rottenTomatoes = 90).headline)
    }

    @Test
    fun withoutAnyRatingThereIsNoHeadline() {
        assertNull(Ratings(aniList = null).headline)
    }
}
