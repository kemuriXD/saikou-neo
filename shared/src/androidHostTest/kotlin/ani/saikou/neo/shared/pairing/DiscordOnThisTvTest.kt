package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.discord.DiscordAuthError
import ani.saikou.neo.shared.discord.DiscordAuthResult
import ani.saikou.neo.shared.discord.DiscordGrant
import ani.saikou.neo.shared.discord.DiscordProfile
import ani.saikou.neo.shared.discord.DiscordTvAccess
import ani.saikou.neo.shared.discord.DiscordTvAccount
import ani.saikou.neo.shared.discord.MemoryDiscordStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscordOnThisTvTest {
    private val now = 1_000_000L
    private val week = 604_800L
    private val scopes = setOf("identify", "sdk.social_layer_presence")
    private val profile = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")
    private val store = MemoryDiscordStore()
    private val events = mutableListOf<String>()

    private var check: suspend (DiscordGrant) -> DiscordAuthResult<DiscordProfile> = {
        events += "check ${it.accessToken}"
        DiscordAuthResult.Success(profile)
    }
    private var renew: suspend (DiscordGrant) -> DiscordAuthResult<DiscordGrant> = {
        events += "refresh ${it.refreshToken}"
        DiscordAuthResult.Success(grant("new"))
    }

    private val discord =
        DiscordOnTv(
            store,
            { check(it) },
            { _, it ->
                events += "revoke ${it.refreshToken}"
                DiscordAuthResult.Success(Unit)
            },
            { _, it -> events += "clear status ${it.accessToken}" },
        ) { now }
    private val thisTv = DiscordOnThisTv(discord, DiscordTvAccess(store, { _, it -> renew(it) }, { _, _ -> }) { now })

    private fun grant(name: String) = DiscordGrant("$name-access", "$name-refresh", now + week, scopes)

    private fun connect() {
        store.account = DiscordTvAccount(profile, grant("old"), CLIENT)
    }

    @Test
    fun aTvWithAGrantShowsWhoItBelongsTo() =
        runTest {
            connect()

            assertEquals(TvDiscord.Connected(profile), thisTv.read())
            // Reading asks nobody.
            assertTrue(events.isEmpty())
        }

    @Test
    fun aTvWithoutAGrantIsNotConnected() =
        runTest {
            assertEquals(TvDiscord.NotConnected(endedByDiscord = false), thisTv.read())
        }

    @Test
    fun checkKeepsAGrantDiscordStillAccepts() =
        runTest {
            connect()

            assertEquals(TvDiscord.Connected(profile), thisTv.check())
            assertEquals(listOf("check old-access"), events)
        }

    @Test
    fun checkFindsAGrantDiscordEndedAndSaysSo() =
        runTest {
            connect()
            check = {
                events += "check ${it.accessToken}"
                DiscordAuthResult.Failure(DiscordAuthError.SignedOut)
            }
            renew = {
                events += "refresh ${it.refreshToken}"
                DiscordAuthResult.Failure(DiscordAuthError.InvalidGrant)
            }

            assertEquals(TvDiscord.NotConnected(endedByDiscord = true), thisTv.check())
            assertEquals(listOf("check old-access", "refresh old-refresh"), events)
            assertNull(store.account)
            // And it still says so the next time Settings opens.
            assertEquals(TvDiscord.NotConnected(endedByDiscord = true), thisTv.read())
        }

    @Test
    fun checkRefreshesAnAccessTokenDiscordRefusedAndStaysConnected() =
        runTest {
            connect()
            check = {
                events += "check ${it.accessToken}"
                if (it.accessToken ==
                    "old-access"
                ) {
                    DiscordAuthResult.Failure(DiscordAuthError.SignedOut)
                } else {
                    DiscordAuthResult.Success(profile)
                }
            }

            assertEquals(TvDiscord.Connected(profile), thisTv.check())
            assertEquals(listOf("check old-access", "refresh old-refresh"), events)
            assertEquals("new-refresh", store.account?.grant?.refreshToken)
        }

    @Test
    fun checkWithoutANetworkStaysConnected() =
        runTest {
            connect()
            check = { DiscordAuthResult.Failure(DiscordAuthError.Network("UnknownHostException")) }

            assertEquals(TvDiscord.Connected(profile, answered = false), thisTv.check())
            assertEquals("old-refresh", store.account?.grant?.refreshToken)
        }

    @Test
    fun checkWithoutAGrantAsksNobody() =
        runTest {
            assertEquals(TvDiscord.NotConnected(endedByDiscord = false), thisTv.check())
            assertTrue(events.isEmpty())
        }

    @Test
    fun disconnectDeletesTheGrantThenClearsTheStatusAndRevokesIt() =
        runTest {
            connect()

            thisTv.disconnect()

            assertNull(store.account)
            assertEquals(listOf("clear status old-access", "revoke old-refresh"), events)
            // The person disconnected it, so there's no warning about Discord.
            assertEquals(TvDiscord.NotConnected(endedByDiscord = false), thisTv.read())
        }

    @Test
    fun aDisconnectThatsCancelledStillRevokesTheGrant() =
        runTest {
            connect()
            val gate = CompletableDeferred<Unit>()
            val slowClear =
                DiscordOnThisTv(
                    DiscordOnTv(
                        store,
                        { check(it) },
                        { _, it ->
                            events += "revoke ${it.refreshToken}"
                            DiscordAuthResult.Success(Unit)
                        },
                        { _, _ -> gate.await() },
                    ) { now },
                    DiscordTvAccess(store, { _, it -> renew(it) }, { _, _ -> }) { now },
                )

            val disconnecting = launch { slowClear.disconnect() }
            testScheduler.runCurrent()
            disconnecting.cancel()
            gate.complete(Unit)
            disconnecting.join()

            // The grant left the TV, so Discord must end it too.
            assertNull(store.account)
            assertEquals(listOf("revoke old-refresh"), events)
        }

    @Test
    fun disconnectAfterDiscordEndedItClearsTheWarning() =
        runTest {
            store.markDiscordEndedIt()

            thisTv.disconnect()

            assertTrue(events.isEmpty())
            assertEquals(TvDiscord.NotConnected(endedByDiscord = false), thisTv.read())
        }

    private companion object {
        const val CLIENT = "1572921668064510022"
    }
}
