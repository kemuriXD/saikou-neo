package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.MalAccount
import ani.saikou.neo.shared.account.MalAccountStore
import ani.saikou.neo.shared.discord.status.DiscordStatusSettings
import ani.saikou.neo.shared.discord.status.TvDiscordSettingsStore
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Robolectric for org.json.
@RunWith(RobolectricTestRunner::class)
class DiscordSettingsLinkTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val tvIdentity = SoftwareSigner()
    private val phoneIdentity = SoftwareSigner()
    private val phones = ReportsLinkTest.MemoryPhones(listOf(PairedPhone(PHONE_ID, "Pixel 9", phoneIdentity.publicKey(), 100)))
    private val reports = ReportsForPhones(ReportsLinkTest.MemoryWaiting(), phones) { 1_000_000L }
    private val servers = mutableListOf<ServerSocket>()
    private val store = MemoryTvSettings()
    private val hidden = DiscordStatusSettings(title = false, cover = false)

    private class MemoryTvSettings : TvDiscordSettingsStore {
        var saved: DiscordStatusSettings? = null
        var writes = true

        override fun read() = saved ?: DiscordStatusSettings()

        override fun save(settings: DiscordStatusSettings): Boolean {
            if (writes) saved = settings
            return writes
        }
    }

    private object NoMal : MalAccountStore {
        override fun readMalAccount(): MalAccount? = null

        override fun saveMalAccount(account: MalAccount) = false

        override fun clearMalAccount() = Unit
    }

    @AfterTest
    fun closeServers() = servers.forEach(ServerSocket::close)

    private fun linked(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    private fun CoroutineScope.tv(): ReconnectListener {
        val server = ServerSocket(0, 50, loopback).also { servers += it }
        val listener = ReconnectListener(TV_ID, tvIdentity, phones, server)
        launch {
            try {
                listener.serve { servePhone(it, reports, { true }, { 1 }, NoMal, discordSettings = store) { 0L } }
            } catch (_: PairingException) {
                // Closed at the end of the test.
            }
        }
        return listener
    }

    private suspend fun phone(listener: ReconnectListener) =
        reconnectToTv(loopback.hostAddress!!, listener.port, TV_ID, tvIdentity.publicKey(), PHONE_ID, phoneIdentity, timeoutMillis = 2_000)

    @Test
    fun theTvKeepsTheSettingsThePhoneSends() =
        linked {
            val listener = tv()

            assertTrue(sendDiscordSettings(phone(listener), hidden))

            assertEquals(hidden, store.saved)
            listener.close()
        }

    @Test
    fun aTvThatCannotWriteThemSaysItKeptNothing() =
        linked {
            val listener = tv()
            store.writes = false

            assertFalse(sendDiscordSettings(phone(listener), hidden))

            listener.close()
        }

    @Test
    fun malformedSettingsAreRefusedWhole() =
        linked {
            val listener = tv()
            val good = JSONObject(DiscordSettingsMessages.settings(hidden).decodeToString())
            val malformed =
                listOf(
                    JSONObject(good.toString()).put("settings", JSONObject(good.getJSONObject("settings").toString()).put("title", "no")),
                    JSONObject(good.toString()).put("settings", JSONObject(good.getJSONObject("settings").toString()).put("cover", 0)),
                    JSONObject(good.toString()).put("settings", "title=false"),
                    JSONObject(good.toString()).apply { remove("settings") },
                )
            malformed.forEach { message ->
                val channel = phone(listener)
                val answer =
                    withContext(Dispatchers.IO) {
                        channel.use {
                            it.send(message.toString().encodeToByteArray())
                            DiscordSettingsMessages.readResult(it.receive(2_000))
                        }
                    }
                assertEquals(false, answer, message.toString())
            }
            assertNull(store.saved)
            listener.close()
        }

    @Test
    fun aSettingThisTvDoesNotKnowIsIgnored() {
        val message = JSONObject(DiscordSettingsMessages.settings(hidden).decodeToString())
        message.getJSONObject("settings").put("sparkles", false)

        assertEquals(hidden, DiscordSettingsMessages.readSettings(message.toString().encodeToByteArray()))
    }

    @Test
    fun theMessageIsItsOwnType() {
        val bytes = DiscordSettingsMessages.settings(hidden)

        assertTrue(DiscordSettingsMessages.isSettings(bytes))
        assertFalse(MalGrantMessages.isGrant(bytes))
        assertFalse(ReportMessages.isGetReports(bytes))
    }

    private companion object {
        const val TV_ID = "tv-1"
        const val PHONE_ID = "phone-1"
    }
}
