package ani.saikou.neo.shared.pairing

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How a TV in Sign in can be found by its code (#381). While pairing is open the TV advertises itself on the local
 * network with DNS service discovery (mDNS):
 *
 * - service type [PAIRING_SERVICE_TYPE], with the service named by the code the TV shows, such as `K74Q9M`
 * - the port it listens on, and its address, as the service gives them
 * - TXT attributes `v=1`, `key` and `session`, written exactly as in the QR code ([PairingInvite])
 *
 * The phone browses for the typed code and reads the same fields a QR code carries, with the same checks: only
 * private and link-local IPv4 addresses. Anyone on the network could advertise a TV's code, so the check code both
 * screens show afterwards is what stops an impostor (ADR 0004).
 */
public const val PAIRING_SERVICE_TYPE: String = "_saikouneo._tcp"

/** How long the phone looks for a typed code, when no TV answers at all, before it says Couldn't reach the TV. */
public const val TV_LOOKUP_MILLIS: Long = 8_000

private val ADVERT_FIELDS = setOf("v", "key", "session")

/** The TXT attributes the TV advertises for this invite. Its address and port go in the service itself. */
public fun PairingInvite.advertAttributes(): Map<String, String> =
    mapOf(
        "v" to PairingInvite.VERSION,
        "key" to PairingInvite.base64.encode(publicKey),
        "session" to PairingInvite.base64.encode(sessionId),
    )

/** A service found on the network, before it's checked: its name, an address it gave, its port and TXT attributes. */
public data class AdvertisedTv(
    val name: String,
    val host: String,
    val port: Int,
    val attributes: Map<String, String>,
) {
    /** The TV to connect to, or null if this isn't a version 1 advert on the local network. */
    public fun toInvite(): PairingInvite? {
        if (attributes.keys != ADVERT_FIELDS || attributes["v"] != PairingInvite.VERSION) return null
        return PairingInvite.checked(host, port, attributes.getValue("key"), attributes.getValue("session"))
    }
}

/**
 * How long the phone waits for a typed code after it first sees another TV on the network, before it says no TV is
 * showing that code (#601).
 */
public const val WRONG_CODE_MILLIS: Long = 1_500

/** What service discovery turns up: a service's name as soon as it's seen, then each address it resolves to. */
public sealed interface TvSighting {
    public data class Named(
        val name: String,
    ) : TvSighting

    public data class Resolved(
        val advert: AdvertisedTv,
    ) : TvSighting
}

/** How the search for a typed code ended. */
public sealed interface CodeLookup {
    /** A TV is showing the code. */
    public data class Found(
        val invite: PairingInvite,
    ) : CodeLookup

    /** Other TVs answered, so the network works, but none is showing the code. */
    public data object WrongCode : CodeLookup

    /** No TV answered at all. */
    public data object NoTv : CodeLookup

    /** The TV showing the code speaks another pairing format, so the [outdated] side needs an update (#611). */
    public data class WrongFormat(
        val outdated: OutdatedSide,
    ) : CodeLookup
}

/**
 * Looks in [sightings] for the TV showing [code], and gives the first one whose advert passes
 * [AdvertisedTv.toInvite]. If its advert gives another pairing format than [format], it says which side to update.
 * If another TV showing a code turns up and none named [code] does within [wrongCodeMillis], the code is wrong. An open
 * TV that isn't showing a code answers with its ID, which a TV showing the code may send well before the code, so
 * when only those answer the code is wrong once [timeoutMillis] is up (#747). If nothing answers within
 * [timeoutMillis], or the TV named [code] never resolves, there's no TV to reach. Service names are public on the
 * network, so telling these apart gives nothing away.
 */
public suspend fun findTvByCode(
    code: String,
    sightings: Flow<TvSighting>,
    timeoutMillis: Long = TV_LOOKUP_MILLIS,
    wrongCodeMillis: Long = WRONG_CODE_MILLIS,
    format: Int = PAIRING_FORMAT,
): CodeLookup {
    // Set from the search, which runs in this coroutine's children, and read once it has ended.
    var named = false
    var answered = false
    return withTimeoutOrNull(timeoutMillis) {
        channelFlow {
            var wrongCode: Job? = null
            sightings.collect { sighting ->
                when (sighting) {
                    is TvSighting.Named -> {
                        answered = true
                        if (sighting.name.equals(code, ignoreCase = true)) {
                            named = true
                            wrongCode?.cancel()
                        } else if (!named && wrongCode == null && sighting.name.isTvCodeShaped()) {
                            wrongCode =
                                launch {
                                    delay(wrongCodeMillis)
                                    send(CodeLookup.WrongCode)
                                }
                        }
                    }

                    is TvSighting.Resolved -> {
                        val advert = sighting.advert.takeIf { it.name.equals(code, ignoreCase = true) }
                        val outdated = readFormat(advert?.attributes?.get("v"))?.let { outdatedSide(it, format) }
                        when {
                            outdated != null -> send(CodeLookup.WrongFormat(outdated))
                            else -> advert?.toInvite()?.let { send(CodeLookup.Found(it)) }
                        }
                    }
                }
            }
        }.firstOrNull()
    } ?: if (answered && !named) CodeLookup.WrongCode else CodeLookup.NoTv
}

/** Only a TV showing a code advertises a name like this. An open TV also advertises its ID, which is longer. */
private fun String.isTvCodeShaped(): Boolean = length == TV_CODE_LENGTH && all { it.isLetterOrDigit() }

/**
 * The TXT attributes a TV advertises while paired phones can reach it (ADR 0044). The service is named by the TV's ID
 * rather than a code. The handshake is described in `Reconnect.kt`.
 */
public val REACHABLE_TV_ATTRIBUTES: Map<String, String> = mapOf("v" to "$PAIRING_FORMAT")

/** Where a paired TV is listening on the local network. */
public data class TvAddress(
    val host: String,
    val port: Int,
)

/**
 * The address of the first TV in [adverts] named [id] whose advert has [REACHABLE_TV_ATTRIBUTES] and a private or
 * link-local IPv4 address, or null if none turns up within [timeoutMillis]. Anyone could advertise a TV's ID; the
 * handshake is what checks it's the TV. If none turns up but one named [id] gave another pairing format than [format],
 * this throws [PairingFormatException], saying which side to update (#611). Anyone could send that too, so it never
 * hides a TV that does answer on [format].
 */
public suspend fun findTvById(
    id: String,
    adverts: Flow<AdvertisedTv>,
    timeoutMillis: Long = TV_LOOKUP_MILLIS,
    format: Int = PAIRING_FORMAT,
): TvAddress? {
    var outdated: OutdatedSide? = null
    val found =
        withTimeoutOrNull(timeoutMillis) {
            adverts
                .mapNotNull { advert ->
                    if (advert.name != id) return@mapNotNull null
                    readFormat(advert.attributes["v"])?.let { outdatedSide(it, format) }?.let {
                        outdated = it
                        return@mapNotNull null
                    }
                    advert
                        .takeIf {
                            it.attributes == mapOf("v" to "$format") && PairingInvite.isLocalIpv4(it.host) && it.port in 1..65_535
                        }?.let { TvAddress(it.host, it.port) }
                }.firstOrNull()
        }
    return found ?: outdated?.let { throw PairingFormatException(it) }
}
