package ani.saikou.neo.shared.pairing

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import ani.saikou.neo.shared.log.AppLog
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.UUID

private const val TAG = "Pairing"

/**
 * What this TV tells a phone it paired with: an ID made once and kept, so the phone replaces this TV rather than
 * listing it twice, its make and model, such as "Amazon AFTSSS", and its identity key. The key is null if the Keystore
 * fails, so pairing still signs the TV in. Call it off the main thread: the first call makes the key.
 */
public fun thisTv(context: Context): PairedTvReply = thisTv(context, KeystoreIdentityKey)

internal fun thisTv(
    context: Context,
    keys: IdentityKeySource,
): PairedTvReply = PairedTvReply(deviceId(context), tvName(Build.MANUFACTURER, Build.MODEL), keyOrNull(keys))

/**
 * What this phone sends a TV it pairs with: the same kind of ID and name as [thisTv], and its identity key. Null if the
 * Keystore fails, so the account still goes over and the TV just doesn't save this phone. Call it off the main thread.
 */
public fun thisPhone(context: Context): DeviceIdentity? = thisPhone(context, KeystoreIdentityKey)

internal fun thisPhone(
    context: Context,
    keys: IdentityKeySource,
): DeviceIdentity? = keyOrNull(keys)?.let { DeviceIdentity(deviceId(context), tvName(Build.MANUFACTURER, Build.MODEL), it) }

private fun keyOrNull(keys: IdentityKeySource): IdentityKey? =
    try {
        keys.publicKey()
    } catch (e: Exception) {
        AppLog.w(TAG, "Couldn't read this device's identity key", e)
        null
    }

/** An ID made once and kept. A device is either a TV or a phone, so both use the same one. */
internal fun deviceId(context: Context): String {
    // The file is named for the TV because the TV had an ID first. Renaming it would give every TV a new ID.
    val preferences = context.getSharedPreferences(IDENTITY_FILE, Context.MODE_PRIVATE)
    return preferences.getString(DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
        preferences.edit().putString(DEVICE_ID, it).commit()
    }
}

/** Where this device's identity key comes from. */
internal fun interface IdentityKeySource {
    /** The public half. Throws if the key can't be read or made. */
    fun publicKey(): IdentityKey
}

/**
 * This device's long-term identity key (ADR 0044): a P-256 key pair in Android Keystore, made the first time it's asked
 * for and kept from then on. The private key never leaves the Keystore and can only sign, for the reconnect handshake.
 */
internal object KeystoreIdentityKey : IdentityKeySource, IdentitySigner {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "device_identity"

    @Synchronized
    override fun publicKey(): IdentityKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        // Asking for a key that isn't there yet logs a Keystore warning, so check first.
        val key: PublicKey = (if (store.containsAlias(ALIAS)) store.getCertificate(ALIAS)?.publicKey else null) ?: generate()
        return IdentityKey(encodePoint((key as ECPublicKey).w))
    }

    // Loaded once: the TV signs for every phone that tries to reach it.
    private var privateKey: PrivateKey? = null

    @Synchronized
    override fun sign(data: ByteArray): ByteArray {
        val private =
            privateKey ?: run {
                publicKey()
                val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
                (store.getKey(ALIAS, null) as PrivateKey).also { privateKey = it }
            }
        return Signature.getInstance("SHA256withECDSA").run {
            initSign(private)
            update(data)
            sign()
        }
    }

    private fun generate(): PublicKey {
        val spec =
            KeyGenParameterSpec
                .Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
        return KeyPairGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER)
            .apply { initialize(spec) }
            .generateKeyPair()
            .public
    }
}

private const val IDENTITY_FILE = "tv_identity"
private const val DEVICE_ID = "id"
