package ani.saikou.neo.shared.discord.status

import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class PrefsDiscordSettingsStoresTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val hidden = DiscordStatusSettings(title = false, cover = false)

    @Test
    fun nothingSavedShowsEverythingWithNoTvs() {
        assertEquals(PhoneDiscordSettings(), PrefsPhoneDiscordSettingsStore(context).read())
        assertEquals(DiscordStatusSettings(), PrefsTvDiscordSettingsStore(context).read())
    }

    @Test
    fun thePhonesSettingsAndWhatEachTvHasReadBack() {
        val saved = PhoneDiscordSettings(hidden, mapOf("tv-1" to hidden, "tv-2" to null, "tv-3" to DiscordStatusSettings()))
        PrefsPhoneDiscordSettingsStore(context).save(saved)

        assertEquals(saved, PrefsPhoneDiscordSettingsStore(context).read())
    }

    @Test
    fun theTvsSettingsReadBack() {
        PrefsTvDiscordSettingsStore(context).save(hidden)

        assertEquals(hidden, PrefsTvDiscordSettingsStore(context).read())
    }

    @Test
    fun theNameOptionReadsBack() {
        val named = DiscordStatusSettings(showAsName = true)
        PrefsTvDiscordSettingsStore(context).save(named)

        assertEquals(named, PrefsTvDiscordSettingsStore(context).read())
    }

    @Test
    fun tvSettingsSavedBeforeTheNameOptionKeepTheAppName() {
        context
            .getSharedPreferences("discord_status", Context.MODE_PRIVATE)
            .edit()
            .putString("tv", """{"title":true,"cover":true,"episode":true,"progress":true,"aniList":true}""")
            .commit()

        assertEquals(DiscordStatusSettings(), PrefsTvDiscordSettingsStore(context).read())
    }

    @Test
    fun tvSettingsThatCantBeReadHideTheShow() {
        context
            .getSharedPreferences("discord_status", Context.MODE_PRIVATE)
            .edit()
            .putString("tv", "{broken")
            .commit()

        // What was hidden stays hidden: nothing that names the show goes out.
        assertEquals(
            DiscordStatusSettings(title = false, cover = false, aniListButton = false),
            PrefsTvDiscordSettingsStore(context).read(),
        )
    }
}
