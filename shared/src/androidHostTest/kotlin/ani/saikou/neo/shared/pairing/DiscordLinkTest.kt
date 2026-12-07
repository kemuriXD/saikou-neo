package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.MalAccount
import ani.saikou.neo.shared.account.MalAccountStore
import ani.saikou.neo.shared.discord.DiscordAuthError
import ani.saikou.neo.shared.discord.DiscordAuthResult
import ani.saikou.neo.shared.discord.DiscordGrant
import ani.saikou.neo.shared.discord.DiscordProfile
import ani.saikou.neo.shared.discord.DiscordTvAccount
import ani.saikou.neo.shared.discord.MemoryDiscordStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Robolectric for org.json.
@RunWith(RobolectricTestRunner::class)
class DiscordLinkTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val tvIdentity = SoftwareSigner()
    private val phoneIdentity = SoftwareSigner()
    private val phones = ReportsLinkTest.MemoryPhones(listOf(PairedPhone(PHONE_ID, "Pixel 9", phoneIdentity.publicKey(), 100)))
    private val reports = ReportsForPhones(ReportsLinkTest.MemoryWaiting(), phones) { 1_000_000L }
    private val servers = mutableListOf<ServerSocket>()
    private val store = MemoryDiscordStore()
    private val events = mutableListOf<String>()

    // The two clocks differ: the TV counts the token's life from its own.
    private val phoneNow = 1_000L
    private val tvNow = 50_000L
    private val week = 604_800L
    private val scopes = setOf("identify", "openid", "sdk.social_layer_presence")
    private val grant = DiscordGrant("access.part", "refresh.part", phoneNow + week, scopes)
    private val profile = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")

    private var check: suspend (DiscordGrant) -> DiscordAuthResult<DiscordProfile> = {
        events += "check ${it.accessToken}"
        DiscordAuthResult.Success(profile)
    }
    private var revoke: suspend (DiscordGrant) -> DiscordAuthResult<Unit> = {
        events += "revoke ${it.refreshToken}"
        DiscordAuthResult.Success(Unit)
    }
    private val discord =
        DiscordOnTv(store, { check(it) }, { revoke(it) }, { events += "clear status" }) { tvNow }

    private object NoMal : MalAccountStore {
        override fun readMalAccount(): MalAccount? = null

        override fun saveMalAccount(account: MalAccount): Boolean = false

        override fun clearMalAccount() = Unit
    }

    @AfterTest
    fun closeServers() = servers.forEach(ServerSocket::close)

    private fun linked(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    private fun CoroutineScope.tv(
        onPhone: suspend (ReachedPhone) -> Unit = { servePhone(it, reports, { true }, { 1 }, NoMal, discord) { tvNow } },
    ): ReconnectListener {
        val server = ServerSocket(0, 50, loopback).also { servers += it }
        val listener = ReconnectListener(TV_ID, tvIdentity, phones, server)
        launch {
            try {
                listener.serve(onPhone)
            } catch (_: PairingException) {
                // Closed at the end of the test.
            }
        }
        return listener
    }

    private suspend fun phone(listener: ReconnectListener) =
        reconnectToTv(loopback.hostAddress!!, listener.port, TV_ID, tvIdentity.publicKey(), PHONE_ID, phoneIdentity, timeoutMillis = 2_000)

    private suspend fun send(
        listener: ReconnectListener,
        message: JSONObject,
    ) = withContext(Dispatchers.IO) {
        phone(listener).use {
            it.send(message.toString().encodeToByteArray())
            DiscordLinkMessages.readGrantResult(it.receive(2_000))
        }
    }

    @Test
    fun theTvChecksTheGrantKeepsItAndSaysWhoItBelongsTo() =
        linked {
            val listener = tv()

            assertEquals(DiscordGrantResult.Saved(profile), sendDiscordGrant(phone(listener), grant) { phoneNow })

            assertEquals(listOf("check access.part"), events)
            assertEquals(profile, store.account?.profile)
            assertEquals("access.part", store.account?.grant?.accessToken)
            assertEquals("refresh.part", store.account?.grant?.refreshToken)
            assertEquals(tvNow + week, store.account?.grant?.expiresAtEpochSeconds)
            assertEquals(scopes, store.account?.grant?.scopes)
            listener.close()
        }

    @Test
    fun aNewGrantReplacesTheOneTheTvHad() =
        linked {
            store.account = DiscordTvAccount(profile, DiscordGrant("old", "old-refresh", tvNow + week, scopes))
            val listener = tv()

            assertEquals(DiscordGrantResult.Saved(profile), sendDiscordGrant(phone(listener), grant) { phoneNow })

            assertEquals("refresh.part", store.account?.grant?.refreshToken)
            listener.close()
        }

    @Test
    fun aGrantDiscordRefusesIsRefusedAndNothingIsKept() =
        linked {
            check = { DiscordAuthResult.Failure(DiscordAuthError.SignedOut) }
            val listener = tv()

            assertEquals(DiscordGrantResult.Refused, sendDiscordGrant(phone(listener), grant) { phoneNow })

            assertNull(store.account)
            listener.close()
        }

    @Test
    fun aTvThatCantReachDiscordOrCantSaveKeepsNothingAndSaysSo() =
        linked {
            check = { DiscordAuthResult.Failure(DiscordAuthError.Network("UnknownHostException")) }
            val listener = tv()

            assertEquals(DiscordGrantResult.Failed, sendDiscordGrant(phone(listener), grant) { phoneNow })
            check = { DiscordAuthResult.Success(profile) }
            store.saves = false
            assertEquals(DiscordGrantResult.Failed, sendDiscordGrant(phone(listener), grant) { phoneNow })

            assertNull(store.account)
            listener.close()
        }

    @Test
    fun aMalformedGrantIsRefusedWithoutAskingDiscord() =
        linked {
            val listener = tv()
            val good = JSONObject(DiscordLinkMessages.grant(grant, phoneNow).decodeToString())
            val malformed =
                listOf(
                    JSONObject(good.toString()).put("access", ""),
                    JSONObject(good.toString()).put("access", "has space"),
                    JSONObject(good.toString()).put("access", 5),
                    JSONObject(good.toString()).put("refresh", "x".repeat(5_000)),
                    JSONObject(good.toString()).put("refresh", "é"),
                    JSONObject(good.toString()).apply { remove("refresh") },
                    JSONObject(good.toString()).put("expiresIn", 0),
                    JSONObject(good.toString()).put("expiresIn", 400L * 86_400),
                    JSONObject(good.toString()).put("expiresIn", 1.5),
                    JSONObject(good.toString()).put("expiresIn", "soon"),
                    JSONObject(good.toString()).put("scopes", "identify openid"),
                    JSONObject(good.toString()).put("scopes", "identify sdk.social_layer_presence " + "x".repeat(600)),
                )

            malformed.forEach { message -> assertEquals(DiscordGrantResult.Refused, send(listener, message), message.toString()) }

            assertTrue(events.isEmpty())
            assertNull(store.account)
            listener.close()
        }

    @Test
    fun disconnectClearsTheStatusThenRevokesAndDeletesTheGrant() =
        linked {
            store.account = DiscordTvAccount(profile, DiscordGrant("old", "old-refresh", tvNow + week, scopes))
            val listener = tv()

            sendDiscordDisconnect(phone(listener))

            assertEquals(listOf("clear status", "revoke old-refresh"), events)
            assertNull(store.account)
            listener.close()
        }

    @Test
    fun disconnectDeletesTheGrantEvenWhenDiscordCantBeReached() =
        linked {
            store.account = DiscordTvAccount(profile, DiscordGrant("old", "old-refresh", tvNow + week, scopes))
            revoke = { DiscordAuthResult.Failure(DiscordAuthError.Network("UnknownHostException")) }
            val listener = tv()

            sendDiscordDisconnect(phone(listener))

            assertNull(store.account)
            listener.close()
        }

    @Test
    fun disconnectOnATvWithoutDiscordJustSaysDone() =
        linked {
            val listener = tv()

            sendDiscordDisconnect(phone(listener))

            assertEquals(listOf("clear status"), events)
            listener.close()
        }

    @Test
    fun aTvThatDropsTheConnectionFailsBothMessages() =
        linked {
            val listener = tv { it.channel.close() }

            assertFailsWith<PairingException> { sendDiscordGrant(phone(listener), grant) { phoneNow } }
            assertFailsWith<PairingException> { sendDiscordDisconnect(phone(listener)) }
            listener.close()
        }

    @Test
    fun aTvFromBeforeDiscordEndsTheConnectionAndTheSendFails() =
        linked {
            val listener = tv { servePhone(it, reports, { true }, { 1 }, NoMal) { tvNow } }

            assertFailsWith<PairingException> { sendDiscordGrant(phone(listener), grant) { phoneNow } }
            listener.close()
        }

    @Test
    fun aMalformedAnswerFromTheTvFailsTheSend() =
        linked {
            val badUser =
                JSONObject()
                    .put("id", "not-a-number")
                    .put("username", "k")
                    .put("displayName", "k")
                    .put("avatarUrl", "https://x")
            val answer = PairingMessages.message("discord-grant-result").put("result", "saved").put("user", badUser)
            val listener =
                tv {
                    it.channel.receive(2_000)
                    it.channel.send(answer.toString().encodeToByteArray())
                }

            assertFailsWith<PairingException> { sendDiscordGrant(phone(listener), grant) { phoneNow } }
            listener.close()
        }
}

private const val TV_ID = "tv-1"
private const val PHONE_ID = "phone-1"
