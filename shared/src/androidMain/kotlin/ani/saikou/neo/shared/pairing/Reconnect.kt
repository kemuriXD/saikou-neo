package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.log.RepeatFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.Signature

private const val TAG = "Pairing"

/**
 * How a phone reaches a TV it paired with, without pairing again (ADR 0044). The keys come from the identity step in
 * [PairingMessages]: the phone saved the TV's ID and key, and the TV saved the phone's ID and key in its paired phones.
 *
 * While the app is open on the TV, it listens on a TCP port and advertises it with DNS service discovery as
 * [PAIRING_SERVICE_TYPE], named by its TV ID, with the TXT attribute `v=1`, the pairing format ([findTvById]). Frames are the same as in
 * [PairingChannel]: a 4-byte big-endian length, then 1 to 65,536 bytes. Each attempt is a new TCP connection.
 *
 * 1. Phone sends `0x02` (reconnect, format 1), a new 65-byte P-256 public key `Ep`, a new 32-byte nonce `Np`, then its
 *    phone ID in UTF-8 (1 to 64 bytes). The first byte is `2F` for pairing format `F`. A TV that doesn't know it
 *    answers as in [PairingChannel]: one frame holding its own format as a single byte (#611).
 *    The ID travels unencrypted; it identifies a device on the local network but grants nothing on its own.
 * 2. TV picks a new key `Et` and nonce `Nt`, and sends: a status byte, `Et`, `Nt`, then its signature of
 *    `"saikou-neo/reconnect/v1/tv" || T || status`. The status is 0 when the phone ID is in its paired phones, and 1
 *    when it isn't; after 1 it closes the connection.
 * 3. Phone checks the signature with the TV key it saved. If it doesn't verify, this isn't the TV it paired with and
 *    the phone drops the connection. A signed 1 means the TV removed this phone, so it has to pair again. On 0 it
 *    sends its own signature of `"saikou-neo/reconnect/v1/phone" || T`.
 * 4. TV checks that signature with the key it saved for the phone ID, and drops the connection if it doesn't verify.
 *    Then it sends `seal("saikou-neo/hello")`, and the phone opens it.
 *
 * `T` = SHA-256(`"saikou-neo/reconnect/v1"` || len || TV ID || len || phone ID || `Ep` || `Np` || `Et` || `Nt`), where
 * each len is one byte giving the UTF-8 length of the ID after it. Signatures are ECDSA P-256 with SHA-256, DER-encoded,
 * made with each device's identity key. Both ephemeral keys and both nonces are in `T`, so a recorded handshake can't be
 * played back and each side knows the other just signed.
 *
 * From there it's a [PairingCipher] made from `Ep`, `Et`, both nonces and `T` as the session ID, and messages travel as
 * in pairing. There's no check code: the keys were confirmed when the two paired. The TV gives each attempt
 * [ReconnectListener]'s handshake timeout and 1 second for the first frame, and handles up to 4 attempts at once. A
 * third attempt from one address replaces the oldest from that address. Once through, at most 4 phones stay connected
 * at once, a phone that connects again replaces its old connection, and each connection closes after 10 seconds. The link carries only typed messages that each feature defines, and the TV checks every one (ADR 0042).
 */
internal object ReconnectProtocol {
    const val ACCEPTED: Byte = 0
    const val NOT_PAIRED: Byte = 1
    const val MAX_ID = 64
    private const val KEY_SIZE = 65
    const val HEAD_SIZE = 1 + KEY_SIZE + PAIRING_NONCE_SIZE

    private val LABEL = "saikou-neo/reconnect/v1".encodeToByteArray()
    private val TV_LABEL = "saikou-neo/reconnect/v1/tv".encodeToByteArray()
    private val PHONE_LABEL = "saikou-neo/reconnect/v1/phone".encodeToByteArray()
    val HELLO = "saikou-neo/hello".encodeToByteArray()

    fun transcript(
        tvId: String,
        phoneId: String,
        phoneKey: ByteArray,
        phoneNonce: ByteArray,
        tvKey: ByteArray,
        tvNonce: ByteArray,
    ): ByteArray {
        val tv = tvId.encodeToByteArray()
        val phone = phoneId.encodeToByteArray()
        return MessageDigest
            .getInstance("SHA-256")
            .digest(
                LABEL + byteArrayOf(tv.size.toByte()) + tv + byteArrayOf(phone.size.toByte()) + phone + phoneKey + phoneNonce + tvKey +
                    tvNonce,
            )
    }

    fun tvSigned(
        transcript: ByteArray,
        status: Byte,
    ): ByteArray = TV_LABEL + transcript + byteArrayOf(status)

    fun phoneSigned(transcript: ByteArray): ByteArray = PHONE_LABEL + transcript

    // Characters, as in PairingMessages. 64 of them are at most 192 bytes of UTF-8, so the length fits in a byte.
    fun validId(id: String): Boolean = id.length in 1..MAX_ID
}

/** The TV doesn't have this phone in its paired phones any more, and said so with its own key. Pair again to reach it. */
public class TvForgotPhoneException : PairingException("The TV removed this phone")

/** This device's identity key, able to sign. */
internal interface IdentitySigner {
    /** The public half. Throws if the key can't be read or made. */
    fun publicKey(): IdentityKey

    /** An ECDSA P-256 SHA-256 signature of [data], DER-encoded. */
    fun sign(data: ByteArray): ByteArray
}

/** Whether [signature] is [key]'s signature of [data]. */
internal fun verifyIdentitySignature(
    key: IdentityKey,
    data: ByteArray,
    signature: ByteArray,
): Boolean =
    try {
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(decodePoint(key.bytes))
            update(data)
            verify(signature)
        }
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: PairingException) {
        false
    }

/**
 * The phone's half of the handshake in [ReconnectProtocol], without the network: [hello], then [prove] with the TV's
 * answer, then [finish] with the TV's hello.
 */
internal class PhoneReconnect(
    private val tvId: String,
    private val tvKey: IdentityKey,
    private val phoneId: String,
    private val identity: IdentitySigner,
    private val format: Int = PAIRING_FORMAT,
) {
    private val own = PairingKeyPair.generate()
    private val nonce = newPairingNonce()
    private var cipher: PairingCipher? = null

    init {
        require(ReconnectProtocol.validId(tvId) && ReconnectProtocol.validId(phoneId)) { "IDs are 1 to 64 bytes" }
    }

    fun hello(): ByteArray = byteArrayOf(reconnectHello(format)) + own.publicKey + nonce + phoneId.encodeToByteArray()

    /** Checks the TV's answer and gives the phone's signature to send. */
    fun prove(answer: ByteArray): ByteArray {
        checkFormatAnswer(answer, format)
        if (answer.size <= ReconnectProtocol.HEAD_SIZE) throw PairingException("The TV's answer was the wrong size")
        val status = answer[0]
        val theirKey = answer.copyOfRange(1, 1 + 65)
        val theirNonce = answer.copyOfRange(1 + 65, ReconnectProtocol.HEAD_SIZE)
        val signature = answer.copyOfRange(ReconnectProtocol.HEAD_SIZE, answer.size)
        val transcript = ReconnectProtocol.transcript(tvId, phoneId, own.publicKey, nonce, theirKey, theirNonce)
        if (!verifyIdentitySignature(tvKey, ReconnectProtocol.tvSigned(transcript, status), signature)) {
            throw PairingException("This isn't the TV this phone paired with")
        }
        when (status) {
            ReconnectProtocol.ACCEPTED -> Unit
            ReconnectProtocol.NOT_PAIRED -> throw TvForgotPhoneException()
            else -> throw PairingException("Unknown answer from the TV")
        }
        cipher = PairingCipher.create(PairingRole.PHONE, own, theirKey, transcript, theirNonce, nonce)
        return identity.sign(ReconnectProtocol.phoneSigned(transcript))
    }

    /** Opens the TV's hello, which says it accepted the phone, and gives the cipher for the connection. */
    fun finish(hello: ByteArray): PairingCipher {
        val keys = cipher ?: throw PairingException("The TV hasn't answered")
        if (!keys.open(hello).contentEquals(ReconnectProtocol.HELLO)) throw PairingException("Unexpected hello")
        return keys
    }
}

/**
 * The phone's side: connects to the TV with [tvId] at [host]:[port] and runs the handshake in [ReconnectProtocol]
 * within [timeoutMillis]. Throws [TvForgotPhoneException] if the TV removed this phone, [PairingFormatException] if it
 * speaks another pairing format than [format], and [PairingException] if it can't be reached or doesn't hold [tvKey].
 */
internal suspend fun reconnectToTv(
    host: String,
    port: Int,
    tvId: String,
    tvKey: IdentityKey,
    phoneId: String,
    identity: IdentitySigner,
    timeoutMillis: Long = 5_000,
    format: Int = PAIRING_FORMAT,
): PairingChannel {
    val socket = Socket()
    return try {
        socket.within(timeoutMillis) {
            socket.connect(InetSocketAddress(host, port), timeoutMillis.toInt())
            val phone = PhoneReconnect(tvId, tvKey, phoneId, identity, format)
            socket.writeFrame(phone.hello())
            socket.writeFrame(phone.prove(socket.readFrame()))
            PairingChannel(socket, phone.finish(socket.readFrame()))
        }
    } catch (e: Throwable) {
        if (e !is CancellationException) AppLog.w(TAG, "Couldn't reach the TV", e)
        socket.close()
        throw e
    }
}

/** A paired phone that got through the handshake, and the connection to it. */
public class ReachedPhone internal constructor(
    public val phone: PairedPhone,
    public val channel: PairingChannel,
)

/**
 * The TV's side: takes paired phones on [server], checking each against [phones] as [ReconnectProtocol] describes. It
 * owns [server] and closes it in [close].
 */
internal class ReconnectListener(
    private val tvId: String,
    private val identity: IdentitySigner,
    private val phones: PairedPhoneStore,
    private val server: ServerSocket,
    private val handshakeTimeoutMillis: Long = 3_000,
    private val sessionMillis: Long = 10_000,
    private val format: Int = PAIRING_FORMAT,
) : Closeable {
    private val perAddress = HashMap<InetAddress, ArrayDeque<Socket>>()
    private val connected = HashMap<String, PairingChannel>()
    private var running = 0
    private val acceptErrors = RepeatFilter()
    private val handshakeErrors = RepeatFilter()

    init {
        server.soTimeout = ACCEPT_POLL_MILLIS
    }

    val port: Int get() = server.localPort

    /**
     * Hands each phone that gets through to [onPhone], and closes its connection when [onPhone] returns or after
     * [sessionMillis], whichever comes first. Runs until it's cancelled, or [close] is called and it throws
     * [PairingException].
     */
    suspend fun serve(onPhone: suspend (ReachedPhone) -> Unit): Unit =
        withContext(Dispatchers.IO) {
            while (true) {
                ensureActive()
                val socket = nextSocket() ?: continue
                acceptErrors.reset()
                if (!admit(socket)) {
                    socket.close()
                    continue
                }
                launch {
                    val reached =
                        try {
                            attempt(socket)
                        } finally {
                            release(socket)
                        }
                    if (reached != null && connect(reached)) {
                        handshakeErrors.reset()
                        // Closing the channel is what ends a blocking read, so the deadline closes it as well.
                        val deadline = launch { delay(sessionMillis).also { reached.channel.close() } }
                        try {
                            withTimeoutOrNull(sessionMillis) { onPhone(reached) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppLog.w(TAG, "A paired phone's connection failed", e)
                        } finally {
                            deadline.cancel()
                            disconnect(reached)
                        }
                    }
                }.invokeOnCompletion { failure ->
                    // Stopped before the attempt began: close its socket all the same.
                    if (failure != null) socket.close()
                }
            }
        }

    private suspend fun nextSocket(): Socket? =
        try {
            server.accept()
        } catch (_: SocketTimeoutException) {
            null
        } catch (e: IOException) {
            if (server.isClosed) throw PairingException("The TV stopped listening", e)
            if (acceptErrors.firstTime(e)) AppLog.w(TAG, "Couldn't accept a connection", e)
            delay(ACCEPT_POLL_MILLIS.toLong())
            null
        }

    /**
     * Whether to take [socket]. A third attempt from one address closes the oldest from it, so one device can't hold
     * the slots; a new address waits for a free one.
     */
    private fun admit(socket: Socket): Boolean {
        val oldest =
            synchronized(perAddress) {
                val sockets = perAddress[socket.inetAddress]
                val full = sockets != null && sockets.size >= MAX_PER_ADDRESS
                if (!full && running >= MAX_ATTEMPTS) return false
                running++
                perAddress.getOrPut(socket.inetAddress) { ArrayDeque() }.addLast(socket)
                if (full) sockets.removeFirst() else null
            }
        oldest?.close()
        return true
    }

    /**
     * Whether [reached] may stay. A phone that connects again replaces its old connection, and at most [MAX_CONNECTED]
     * phones are connected at once. One that may not stay is closed.
     */
    private fun connect(reached: ReachedPhone): Boolean {
        var replaced: PairingChannel? = null
        val admitted =
            synchronized(connected) {
                val old = connected[reached.phone.id]
                if (old == null && connected.size >= MAX_CONNECTED) {
                    false
                } else {
                    replaced = old
                    connected[reached.phone.id] = reached.channel
                    true
                }
            }
        replaced?.close()
        if (!admitted) {
            AppLog.w(TAG, "Too many phones are connected to this TV")
            reached.channel.close()
        }
        return admitted
    }

    private fun disconnect(reached: ReachedPhone) {
        reached.channel.close()
        synchronized(connected) { if (connected[reached.phone.id] === reached.channel) connected.remove(reached.phone.id) }
    }

    private fun release(socket: Socket) =
        synchronized(perAddress) {
            running--
            val sockets = perAddress[socket.inetAddress] ?: return@synchronized
            sockets.remove(socket)
            if (sockets.isEmpty()) perAddress.remove(socket.inetAddress)
        }

    /** One attempt: the phone, or null after closing the socket if it didn't get through. */
    private suspend fun attempt(socket: Socket): ReachedPhone? =
        try {
            socket.within(handshakeTimeoutMillis) { handshake(socket) }
        } catch (e: CancellationException) {
            socket.close()
            throw e
        } catch (e: Exception) {
            if (handshakeErrors.firstTime(e)) AppLog.w(TAG, "A phone couldn't reach this TV", e)
            socket.close()
            null
        }

    private fun handshake(socket: Socket): ReachedPhone {
        socket.soTimeout = FIRST_FRAME_MILLIS
        val hello = socket.readFrame()
        socket.soTimeout = 0
        if (hello[0] != reconnectHello(format)) socket.refuseFormat(format)
        if (hello.size <= ReconnectProtocol.HEAD_SIZE) throw PairingException("Unknown reconnect hello")
        val phoneKey = hello.copyOfRange(1, 1 + 65)
        val phoneNonce = hello.copyOfRange(1 + 65, ReconnectProtocol.HEAD_SIZE)
        val phoneId = hello.copyOfRange(ReconnectProtocol.HEAD_SIZE, hello.size).decodeToString()
        if (!ReconnectProtocol.validId(phoneId) || !isP256PublicKey(phoneKey)) throw PairingException("Unusable reconnect hello")
        val phone = phones.readPhones().firstOrNull { it.id == phoneId }
        val own = PairingKeyPair.generate()
        val nonce = newPairingNonce()
        val transcript = ReconnectProtocol.transcript(tvId, phoneId, phoneKey, phoneNonce, own.publicKey, nonce)
        val status = if (phone == null) ReconnectProtocol.NOT_PAIRED else ReconnectProtocol.ACCEPTED
        val signature = identity.sign(ReconnectProtocol.tvSigned(transcript, status))
        socket.writeFrame(byteArrayOf(status) + own.publicKey + nonce + signature)
        // Logged once by attempt(), however often it happens.
        if (phone == null) throw PairingException("A phone that isn't paired with this TV tried to reach it")
        if (!verifyIdentitySignature(phone.key, ReconnectProtocol.phoneSigned(transcript), socket.readFrame())) {
            throw PairingException("The phone doesn't hold the key this TV saved for it")
        }
        val cipher = PairingCipher.create(PairingRole.TV, own, phoneKey, transcript, nonce, phoneNonce)
        socket.writeFrame(cipher.seal(ReconnectProtocol.HELLO))
        return ReachedPhone(phone, PairingChannel(socket, cipher))
    }

    override fun close(): Unit = server.close()

    private companion object {
        const val MAX_ATTEMPTS = 4
        const val MAX_CONNECTED = 4
        const val MAX_PER_ADDRESS = 2
        const val FIRST_FRAME_MILLIS = 1_000
        const val ACCEPT_POLL_MILLIS = 250
    }
}
