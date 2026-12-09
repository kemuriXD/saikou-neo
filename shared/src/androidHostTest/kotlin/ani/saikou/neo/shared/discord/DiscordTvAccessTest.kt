package ani.saikou.neo.shared.discord

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscordTvAccessTest {
    private val profile = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")
    private val now = 1_000_000L
    private val scopes = setOf("identify", "sdk.social_layer_presence")
    private val store = MemoryDiscordStore()

    private fun grant(
        name: String,
        expiresIn: Long = 604_800,
    ) = DiscordGrant("$name-access", "$name-refresh", now + expiresIn, scopes)

    private val dropped = mutableListOf<String>()
    private val renewedWith = mutableListOf<String>()

    private fun access(renew: suspend (DiscordGrant) -> DiscordAuthResult<DiscordGrant>) =
        DiscordTvAccess(store, { client, old ->
            renewedWith += client
            renew(old)
        }, { _, it -> dropped += it.refreshToken }) { now }

    @Test
    fun aFreshGrantIsUsedWithoutRefreshing() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old"), CLIENT)
            var refreshes = 0

            val token =
                access {
                    refreshes++
                    DiscordAuthResult.Success(grant("new"))
                }.token()

            assertEquals(DiscordToken.Ready("old-access"), token)
            assertEquals(0, refreshes)
        }

    @Test
    fun aTvWithoutAGrantIsDisconnected() =
        runTest {
            assertEquals(DiscordToken.Disconnected, access { error("no refresh") }.token())
        }

    @Test
    fun aGrantCloseToExpiringIsRefreshedAndTheNewOneKept() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old", expiresIn = 60), CLIENT)

            val token = access { DiscordAuthResult.Success(grant("new")) }.token()

            assertEquals(DiscordToken.Ready("new-access"), token)
            assertEquals("new-refresh", store.account?.grant?.refreshToken)
            assertEquals(profile, store.account?.profile)
            // The grant refreshes with the Discord app that issued it, and keeps it.
            assertEquals(listOf(CLIENT), renewedWith)
            assertEquals(CLIENT, store.account?.clientId)
        }

    @Test
    fun aRefusedTokenIsRefreshedOnlyOnceWhenTwoCallersAsk() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old"), CLIENT)
            var refreshes = 0
            val access =
                access {
                    refreshes++
                    DiscordAuthResult.Success(grant("new$refreshes"))
                }

            val first = access.token(refused = "old-access")
            val second = access.token(refused = "old-access")

            assertEquals(DiscordToken.Ready("new1-access"), first)
            assertEquals(DiscordToken.Ready("new1-access"), second)
            assertEquals(1, refreshes)
        }

    @Test
    fun refreshesTakeTurns() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old"), CLIENT)
            val gate = CompletableDeferred<Unit>()
            var running = 0
            var most = 0
            val access =
                access {
                    running++
                    most = maxOf(most, running)
                    gate.await()
                    running--
                    DiscordAuthResult.Success(grant("new"))
                }

            val first = async { access.token(refused = "old-access") }
            val second = async { access.token(refused = "old-access") }
            gate.complete(Unit)

            assertEquals(DiscordToken.Ready("new-access"), first.await())
            assertEquals(DiscordToken.Ready("new-access"), second.await())
            assertEquals(1, most)
        }

    @Test
    fun refreshesTakeTurnsAcrossTheStatusAndSettings() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old", expiresIn = 60), CLIENT)
            val gate = CompletableDeferred<Unit>()
            // The status's refresh is on its way when Settings asks too. Discord has retired the old refresh token by then.
            val status =
                access {
                    gate.await()
                    DiscordAuthResult.Success(grant("new"))
                }
            val settings = access { DiscordAuthResult.Failure(DiscordAuthError.InvalidGrant) }

            val first = async { status.token() }
            yield()
            val second = async { settings.token() }
            yield()
            gate.complete(Unit)

            assertEquals(DiscordToken.Ready("new-access"), first.await())
            assertEquals(DiscordToken.Ready("new-access"), second.await())
            assertFalse(store.endedByDiscord)
        }

    @Test
    fun aRefreshThatLosesARaceKeepsTheGrantAPhoneSentMeanwhile() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old", expiresIn = 60), CLIENT)

            // A phone sends a new grant while the old one refreshes, and Discord then refuses the old refresh token.
            val token =
                access {
                    store.account = DiscordTvAccount(profile, grant("phone"), CLIENT)
                    DiscordAuthResult.Failure(DiscordAuthError.InvalidGrant)
                }.token()

            assertEquals(DiscordToken.Ready("phone-access"), token)
            assertEquals("phone-refresh", store.account?.grant?.refreshToken)
            assertFalse(store.discordEndedIt())
        }

    @Test
    fun aSuccessfulRefreshAfterDisconnectDoesntBringTheGrantBack() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old", expiresIn = 60), CLIENT)

            val token =
                access {
                    store.account = null
                    DiscordAuthResult.Success(grant("new"))
                }.token()

            assertEquals(DiscordToken.Disconnected, token)
            assertNull(store.account)
            // Nobody keeps the grant the refresh brought, so it's revoked rather than left live with Discord.
            assertEquals(listOf("new-refresh"), dropped)
        }

    @Test
    fun aRefreshDiscordRefusesForGoodDisconnects() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old"), CLIENT)

            val token = access { DiscordAuthResult.Failure(DiscordAuthError.InvalidGrant) }.token(refused = "old-access")

            assertEquals(DiscordToken.Disconnected, token)
            assertNull(store.account)
            // Settings says Discord ended it, rather than just not connected.
            assertTrue(store.discordEndedIt())
        }

    @Test
    fun aRefreshThatsCancelledStillKeepsTheGrantDiscordIssued() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old", expiresIn = 60), CLIENT)
            val gate = CompletableDeferred<Unit>()
            val access =
                access {
                    gate.await()
                    DiscordAuthResult.Success(grant("new"))
                }

            // Settings closes or Disconnect cancels the check while Discord is already swapping the refresh token.
            val asking = launch { access.token() }
            testScheduler.runCurrent()
            asking.cancel()
            gate.complete(Unit)
            asking.join()

            // Discord retired the old refresh token, so the new grant must be kept, not lost.
            assertEquals("new-refresh", store.account?.grant?.refreshToken)
        }

    @Test
    fun aRefreshThatFailsAnotherWayKeepsTheGrant() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old", expiresIn = 60), CLIENT)
            val access = access { DiscordAuthResult.Failure(DiscordAuthError.Network("SocketTimeoutException")) }

            // Early, the old token still works. Once refused, there's nothing to use until a refresh goes through.
            assertEquals(DiscordToken.Ready("old-access"), access.token())
            assertEquals(DiscordToken.Unavailable, access.token(refused = "old-access"))
            assertEquals("old-refresh", store.account?.grant?.refreshToken)
        }
}

internal class MemoryDiscordStore : DiscordAccountStore {
    var account: DiscordTvAccount? = null
    var saves = true
    var endedByDiscord = false

    override fun readDiscordAccount(): DiscordTvAccount? = account

    override fun saveDiscordAccount(account: DiscordTvAccount): Boolean {
        if (saves) {
            this.account = account
            endedByDiscord = false
        }
        return saves
    }

    override fun clearDiscordAccount() {
        account = null
        endedByDiscord = false
    }

    override fun discordEndedIt(): Boolean = endedByDiscord

    override fun markDiscordEndedIt() {
        endedByDiscord = true
    }
}

private const val CLIENT = "1572921668064510022"
