package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.MalAccount
import ani.saikou.neo.shared.account.MalAccountStore
import ani.saikou.neo.shared.account.MalProfile
import ani.saikou.neo.shared.account.MalToken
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

// Robolectric for org.json.
@RunWith(RobolectricTestRunner::class)
class MalGrantLinkTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val tvIdentity = SoftwareSigner()
    private val phoneIdentity = SoftwareSigner()
    private val phones = ReportsLinkTest.MemoryPhones(listOf(PairedPhone(PHONE_ID, "Pixel 9", phoneIdentity.publicKey(), 100)))
    private val reports = ReportsForPhones(ReportsLinkTest.MemoryWaiting(), phones) { 1_000_000L }
    private val servers = mutableListOf<ServerSocket>()
    private val store = MemoryMalStore()

    // The two clocks differ: the TV counts the token's life from its own.
    private val phoneNow = 1_000L
    private val tvNow = 50_000L
    private val month = 2_592_000L
    private val profile = MalProfile(3_000_000_000, "kemuri")
    private val token = MalToken("access.jwt-part", "refresh.jwt-part", phoneNow + month)

    private class MemoryMalStore : MalAccountStore {
        var account: MalAccount? = null

        override fun readMalAccount(): MalAccount? = account

        override fun saveMalAccount(account: MalAccount): Boolean {
            this.account = account
            return true
        }

        override fun clearMalAccount() {
            account = null
        }
    }

    @AfterTest
    fun closeServers() = servers.forEach(ServerSocket::close)

    private fun linked(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    private fun CoroutineScope.tv(
        aniListUser: Int? = ANILIST_USER,
        onPhone: suspend (ReachedPhone) -> Unit = { servePhone(it, reports, { aniListUser != null }, { aniListUser }, store) { tvNow } },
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

    @Test
    fun aSignedInTvKeepsTheSignInAndCountsItsLifeFromItsOwnClock() =
        linked {
            val listener = tv()

            assertEquals(MalGrantResult.SAVED, sendMalGrant(phone(listener), profile, token) { phoneNow })

            assertEquals(profile, store.account?.profile)
            assertEquals(ANILIST_USER, store.account?.aniListUserId)
            assertEquals("access.jwt-part", store.account?.token?.accessToken)
            assertEquals("refresh.jwt-part", store.account?.token?.refreshToken)
            assertEquals(tvNow + month, store.account?.token?.expiresAtEpochSeconds)
            listener.close()
        }

    @Test
    fun aTvNotSignedInToAniListRefusesIt() =
        linked {
            val listener = tv(aniListUser = null)

            assertEquals(MalGrantResult.SIGNED_OUT, sendMalGrant(phone(listener), profile, token) { phoneNow })

            assertNull(store.account)
            listener.close()
        }

    @Test
    fun aTvSignedOutWhileTheSignInArrivesKeepsNothing() =
        linked {
            // Signed in when the sign-in is read, then signed out (with MyAnimeList removed) before it's saved.
            var reads = 0
            val signingOut = { if (reads++ == 0) ANILIST_USER else null }
            val listener = tv(onPhone = { servePhone(it, reports, { true }, signingOut, store) { tvNow } })

            assertEquals(MalGrantResult.SIGNED_OUT, sendMalGrant(phone(listener), profile, token) { phoneNow })

            assertNull(store.account)
            listener.close()
        }

    @Test
    fun aMalformedSignInIsRefusedAndNothingIsKept() =
        linked {
            val listener = tv()
            val good = JSONObject(MalGrantMessages.grant(profile, token, phoneNow).decodeToString())
            val user = good.getJSONObject("user")
            val malformed =
                listOf(
                    JSONObject(good.toString()).put("access", ""),
                    JSONObject(good.toString()).put("access", "has space"),
                    JSONObject(good.toString()).put("refresh", "x".repeat(5_000)),
                    JSONObject(good.toString()).put("expiresIn", 0),
                    JSONObject(good.toString()).put("expiresIn", 400L * 86_400),
                    JSONObject(good.toString()).put("expiresIn", "soon"),
                    JSONObject(good.toString()).put("user", JSONObject(user.toString()).put("id", 0)),
                    JSONObject(good.toString()).put("user", JSONObject(user.toString()).put("id", 1.5)),
                    JSONObject(good.toString()).put("user", JSONObject(user.toString()).put("name", "")),
                    JSONObject(good.toString()).put("user", JSONObject(user.toString()).put("name", "a\nb")),
                    JSONObject(good.toString()).put("user", JSONObject(user.toString()).put("name", "a‮b")),
                    JSONObject(good.toString()).apply { remove("user") },
                )

            malformed.forEach { message ->
                val answer =
                    withContext(Dispatchers.IO) {
                        phone(listener).use {
                            it.send(message.toString().encodeToByteArray())
                            MalGrantMessages.readResult(it.receive(2_000))
                        }
                    }
                assertEquals(MalGrantResult.REFUSED, answer, message.toString())
            }
            assertNull(store.account)
            listener.close()
        }

    @Test
    fun aPhoneThatLeavesWithoutSendingChangesNothing() =
        linked {
            store.account = MalAccount(profile, token, ANILIST_USER)
            val listener = tv()

            withContext(Dispatchers.IO) { phone(listener).close() }

            assertEquals("refresh.jwt-part", store.account?.token?.refreshToken)
            assertEquals(MalGrantResult.SAVED, sendMalGrant(phone(listener), profile, token) { phoneNow })
            listener.close()
        }

    @Test
    fun aTvThatDropsTheConnectionFailsTheSend() =
        linked {
            val listener = tv { it.channel.close() }

            assertFailsWith<PairingException> { sendMalGrant(phone(listener), profile, token) { phoneNow } }
            listener.close()
        }
}

private const val TV_ID = "tv-1"
private const val PHONE_ID = "phone-1"
private const val ANILIST_USER = 5412345
