package ani.saikou.neo.shared.discord.status

import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The phone's status settings, and what each TV connected to Discord last confirmed it has. */
public data class PhoneDiscordSettings(
    val settings: DiscordStatusSettings = DiscordStatusSettings(),
    /** Each connected TV by ID, with the settings it last kept, or null before it has kept any. */
    val tvs: Map<String, DiscordStatusSettings?> = emptyMap(),
) {
    /** Whether [tvId] is connected and has the latest settings. */
    public fun upToDate(tvId: String): Boolean = tvId in tvs && tvs[tvId] == settings
}

/** Keeps [PhoneDiscordSettings] on the phone. */
public interface DiscordSettingsStore {
    public fun read(): PhoneDiscordSettings

    public fun save(settings: PhoneDiscordSettings)
}

/** Keeps the last status settings a phone sent this TV. Everything is shown before any came. */
public interface TvDiscordSettingsStore {
    public fun read(): DiscordStatusSettings

    /** Keeps [settings], and says whether they were written. */
    public fun save(settings: DiscordStatusSettings): Boolean
}

/**
 * Sends the phone's status settings to every TV connected to Discord (ADR 0045), and knows which have the latest. A TV
 * out of reach stays behind until [catchUp] reaches it. Each TV gets one send at a time, always of the newest settings,
 * so a change made while a TV is still taking the last one follows straight after.
 *
 * A TV on an older version says it kept settings it doesn't know, so the first [catchUp] each time the app runs sends to
 * every TV, even one that has the latest. Once that TV is updated, it gets the rest (#778).
 *
 * [send] gives a TV, by ID, the settings, and says whether it kept them. It may throw when the TV can't be reached.
 * Reads [store] once, now.
 */
public class DiscordSettingsSync(
    private val store: DiscordSettingsStore,
    private val io: CoroutineDispatcher,
    private val send: suspend (tvId: String, settings: DiscordStatusSettings) -> Boolean,
) {
    private val lock = Mutex()

    // One per TV, made under [lock].
    private val sending = mutableMapOf<String, Mutex>()

    // The TVs that took the settings since the app started. Read and changed under [lock].
    private val sentThisRun = mutableSetOf<String>()
    private val mutableState = MutableStateFlow(store.read())

    public val state: StateFlow<PhoneDiscordSettings> = mutableState

    /** Keeps [settings] and sends them to every connected TV. */
    public suspend fun change(settings: DiscordStatusSettings) {
        update { it.copy(settings = settings) }
        catchUp()
    }

    /** Sends the latest settings to each connected TV that doesn't have them, or hasn't had any since the app started. */
    public suspend fun catchUp(): Unit =
        coroutineScope {
            state.value.tvs.keys
                .forEach { launch { sendTo(it) } }
        }

    /** A TV that just connected to Discord. It's behind until [catchUp] reaches it, unless it was connected already. */
    public suspend fun addTv(tvId: String): Unit = update { if (tvId in it.tvs) it else it.copy(tvs = it.tvs + (tvId to null)) }

    /** A TV disconnected from Discord. Nothing more goes to it. */
    public suspend fun removeTv(tvId: String): Unit = update { it.copy(tvs = it.tvs - tvId) }

    private suspend fun sendTo(tvId: String) {
        val tvLock = lock.withLock { sending.getOrPut(tvId) { Mutex() } }
        tvLock.withLock {
            val now = state.value
            val sentBefore = lock.withLock { tvId in sentThisRun }
            if (tvId !in now.tvs || (now.upToDate(tvId) && sentBefore)) return
            val settings = now.settings
            val kept =
                try {
                    send(tvId, settings)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Out of reach most often, or the Keystore failing. It gets them next time.
                    AppLog.i(TAG, "Couldn't send status settings to a TV")
                    false
                }
            if (!kept) return
            lock.withLock { sentThisRun += tvId }
            // Disconnected meanwhile: it stays forgotten.
            update { if (tvId in it.tvs) it.copy(tvs = it.tvs + (tvId to settings)) else it }
        }
    }

    private suspend fun update(change: (PhoneDiscordSettings) -> PhoneDiscordSettings) =
        lock.withLock {
            val next = change(mutableState.value)
            if (next != mutableState.value) {
                withContext(io) { store.save(next) }
                mutableState.value = next
            }
        }

    private companion object {
        const val TAG = "DiscordStatus"
    }
}
