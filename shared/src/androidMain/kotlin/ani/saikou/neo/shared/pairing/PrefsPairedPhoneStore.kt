package ani.saikou.neo.shared.pairing

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Keeps the TV's paired phones in the app's private storage (ADR 0044). Names, dates and public keys only; nothing
 * secret. A phone whose saved key can't be read is dropped, so it has to pair again.
 */
public class PrefsPairedPhoneStore(
    context: Context,
) : PairedPhoneStore {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun readPhones(): List<PairedPhone> = synchronized(LOCK) { read() }

    override fun savePhones(phones: List<PairedPhone>): Unit = synchronized(LOCK) { write(phones) }

    // One lock for every instance: they all share the same file.
    override fun updatePhones(change: (List<PairedPhone>) -> List<PairedPhone>): Unit = synchronized(LOCK) { write(change(read())) }

    private fun read(): List<PairedPhone> {
        val saved = preferences.getString(PHONES, null) ?: return emptyList()
        return try {
            val array = JSONArray(saved)
            List(array.length()) { index ->
                val phone = array.getJSONObject(index)
                readKey(phone.getString("key"))?.let { key ->
                    PairedPhone(phone.getString("id"), phone.getString("name"), key, phone.getLong("pairedAt"))
                }
            }.filterNotNull()
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun write(phones: List<PairedPhone>) {
        val array = JSONArray()
        phones.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("key", encodeKey(it.key))
                    .put("pairedAt", it.pairedAtEpochSeconds),
            )
        }
        preferences.edit().putString(PHONES, array.toString()).commit()
    }

    internal companion object {
        const val FILE = "paired_phones"
        private const val PHONES = "phones"
        private val LOCK = Any()
    }
}
