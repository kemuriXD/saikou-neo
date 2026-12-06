package ani.saikou.neo.shared.account

import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class KeystoreMalAccountStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val account =
        MalAccount(MalProfile(3_000_000_000, "kemuri"), MalToken("the-access", "the-refresh", 5_000), aniListUserId = 5412345)

    @Test
    fun anAccountReadsBackAfterARestart() {
        KeystoreMalAccountStore(context, FlipCipher).saveMalAccount(account)

        val read = KeystoreMalAccountStore(context, FlipCipher).readMalAccount()

        assertEquals(account.profile, read?.profile)
        assertEquals("the-access", read?.token?.accessToken)
        assertEquals("the-refresh", read?.token?.refreshToken)
        assertEquals(5_000L, read?.token?.expiresAtEpochSeconds)
        assertEquals(5412345, read?.aniListUserId)
    }

    @Test
    fun aKeystoreThatCantSealSavesNothingAndDoesntCrash() {
        assertFalse(KeystoreMalAccountStore(context, ProviderFailCipher).saveMalAccount(account))
        assertFalse(KeystoreMalAccountStore(context, BrokenCipher).saveMalAccount(account))

        assertNull(KeystoreMalAccountStore(context, FlipCipher).readMalAccount())
    }

    @Test
    fun itHasItsOwnFileAndNeverPlainText() {
        KeystoreAccountStore(context, FlipCipher).saveAccount(SignedInAccount(AniListProfile(1, "a", null, null), AniListToken("t", 1)))
        KeystoreMalAccountStore(context, FlipCipher).saveMalAccount(account)

        val file =
            context
                .getSharedPreferences(KeystoreMalAccountStore.FILE, Context.MODE_PRIVATE)
                .all.values
                .joinToString()

        assertFalse("the-access" in file || "the-refresh" in file || "kemuri" in file)
        assertEquals("a", KeystoreAccountStore(context, FlipCipher).readAccount()?.profile?.name)
    }

    @Test
    fun anAccountThatCanNoLongerBeReadIsForgotten() {
        KeystoreMalAccountStore(context, FlipCipher).saveMalAccount(account)

        assertNull(KeystoreMalAccountStore(context, ProviderFailCipher).readMalAccount())
        assertNull(KeystoreMalAccountStore(context, FlipCipher).readMalAccount())
    }

    @Test
    fun clearingForgetsOnlyMyAnimeList() {
        KeystoreAccountStore(context, FlipCipher).saveAccount(SignedInAccount(AniListProfile(1, "a", null, null), AniListToken("t", 1)))
        val store = KeystoreMalAccountStore(context, FlipCipher)
        store.saveMalAccount(account)

        store.clearMalAccount()

        assertNull(store.readMalAccount())
        assertEquals("a", KeystoreAccountStore(context, FlipCipher).readAccount()?.profile?.name)
    }
}
