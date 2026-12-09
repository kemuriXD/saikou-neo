package ani.saikou.neo.shared.pairing

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Keeps Your TVs in the app's private storage. Names, dates and public keys only; nothing secret. */
public class PrefsPairedTvStore(
    context: Context,
) : PairedTvStore {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun readTvs(): List<PairedTv> {
        val saved = preferences.getString(TVS, null) ?: return emptyList()
        return try {
            val array = JSONArray(saved)
            List(array.length()) { index ->
                val tv = array.getJSONObject(index)
                // A TV paired before identity keys has none (ADR 0044).
                PairedTv(
                    tv.getString("id"),
                    tv.getString("name"),
                    tv.getLong("pairedAt"),
                    tv.optString("key").let(::readKey),
                    // Saved before the phone knew a TV could sign out (#602).
                    tv.optBoolean("signedIn", true),
                    tv.optBoolean("removedPhone", false),
                    tv.optBoolean("renamed", false),
                )
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    override fun saveTvs(tvs: List<PairedTv>) {
        val array = JSONArray()
        tvs.forEach { tv ->
            val json = JSONObject().put("id", tv.id).put("name", tv.name).put("pairedAt", tv.pairedAtEpochSeconds)
            tv.key?.let { json.put("key", encodeKey(it)) }
            if (!tv.signedIn) json.put("signedIn", false)
            if (tv.removedPhone) json.put("removedPhone", true)
            if (tv.renamed) json.put("renamed", true)
            array.put(json)
        }
        preferences.edit().putString(TVS, array.toString()).commit()
    }

    internal companion object {
        const val FILE = "paired_tvs"
        private const val TVS = "tvs"
    }
}
