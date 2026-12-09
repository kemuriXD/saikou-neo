package ani.saikou.neo.shared.discord.status

import android.content.Context
import org.json.JSONException
import org.json.JSONObject

/** The phone's status settings and what each connected TV has, in the app's private storage. Nothing secret. */
public class PrefsPhoneDiscordSettingsStore(
    context: Context,
) : DiscordSettingsStore {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun read(): PhoneDiscordSettings {
        val saved = preferences.getString(PHONE, null) ?: return PhoneDiscordSettings()
        return try {
            val json = JSONObject(saved)
            val settings = readSettingsJson(json.optJSONObject(SETTINGS)) ?: DiscordStatusSettings()
            val tvs = json.optJSONObject(TVS) ?: JSONObject()
            // A TV whose settings don't read is behind, so it gets them again.
            PhoneDiscordSettings(settings, tvs.keys().asSequence().associateWith { readSettingsJson(tvs.optJSONObject(it)) })
        } catch (_: JSONException) {
            PhoneDiscordSettings()
        }
    }

    override fun save(settings: PhoneDiscordSettings) {
        val tvs = JSONObject()
        settings.tvs.forEach { (id, has) -> tvs.put(id, has?.let(::settingsJson) ?: JSONObject.NULL) }
        val json = JSONObject().put(SETTINGS, settingsJson(settings.settings)).put(TVS, tvs)
        preferences.edit().putString(PHONE, json.toString()).commit()
    }
}

/** The last status settings a phone sent this TV, in the app's private storage. */
public class PrefsTvDiscordSettingsStore(
    context: Context,
) : TvDiscordSettingsStore {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun read(): DiscordStatusSettings {
        val saved = preferences.getString(TV, null) ?: return DiscordStatusSettings()
        // Settings that can't be read may have hidden the show, so nothing that names it goes out.
        return try {
            readSettingsJson(JSONObject(saved))
        } catch (_: JSONException) {
            null
        } ?: DiscordStatusSettings(title = false, cover = false, aniListButton = false)
    }

    override fun save(settings: DiscordStatusSettings): Boolean =
        preferences.edit().putString(TV, settingsJson(settings).toString()).commit()
}

/** [settings] as a JSON object of named switches. */
internal fun settingsJson(settings: DiscordStatusSettings): JSONObject = JSONObject(settings.toMap())

/** Settings from [settingsJson], or null unless [json] is an object whose every value is true or false. */
internal fun readSettingsJson(json: JSONObject?): DiscordStatusSettings? {
    if (json == null || json.length() > MAX_SETTINGS) return null
    val map = json.keys().asSequence().associateWith { json.opt(it) as? Boolean ?: return null }
    return DiscordStatusSettings.fromMap(map)
}

// Far more than there are, so a newer phone's settings still fit.
private const val MAX_SETTINGS = 32
private const val FILE = "discord_status"
private const val PHONE = "phone"
private const val TV = "tv"
private const val SETTINGS = "settings"
private const val TVS = "tvs"
