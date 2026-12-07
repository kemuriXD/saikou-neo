package ani.saikou.neo.shared.pairing

import android.util.Base64
import ani.saikou.neo.shared.account.AniListToken
import org.json.JSONObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The identity part of the pairing messages (#425, ADR 0044). */
@RunWith(RobolectricTestRunner::class)
class PairingMessagesTest {
    private val token = AniListToken("the-token", 9_000)
    private val phoneKey = IdentityKey(PairingKeyPair.generate().publicKey)
    private val tvKey = IdentityKey(PairingKeyPair.generate().publicKey)
    private val phone = DeviceIdentity("phone-1", "Pixel 9", phoneKey)

    private fun base64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    /** The phone's account message with its identity's [field] set to [value]. */
    private fun accountWith(
        field: String,
        value: Any,
    ): ByteArray {
        val json = JSONObject(PairingMessages.account(token, phone).decodeToString())
        json.getJSONObject("phone").put(field, value)
        return json.toString().encodeToByteArray()
    }

    /** The TV's signed-in message with its key set to [key]. */
    private fun signedInWithKey(key: String): ByteArray =
        JSONObject(PairingMessages.signedIn(PairedTvReply("tv-1", "Living room TV", tvKey)).decodeToString())
            .put("key", key)
            .toString()
            .encodeToByteArray()

    @Test
    fun theAccountCarriesThePhonesIdentity() {
        val read = PairingMessages.readAccount(PairingMessages.account(token, phone))
        assertEquals("the-token", read?.token?.accessToken)
        assertEquals(9_000L, read?.token?.expiresAtEpochSeconds)
        assertEquals(phone, read?.phone)
    }

    @Test
    fun anAccountFromAPhoneWithoutAnIdentityStillSignsIn() {
        val read = PairingMessages.readAccount(PairingMessages.account(token, null))
        assertEquals("the-token", read?.token?.accessToken)
        assertNull(read?.phone)
    }

    @Test
    fun anAccountWithAKeyOfTheWrongSizeIsUnusable() {
        assertNull(PairingMessages.readAccount(accountWith("key", base64(phoneKey.bytes.copyOf(64)))))
    }

    @Test
    fun anAccountWithAKeyOffTheCurveIsUnusable() {
        val offCurve = phoneKey.bytes.also { it[64] = (it[64] + 1).toByte() }
        assertNull(PairingMessages.readAccount(accountWith("key", base64(offCurve))))
    }

    @Test
    fun anAccountWithAKeyThatIsNotBase64IsUnusable() {
        assertNull(PairingMessages.readAccount(accountWith("key", "not base64!")))
    }

    @Test
    fun anAccountWithAnIdentityMissingItsIdIsUnusable() {
        assertNull(PairingMessages.readAccount(accountWith("id", "")))
    }

    @Test
    fun anAccountWithAnIdentityThatIsNotAnObjectIsUnusable() {
        val json = JSONObject(PairingMessages.account(token, phone).decodeToString()).put("phone", "phone-1")
        assertNull(PairingMessages.readAccount(json.toString().encodeToByteArray()))
    }

    @Test
    fun thePhonesNameIsCleanedLikeTheTvs() {
        val read = PairingMessages.readAccount(accountWith("name", "Pixel\n9‮"))
        assertEquals("Pixel 9", read?.phone?.name)
    }

    @Test
    fun lineAndParagraphSeparatorsInANameBecomeSpaces() {
        val read = PairingMessages.readAccount(accountWith("name", "Pixel\u20289\u2029Pro"))
        assertEquals("Pixel 9 Pro", read?.phone?.name)
    }

    @Test
    fun theSignedInReplyCarriesTheTvsKey() {
        val reply = PairedTvReply("tv-1", "Living room TV", tvKey)
        assertEquals(reply, PairingMessages.readSignedIn(PairingMessages.signedIn(reply)))
    }

    @Test
    fun aReplyFromATvWithoutAKeyStillReads() {
        val reply = PairedTvReply("tv-1", "Living room TV")
        assertEquals(reply, PairingMessages.readSignedIn(PairingMessages.signedIn(reply)))
    }

    @Test
    fun aReplyWithAMalformedKeyIsUnusable() {
        assertNull(PairingMessages.readSignedIn(signedInWithKey(base64(ByteArray(65)))))
        assertNull(PairingMessages.readSignedIn(signedInWithKey("not base64!")))
    }
}
