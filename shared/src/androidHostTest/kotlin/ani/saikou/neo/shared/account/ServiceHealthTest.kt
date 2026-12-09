package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class ServiceHealthTest {
    private var clock = 1_000L
    private val health = ServiceHealth { clock }

    @Test
    fun aServiceIsUpUntilSomethingFails() {
        assertEquals(ServiceState.Up, health.state(Service.ANILIST))
    }

    @Test
    fun noConnectionAndServerErrorsMeanDown() {
        for (error in listOf(AniListError.Network("x"), AniListError.Http(500), AniListError.Http(503), AniListError.Http(408))) {
            val fresh = ServiceHealth { clock }
            fresh.failed(Service.ANILIST, error)
            assertEquals(ServiceState.Down(since = 1_000), fresh.state(Service.ANILIST), "$error")
        }
    }

    @Test
    fun aRefusalOfTheChangeItselfMeansTheServiceIsUp() {
        health.failed(Service.ANILIST, AniListError.Http(400))
        health.failed(Service.ANILIST, AniListError.Http(404))
        health.failed(Service.ANILIST, AniListError.Unexpected("no anime"))

        assertEquals(ServiceState.Up, health.state(Service.ANILIST))
    }

    @Test
    fun anAnswerThatIsntTheServicesOwnMeansDown() {
        health.failed(Service.MYANIMELIST, AniListError.Unexpected("page"), notJson = true)

        assertTrue(health.state(Service.MYANIMELIST) is ServiceState.Down)
    }

    @Test
    fun rateLimitedUntilTheWaitIsOver() {
        health.failed(Service.ANILIST, AniListError.RateLimited(30.seconds))

        assertEquals(ServiceState.RateLimited(until = 31_000), health.state(Service.ANILIST))
        clock = 31_000
        assertEquals(ServiceState.Up, health.state(Service.ANILIST))
    }

    @Test
    fun aSuccessMeansUp() {
        health.failed(Service.ANILIST, AniListError.Network("x"))
        health.succeeded(Service.ANILIST)

        assertEquals(ServiceState.Up, health.state(Service.ANILIST))
    }

    @Test
    fun theFirstFailureKeepsTheTimeItWentDown() {
        health.failed(Service.ANILIST, AniListError.Network("x"))
        clock = 5_000
        health.failed(Service.ANILIST, AniListError.Http(502))

        assertEquals(ServiceState.Down(since = 1_000), health.state(Service.ANILIST))
    }

    @Test
    fun myAnimeListTreatsAForbiddenAndARedirectAsDown() {
        health.failed(Service.MYANIMELIST, AniListError.Http(403))
        assertTrue(health.state(Service.MYANIMELIST) is ServiceState.Down)

        health.succeeded(Service.MYANIMELIST)
        health.failed(Service.MYANIMELIST, AniListError.Http(302))
        assertTrue(health.state(Service.MYANIMELIST) is ServiceState.Down)
    }

    @Test
    fun aRefusedTokenIsNotASignOutWhileTheServiceIsDown() {
        health.failed(Service.ANILIST, AniListError.SignedOut)
        assertEquals(ServiceState.Up, health.state(Service.ANILIST))
        assertTrue(health.tokenRefusalMeansSignedOut(Service.ANILIST))

        health.failed(Service.ANILIST, AniListError.Http(503))
        health.failed(Service.ANILIST, AniListError.SignedOut)
        assertTrue(health.state(Service.ANILIST) is ServiceState.Down)
        assertFalse(health.tokenRefusalMeansSignedOut(Service.ANILIST))
    }

    @Test
    fun theServicesAreIndependent() {
        health.failed(Service.ANILIST, AniListError.Network("x"))

        assertEquals(ServiceState.Up, health.state(Service.MYANIMELIST))
    }

    @Test
    fun comingBackIsAnnouncedOncePerOutage() =
        runTest {
            val back = mutableListOf<Service>()
            health.onComeback { back += it }

            health.succeeded(Service.ANILIST)
            assertEquals(emptyList(), back)
            health.failed(Service.ANILIST, AniListError.Network("x"))
            health.failed(Service.ANILIST, AniListError.Network("x"))
            health.succeeded(Service.ANILIST)
            health.succeeded(Service.ANILIST)

            assertEquals(listOf(Service.ANILIST), back)
        }

    @Test
    fun comingBackFromARateLimitIsAnnouncedToo() {
        val back = mutableListOf<Service>()
        health.onComeback { back += it }
        health.failed(Service.ANILIST, AniListError.RateLimited(10.seconds))

        clock = 20_000
        health.succeeded(Service.ANILIST)

        assertEquals(listOf(Service.ANILIST), back)
    }
}
