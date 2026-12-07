package ani.saikou.neo.shared.pairing

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** A phone or TV on an older or newer pairing format says which one to update (#611). */
class PairingFormatTest {
    private val key = ByteArray(65) { if (it == 0) 0x04 else it.toByte() }
    private val session = ByteArray(32) { (it * 7).toByte() }
    private val invite = PairingInvite(host = "192.168.1.20", port = 40123, publicKey = key, sessionId = session)

    @Test
    fun aNewerTvMeansThisPhoneNeedsTheUpdate() {
        assertEquals(OutdatedSide.Phone, outdatedSide(theirs = 2, ours = 1))
    }

    @Test
    fun anOlderTvMeansTheTvNeedsTheUpdate() {
        assertEquals(OutdatedSide.Tv, outdatedSide(theirs = 1, ours = 2))
    }

    @Test
    fun theSameFormatNeedsNoUpdate() {
        assertNull(outdatedSide(theirs = 1, ours = 1))
    }

    @Test
    fun aQrCodeFromANewerTvAsksToUpdateThisPhone() {
        val newer = invite.toQrText().replace("v=1&", "v=2&")
        assertEquals(ScannedCode.WrongFormat(OutdatedSide.Phone), PairingInvite.read(newer))
    }

    @Test
    fun aQrCodeFromAnOlderTvAsksToUpdateTheTv() {
        assertEquals(ScannedCode.WrongFormat(OutdatedSide.Tv), PairingInvite.read(invite.toQrText(), format = 2))
    }

    @Test
    fun aQrCodeOnTheSameFormatIsAnInvite() {
        assertEquals(ScannedCode.Invite(invite), PairingInvite.read(invite.toQrText()))
    }

    @Test
    fun aNewerQrCodeIsReadByItsVersionAloneSoItsOtherFieldsMayChange() {
        assertEquals(ScannedCode.WrongFormat(OutdatedSide.Phone), PairingInvite.read("saikouneo://pair?v=3&tv=anything"))
        assertEquals(ScannedCode.WrongFormat(OutdatedSide.Phone), PairingInvite.read("saikouneo://pair?v=2"))
    }

    @Test
    fun otherCodesAreNotOurs() {
        for (text in listOf("https://anilist.co/", "saikouneo://pair?v=x&host=1", "saikouneo://pair?v=", "saikouneo://pair?v=-1")) {
            assertEquals(ScannedCode.NotOurs, PairingInvite.read(text), text)
        }
        assertEquals(ScannedCode.NotOurs, PairingInvite.read(invite.toQrText().replace("192.168.1.20", "8.8.8.8")))
    }

    @Test
    fun aScannedCodeOnAnotherFormatBecomesARequestThatSaysWhichToUpdate() {
        val newer = invite.toQrText().replace("v=1&", "v=2&")
        assertEquals(PairingRequest.WrongFormat(OutdatedSide.Phone), PairCodeViewModel().scanned(newer))
    }

    @Test
    fun connectingForAWrongFormatRequestSaysWhichToUpdateWithoutConnecting() =
        runTest {
            val e =
                assertFailsWith<PairingFormatException> {
                    connectForPairing(
                        PairingRequest.WrongFormat(OutdatedSide.Tv),
                        { error("no lookup") },
                    ) { _, _, _, _ -> error("no connect") }
                }
            assertEquals(OutdatedSide.Tv, e.outdated)
        }

    private fun advert(
        name: String = "K74Q9M",
        version: String,
    ) = AdvertisedTv(name, invite.host, invite.port, invite.advertAttributes() + ("v" to version))

    @Test
    fun aTypedCodeForANewerTvAsksToUpdateThisPhone() =
        runTest {
            val sightings = flowOf(TvSighting.Named("K74Q9M"), TvSighting.Resolved(advert(version = "2")))
            assertEquals(CodeLookup.WrongFormat(OutdatedSide.Phone), findTvByCode("K74Q9M", sightings))
        }

    @Test
    fun aTypedCodeForAnOlderTvAsksToUpdateTheTv() =
        runTest {
            val sightings = flowOf(TvSighting.Named("K74Q9M"), TvSighting.Resolved(advert(version = "1")))
            assertEquals(CodeLookup.WrongFormat(OutdatedSide.Tv), findTvByCode("K74Q9M", sightings, format = 2))
        }

    @Test
    fun anotherTvsFormatDoesNotCountForTheTypedCode() =
        runTest {
            val sightings = flowOf(TvSighting.Resolved(advert(name = "ABC234", version = "2")), TvSighting.Resolved(advert(version = "1")))
            assertEquals(CodeLookup.Found(invite), findTvByCode("K74Q9M", sightings))
        }

    @Test
    fun aTypedCodeLookupThatFindsAnotherFormatThrowsWhichToUpdate() =
        runTest {
            val e =
                assertFailsWith<PairingFormatException> {
                    connectForPairing(PairingRequest.Typed("K74Q9M"), { CodeLookup.WrongFormat(OutdatedSide.Phone) }) { _, _, _, _ -> }
                }
            assertEquals(OutdatedSide.Phone, e.outdated)
        }

    private fun reachable(version: String) = AdvertisedTv("tv-1", "192.168.1.20", 40123, mapOf("v" to version))

    @Test
    fun aPairedTvOnANewerFormatAsksToUpdateThisPhone() =
        runTest {
            val e = assertFailsWith<PairingFormatException> { findTvById("tv-1", flowOf(reachable("2"))) }
            assertEquals(OutdatedSide.Phone, e.outdated)
        }

    @Test
    fun aPairedTvOnAnOlderFormatAsksToUpdateTheTv() =
        runTest {
            val e = assertFailsWith<PairingFormatException> { findTvById("tv-1", flowOf(reachable("1")), format = 2) }
            assertEquals(OutdatedSide.Tv, e.outdated)
        }

    @Test
    fun anAdvertOnAnotherFormatDoesNotHideThePairedTvWhenItAnswers() =
        runTest {
            assertEquals(TvAddress("192.168.1.20", 40123), findTvById("tv-1", flowOf(reachable("2"), reachable("1"))))
        }

    @Test
    fun aPairedTvOnTheSameFormatIsFound() =
        runTest {
            assertEquals(TvAddress("192.168.1.20", 40123), findTvById("tv-1", flowOf(reachable("1"))))
        }

    @Test
    fun theAdvertsCarryTheFormat() {
        assertEquals("$PAIRING_FORMAT", invite.advertAttributes()["v"])
        assertEquals(mapOf("v" to "$PAIRING_FORMAT"), REACHABLE_TV_ATTRIBUTES)
    }
}
