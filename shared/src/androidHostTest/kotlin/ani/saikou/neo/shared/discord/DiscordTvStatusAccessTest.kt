package ani.saikou.neo.shared.discord

import ani.saikou.neo.shared.discord.status.DiscordActivity
import ani.saikou.neo.shared.discord.status.DiscordStatusApi
import ani.saikou.neo.shared.discord.status.DiscordStatusSettings
import ani.saikou.neo.shared.discord.status.HeadlessResult
import ani.saikou.neo.shared.discord.status.TvDiscordSettingsStore
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class DiscordTvStatusAccessTest {
    private val profile = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")
    private val now = 1_000_000L
    private val store = MemoryDiscordStore()
    private val renewed = mutableListOf<String>()
    private var renew: DiscordAuthResult<DiscordGrant> = DiscordAuthResult.Success(grant("new"))

    private fun grant(name: String) = DiscordGrant("$name-access", "$name-refresh", now + 604_800, setOf("identify"))

    private val access =
        DiscordTvStatusAccess(
            DiscordTvAccess(store, { _, old ->
                renewed += old.accessToken
                renew
            }, { _, _ -> }) { now },
            store,
        )

    @Test
    fun theSavedGrantsTokenAndAppAreUsed() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old"), PREVIEW)

            assertEquals("old-access", access.accessToken())
            assertEquals(PREVIEW, access.clientFor("old-access"))
        }

    @Test
    fun noGrantGivesNoToken() =
        runTest {
            assertNull(access.accessToken())
        }

    @Test
    fun aRefreshSaysWhichTokenWasRefused() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old"), PREVIEW)
            access.accessToken()

            assertEquals("new-access", access.refresh())
            assertEquals(listOf("old-access"), renewed)
        }

    @Test
    fun aTokenThatCantBeHadForNowIsAnError() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old"), PREVIEW)
            access.accessToken()
            renew = DiscordAuthResult.Failure(DiscordAuthError.Network("offline"))

            // An error is tried again in a minute, while no token waits for the next change.
            assertFailsWith<IOException> { access.refresh() }
        }

    @Test
    fun theStatusGoesOutAsTheAppThatIssuedTheGrant() =
        runTest {
            store.account = DiscordTvAccount(profile, grant("old"), PREVIEW)
            val used = mutableListOf<String>()
            val api =
                DiscordTvStatusApi(access) { app ->
                    used += app
                    object : DiscordStatusApi {
                        override suspend fun show(
                            accessToken: String,
                            activity: DiscordActivity,
                            session: String?,
                        ) = HeadlessResult.Done("s")

                        override suspend fun delete(
                            accessToken: String,
                            session: String,
                        ) = HeadlessResult.Done()
                    }
                }

            api.show(access.accessToken()!!, DiscordActivity("Saikou Neo"), null)

            assertEquals(listOf(PREVIEW), used)
        }

    @Test
    fun settingsAreReadOnceAndSavesKeptAtOnce() {
        var reads = 0
        val saved =
            object : TvDiscordSettingsStore {
                var settings = DiscordStatusSettings(cover = false)

                override fun read(): DiscordStatusSettings {
                    reads++
                    return settings
                }

                override fun save(settings: DiscordStatusSettings): Boolean {
                    this.settings = settings
                    return true
                }
            }
        val cached = CachedTvDiscordSettings(saved)

        assertEquals(DiscordStatusSettings(cover = false), cached.read())
        cached.save(DiscordStatusSettings(title = false))

        assertEquals(DiscordStatusSettings(title = false), cached.read())
        assertEquals(1, reads)
    }

    @Test
    fun aClearForADeletedGrantGoesOutAsTheAppThatIssuedIt() {
        access.remember("gone-access", PREVIEW)

        assertEquals(PREVIEW, access.clientFor("gone-access"))
        assertNull(access.clientFor("other-access"))
    }
}

private const val PREVIEW = "1579493834943897622"
