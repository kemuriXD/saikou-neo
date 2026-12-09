package ani.saikou.neo.shared.pairing

import android.content.Context
import ani.saikou.neo.shared.discord.status.DiscordSettingsSync
import ani.saikou.neo.shared.discord.status.DiscordStatusSettings
import ani.saikou.neo.shared.discord.status.PrefsPhoneDiscordSettingsStore
import ani.saikou.neo.shared.discord.status.TvDiscordSettingsStore
import ani.saikou.neo.shared.discord.status.readSettingsJson
import ani.saikou.neo.shared.discord.status.settingsJson
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "Pairing"

/**
 * The Discord status settings a phone sends a TV over the link from ADR 0044 (ADR 0045). The phone sends
 * `{"v":1,"type":"discord-settings","settings":{"title":true,"cover":false,...}}` and the TV answers
 * `{"v":1,"type":"discord-settings-result","result":"saved"|"refused"}`. Every setting is true or false. One the TV
 * doesn't know is ignored and one that's missing keeps its default, so either side can gain a setting first. Anything
 * else is refused whole.
 */
internal object DiscordSettingsMessages {
    private const val SETTINGS = "discord-settings"
    private const val RESULT = "discord-settings-result"
    private const val SAVED = "saved"
    private const val REFUSED = "refused"
    private const val MAX_MESSAGE = 4_096

    fun settings(settings: DiscordStatusSettings): ByteArray =
        PairingMessages
            .message(SETTINGS)
            .put("settings", settingsJson(settings))
            .toString()
            .encodeToByteArray()

    /** Whether [bytes] is a settings message, usable or not. */
    fun isSettings(bytes: ByteArray): Boolean = read(bytes, SETTINGS) != null

    /** The settings in [bytes], or null if it's not a usable settings message. */
    fun readSettings(bytes: ByteArray): DiscordStatusSettings? =
        read(bytes, SETTINGS)?.let { readSettingsJson(it.optJSONObject("settings")) }

    fun result(saved: Boolean): ByteArray =
        PairingMessages
            .message(RESULT)
            .put("result", if (saved) SAVED else REFUSED)
            .toString()
            .encodeToByteArray()

    /** Whether the TV kept the settings, or null if [bytes] isn't its answer. */
    fun readResult(bytes: ByteArray): Boolean? =
        when (read(bytes, RESULT)?.optString("result")) {
            SAVED -> true
            REFUSED -> false
            else -> null
        }

    private fun read(
        bytes: ByteArray,
        type: String,
    ) = if (bytes.size > MAX_MESSAGE) null else PairingMessages.read(bytes, type)
}

/** The TV's side, once a phone sent [request], status settings: keeps them in [store] when usable, and says whether it did. */
internal fun serveDiscordSettings(
    channel: PairingChannel,
    request: ByteArray,
    store: TvDiscordSettingsStore,
) {
    val saved = DiscordSettingsMessages.readSettings(request)?.let(store::save) == true
    AppLog.i(TAG, "A paired phone sent Discord status settings: ${if (saved) "saved" else "refused"}")
    channel.send(DiscordSettingsMessages.result(saved))
}

/**
 * The phone's side, on a [channel] from [reconnectToTv]: sends [settings] and says whether the TV kept them. Throws
 * [PairingException] if the TV doesn't answer. Closes [channel].
 */
internal suspend fun sendDiscordSettings(
    channel: PairingChannel,
    settings: DiscordStatusSettings,
    io: CoroutineDispatcher = Dispatchers.IO,
): Boolean =
    withContext(io) {
        channel.use {
            it.send(DiscordSettingsMessages.settings(settings))
            DiscordSettingsMessages.readResult(it.receive(ANSWER_MILLIS)) ?: throw PairingException("Unexpected answer from the TV")
        }
    }

/**
 * Sends the status settings to [tv], one of Your TVs, and says whether it kept them. Throws [TvForgotPhoneException] if
 * the TV removed this phone, and [PairingException] if it can't be reached or doesn't answer.
 */
public suspend fun sendDiscordSettingsToTv(
    context: Context,
    tv: PairedTv,
    settings: DiscordStatusSettings,
): Boolean = TvTurns.take(tv.id) { sendDiscordSettings(reachTv(context, tv), settings) }

/**
 * The phone's status settings, sent over the link to each of Your TVs connected to Discord. Reads its store now, so keep
 * one for the app: each has its own idea of which TVs are up to date.
 */
public fun discordSettingsSync(
    context: Context,
    io: CoroutineDispatcher = Dispatchers.IO,
): DiscordSettingsSync {
    val app = context.applicationContext
    return DiscordSettingsSync(PrefsPhoneDiscordSettingsStore(app), io) { tvId, settings ->
        val tv =
            withContext(io) { PrefsPairedTvStore(app).readTvs() }.firstOrNull { it.id == tvId }
                ?: throw PairingException("Not one of Your TVs")
        sendDiscordSettingsToTv(app, tv, settings)
    }
}

private const val ANSWER_MILLIS = 3_000
