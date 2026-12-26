package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.MalAccountStore
import ani.saikou.neo.shared.account.connectedUser
import ani.saikou.neo.shared.discord.status.TvDiscordSettingsStore
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.report.REPORT_CODE
import ani.saikou.neo.shared.report.REPORT_SECRET
import ani.saikou.neo.shared.sources.SourcesOnTv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "Pairing"

/**
 * A report code and its secret the phone collected from a TV, and when the TV kept it, in epoch seconds by the TV's
 * clock.
 */
public data class CollectedReport(
    val code: String,
    val secret: String,
    val sentAtEpochSeconds: Long,
) {
    override fun toString(): String = "CollectedReport(code=$code, sentAt=$sentAtEpochSeconds)"
}

/**
 * What the phone got from one TV: the reports waiting there, whether the TV is signed in, and whether it has MyAnimeList.
 * [signedIn] is null when the TV's app is from before it said (#602), and [myAnimeList] likewise (#663).
 */
public data class CollectedFromTv(
    val reports: List<CollectedReport>,
    val signedIn: Boolean?,
    val myAnimeList: Boolean? = null,
)

/**
 * What the phone got from Your TVs: the reports, and by TV ID, whether each TV it reached is signed in (#602) and has
 * MyAnimeList (#663). [reached] has the ID of every TV it got through to, and [removedPhone] every TV that said it
 * removed this phone, which has to pair again (#428).
 */
public data class CollectedFromTvs(
    val reports: List<ReportFromTv>,
    val signedIn: Map<String, Boolean>,
    val myAnimeList: Map<String, Boolean> = emptyMap(),
    val outdated: Map<String, OutdatedSide> = emptyMap(),
    val reached: Set<String> = emptySet(),
    val removedPhone: Set<String> = emptySet(),
)

/**
 * Add details on my phone over the link from ADR 0044 (ADR 0063, ADR 0065). After the handshake the phone sends
 * `{"v":1,"type":"get-reports"}`, the TV answers
 * `{"v":1,"type":"reports","reports":[{"code":"SN-XXXXX","secret":"<43 chars>","sentAt":<s>}],"signedIn":true,
 * "myAnimeList":true}` with what waits for that phone, whether the TV is signed in (#602) and whether it mirrors to
 * MyAnimeList (#663), never who as, and once the phone has saved them it sends
 * `{"v":1,"type":"got-reports","codes":[...]}`. Each side reads only a
 * well-formed message of the type it expects. A code must have the shape of a report code and a secret that of a report
 * secret, or that report is left out.
 */
internal object ReportMessages {
    private const val MAX_REPORTS = 10
    private const val MAX_MESSAGE = 4_096

    fun getReports(): ByteArray = PairingMessages.message("get-reports").toString().encodeToByteArray()

    fun isGetReports(bytes: ByteArray): Boolean = read(bytes, "get-reports") != null

    fun reports(
        reports: List<WaitingReport>,
        signedIn: Boolean,
        myAnimeList: Boolean,
    ): ByteArray {
        val array = JSONArray()
        reports.takeLast(MAX_REPORTS).forEach {
            array.put(JSONObject().put("code", it.code).put("secret", it.secret).put("sentAt", it.sentAtEpochSeconds))
        }
        return PairingMessages
            .message("reports")
            .put("reports", array)
            .put("signedIn", signedIn)
            .put("myAnimeList", myAnimeList)
            .toString()
            .encodeToByteArray()
    }

    /** The reports in the TV's answer, leaving out any with a bad code or secret, or null if [bytes] isn't an answer. */
    fun readReports(bytes: ByteArray): List<CollectedReport>? =
        try {
            read(bytes, "reports")?.optJSONArray("reports")?.takeIf { it.length() <= MAX_REPORTS }?.let { array ->
                List(array.length()) { array.optJSONObject(it) }.mapNotNull { report ->
                    val code = report?.optString("code")?.takeIf(REPORT_CODE::matches)
                    val secret = report?.optString("secret")?.takeIf(REPORT_SECRET::matches)
                    val sentAt = report?.optLong("sentAt", -1)?.takeIf { it >= 0 }
                    if (code != null && secret != null && sentAt != null) CollectedReport(code, secret, sentAt) else null
                }
            }
        } catch (_: JSONException) {
            null
        }

    /** Whether the TV says it's signed in, or null if [bytes] isn't an answer or the TV didn't say. */
    fun readSignedIn(bytes: ByteArray): Boolean? = read(bytes, "reports")?.opt("signedIn") as? Boolean

    /** Whether the TV says it has MyAnimeList, or null if [bytes] isn't an answer or the TV didn't say. */
    fun readMyAnimeList(bytes: ByteArray): Boolean? = read(bytes, "reports")?.opt("myAnimeList") as? Boolean

    fun gotReports(codes: List<String>): ByteArray =
        PairingMessages
            .message("got-reports")
            .put("codes", JSONArray(codes.take(MAX_REPORTS)))
            .toString()
            .encodeToByteArray()

    /** The codes the phone says it saved, or null if [bytes] isn't that message. */
    fun readGotReports(bytes: ByteArray): List<String>? =
        try {
            read(bytes, "got-reports")?.optJSONArray("codes")?.takeIf { it.length() <= MAX_REPORTS }?.let { array ->
                List(array.length()) { array.optString(it) }.filter(REPORT_CODE::matches)
            }
        } catch (_: JSONException) {
            null
        }

    private fun read(
        bytes: ByteArray,
        type: String,
    ) = if (bytes.size > MAX_MESSAGE) null else PairingMessages.read(bytes, type)
}

/**
 * The TV's side, for one phone that got through the handshake. Its first message picks what it wants: the reports
 * waiting for it ([ReportMessages]), or to give this TV a MyAnimeList sign-in to keep in [malAccounts]
 * ([MalGrantMessages]), to connect or disconnect Discord with [discord] ([DiscordLinkMessages]), or to give it
 * Discord status settings to keep in [discordSettings] ([DiscordSettingsMessages]), or to ask what [sources] this TV has
 * and send it picks ([SourcesLinkMessages]). Anything else ends the connection, as does a message for something this TV
 * was given nothing for. [signedIn] says
 * whether the TV is signed in to AniList, without reading the account, and [aniListUser] reads who is.
 */
internal suspend fun servePhone(
    reached: ReachedPhone,
    reports: ReportsForPhones,
    signedIn: () -> Boolean,
    aniListUser: () -> Int?,
    malAccounts: MalAccountStore,
    discord: DiscordOnTv? = null,
    discordSettings: TvDiscordSettingsStore? = null,
    sources: SourcesOnTv? = null,
    now: () -> Long,
): Unit =
    withContext(Dispatchers.IO) {
        val request = reached.channel.receive(REQUEST_MILLIS)
        when {
            ReportMessages.isGetReports(request) -> {
                serveReports(reached, reports, signedIn) { malAccounts.connectedUser(aniListUser()) != null }
            }

            MalGrantMessages.isGrant(request) -> {
                serveMalGrant(reached.channel, request, aniListUser, malAccounts, now)
            }

            discord != null && DiscordLinkMessages.isGrant(request) -> {
                serveDiscordGrant(reached.channel, request, discord)
            }

            discord != null && DiscordLinkMessages.isDisconnect(request) -> {
                serveDiscordDisconnect(reached.channel, discord)
            }

            discordSettings != null && DiscordSettingsMessages.isSettings(request) -> {
                serveDiscordSettings(reached.channel, request, discordSettings)
            }

            sources != null && SourcesLinkMessages.isGetTvSources(request) -> {
                serveTvSources(reached.channel, sources)
            }

            sources != null && SourcesMessages.isPicked(request) -> {
                servePicked(reached, request, sources)
            }
        }
    }

/**
 * Answers a phone's request for reports with the codes waiting for it, whether [signedIn] and whether it has
 * [myAnimeList], and stops keeping those the phone says it saved.
 */
private fun serveReports(
    reached: ReachedPhone,
    reports: ReportsForPhones,
    signedIn: () -> Boolean,
    myAnimeList: () -> Boolean,
) {
    val channel = reached.channel
    val waiting = reports.waitingFor(reached.phone.id)
    channel.send(ReportMessages.reports(waiting, signedIn(), myAnimeList()))
    if (waiting.isEmpty()) return
    val got = ReportMessages.readGotReports(channel.receive(REQUEST_MILLIS)) ?: return
    val sent = waiting.map { it.code }.toSet()
    reports.collected(reached.phone.id, got.filter { it in sent })
    AppLog.i(TAG, "A paired phone collected ${got.size} report codes")
}

/**
 * The phone's side, on a [channel] from [reconnectToTv]: asks the TV what waits for this phone and whether it's signed
 * in, hands the reports to [save], then tells the TV what was saved. If [save] throws, the TV keeps the codes. Closes
 * [channel].
 */
internal suspend fun collectReports(
    channel: PairingChannel,
    save: (List<CollectedReport>) -> Unit,
): CollectedFromTv =
    withContext(Dispatchers.IO) {
        channel.use {
            it.send(ReportMessages.getReports())
            val answer = it.receive(REQUEST_MILLIS)
            val reports = ReportMessages.readReports(answer) ?: throw PairingException("Unexpected answer from the TV")
            if (reports.isNotEmpty()) {
                save(reports)
                try {
                    it.send(ReportMessages.gotReports(reports.map(CollectedReport::code)))
                } catch (_: PairingException) {
                    // Saved all the same. The TV sends them again next time, and the phone keeps each code once.
                }
            }
            CollectedFromTv(reports, ReportMessages.readSignedIn(answer), ReportMessages.readMyAnimeList(answer))
        }
    }

private const val REQUEST_MILLIS = 3_000
