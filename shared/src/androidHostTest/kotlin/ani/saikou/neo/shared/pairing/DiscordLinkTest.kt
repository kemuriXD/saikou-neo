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
import kotlinx.coroutines.delay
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
    private var revoke: suspend (String, DiscordGrant) -> DiscordAuthResult<Unit> = { client, it ->
        if (client != CLIENT) events += "revoke with $client"
        events += "revoke ${it.refreshToken}"
        DiscordAuthResult.Success(Unit)
    }
    private val discord =
        DiscordOnTv(store, { check(it) }, { client, it -> revoke(client, it) }, { client, it ->
            events +=
                "clear status ${it.accessToken} as $client"
        }) { tvNow }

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

            assertEquals(DiscordGrantResult.Saved(profile), sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow })

            assertEquals(listOf("check access.part"), events)
            assertEquals(profile, store.account?.profile)
            assertEquals("access.part", store.account?.grant?.accessToken)
            assertEquals("refresh.part", store.account?.grant?.refreshToken)
            assertEquals(tvNow + week, store.account?.grant?.expiresAtEpochSeconds)
            assertEquals(scopes, store.account?.grant?.scopes)
            assertEquals(CLIENT, store.account?.clientId)
            listener.close()
        }

    @Test
    fun aNewGrantReplacesTheOneTheTvHad() =
        linked {
            store.account = DiscordTvAccount(profile, DiscordGrant("old", "old-refresh", tvNow + week, scopes), CLIENT)
            val listener = tv()

            assertEquals(DiscordGrantResult.Saved(profile), sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow })

            assertEquals("refresh.part", store.account?.grant?.refreshToken)
            listener.close()
        }

    @Test
    fun aGrantForAnotherDiscordUserRevokesTheOneItReplaces() =
        linked {
            val other = DiscordProfile("1", "other", "Other", "https://cdn.discordapp.com/embed/avatars/1.png")
            store.account = DiscordTvAccount(other, DiscordGrant("old", "old-refresh", tvNow + week, scopes), CLIENT)
            val listener = tv()

            assertEquals(DiscordGrantResult.Saved(profile), sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow })

            assertEquals(listOf("check access.part", "revoke old-refresh"), events)
            listener.close()
        }

    @Test
    fun aDisconnectThatLandsWhileAGrantIsCheckedWins() =
        linked {
            val listener = tv()
            check = {
                // The person pressed Disconnect while the TV was still asking Discord about the grant.
                sendDiscordDisconnect(phone(listener))
                DiscordAuthResult.Success(profile)
            }

            // The phone's second connection replaces its first, so the grant's answer never comes. The TV keeps nothing.
            assertFailsWith<PairingException> { sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow } }
            withTimeout(5_000) { while (events.isEmpty()) delay(10) }

            assertNull(store.account)
            assertEquals(listOf("revoke refresh.part"), events)
            listener.close()
        }

    @Test
    fun theTvsAnswerKeepsADisplayNameWithJoinedEmoji() =
        linked {
            val family = profile.copy(displayName = "Kemuri \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67")
            check = { DiscordAuthResult.Success(family) }
            val listener = tv()

            assertEquals(DiscordGrantResult.Saved(family), sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow })
            listener.close()
        }

    @Test
    fun theTvTakesHiddenCharactersOutOfTheNamesItKeepsAndSends() =
        linked {
            check = { DiscordAuthResult.Success(profile.copy(displayName = "a\u202Eb\u0007", username = "kem\u2066uri")) }
            val listener = tv()

            val cleaned = profile.copy(displayName = "ab", username = "kemuri")
            assertEquals(DiscordGrantResult.Saved(cleaned), sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow })
            assertEquals(cleaned, store.account?.profile)
            listener.close()
        }

    @Test
    fun aDisplayNameThatFlipsTextDirectionFromTheTvFailsTheSend() =
        linked {
            val user =
                JSONObject()
                    .put("id", "1")
                    .put("username", "k")
                    .put("displayName", "a\u202Eb")
                    .put("avatarUrl", profile.avatarUrl)
            val answer = PairingMessages.message("discord-grant-result").put("result", "saved").put("user", user)
            val listener =
                tv {
                    it.channel.receive(2_000)
                    it.channel.send(answer.toString().encodeToByteArray())
                }

            assertFailsWith<PairingException> { sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow } }
            listener.close()
        }

    @Test
    fun aGrantDiscordRefusesIsRefusedAndNothingIsKept() =
        linked {
            check = { DiscordAuthResult.Failure(DiscordAuthError.SignedOut) }
            val listener = tv()

            assertEquals(DiscordGrantResult.Refused, sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow })

            assertNull(store.account)
            listener.close()
        }

    @Test
    fun aTvThatCantReachDiscordOrCantSaveKeepsNothingAndSaysSo() =
        linked {
            check = { DiscordAuthResult.Failure(DiscordAuthError.Network("UnknownHostException")) }
            val listener = tv()

            assertEquals(DiscordGrantResult.Failed, sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow })
            check = { DiscordAuthResult.Success(profile) }
            store.saves = false
            assertEquals(DiscordGrantResult.Failed, sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow })

            assertNull(store.account)
            listener.close()
        }

    @Test
    fun aMalformedGrantIsRefusedWithoutAskingDiscord() =
        linked {
            val listener = tv()
            val good = JSONObject(DiscordLinkMessages.grant(CLIENT, grant, phoneNow).decodeToString())
            val malformed =
                listOf(
                    JSONObject(good.toString()).put("access", ""),
                    JSONObject(good.toString()).put("access", "has space"),
                    JSONObject(good.toString()).put("access", 5),
                    JSONObject(good.toString()).put("refresh", "x".repeat(5_000)),
                    JSONObject(good.toString()).put("refresh", "\u00E9"),
                    JSONObject(good.toString()).apply { remove("refresh") },
                    JSONObject(good.toString()).put("expiresIn", 0),
                    JSONObject(good.toString()).put("expiresIn", 400L * 86_400),
                    JSONObject(good.toString()).put("expiresIn", 1.5),
                    JSONObject(good.toString()).put("expiresIn", "soon"),
                    JSONObject(good.toString()).put("scopes", "identify openid"),
                    JSONObject(good.toString()).put("client", ""),
                    JSONObject(good.toString()).put("client", "12a"),
                    JSONObject(good.toString()).put("client", "1".repeat(21)),
                    JSONObject(good.toString()).put("client", 1572921668064510022L),
                    JSONObject(good.toString()).apply { remove("client") },
                    JSONObject(good.toString()).put("scopes", "identify sdk.social_layer_presence " + "x".repeat(600)),
                )

            malformed.forEach { message -> assertEquals(DiscordGrantResult.Refused, send(listener, message), message.toString()) }

            assertTrue(events.isEmpty())
            assertNull(store.account)
            listener.close()
        }

    @Test
    fun disconnectDeletesTheGrantThenClearsTheStatusAndRevokesIt() =
        linked {
            store.account = DiscordTvAccount(profile, DiscordGrant("old", "old-refresh", tvNow + week, scopes), CLIENT)
            val listener = tv()

            sendDiscordDisconnect(phone(listener))

            assertEquals(listOf("clear status old as $CLIENT", "revoke old-refresh"), events)
            assertNull(store.account)
            listener.close()
        }

    @Test
    fun disconnectDeletesTheGrantEvenWhenDiscordCantBeReached() =
        linked {
            store.account = DiscordTvAccount(profile, DiscordGrant("old", "old-refresh", tvNow + week, scopes), CLIENT)
            revoke = { _, _ -> DiscordAuthResult.Failure(DiscordAuthError.Network("UnknownHostException")) }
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

            assertTrue(events.isEmpty())
            listener.close()
        }

    @Test
    fun aTvThatDropsTheConnectionFailsBothMessages() =
        linked {
            val listener = tv { it.channel.close() }

            assertFailsWith<PairingException> { sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow } }
            assertFailsWith<PairingException> { sendDiscordDisconnect(phone(listener)) }
            listener.close()
        }

    @Test
    fun aTvFromBeforeDiscordEndsTheConnectionAndTheSendFails() =
        linked {
            val listener = tv { servePhone(it, reports, { true }, { 1 }, NoMal) { tvNow } }

            assertFailsWith<PairingException> { sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow } }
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

            assertFailsWith<PairingException> { sendDiscordGrant(phone(listener), CLIENT, grant) { phoneNow } }
            listener.close()
        }
}

private const val TV_ID = "tv-1"
private const val PHONE_ID = "phone-1"
private const val CLIENT = "1572921668064510022"
