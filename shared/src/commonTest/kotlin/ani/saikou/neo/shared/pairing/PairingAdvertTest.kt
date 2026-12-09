package ani.saikou.neo.shared.pairing

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PairingAdvertTest {
    private val key = ByteArray(65) { if (it == 0) 0x04 else it.toByte() }
    private val session = ByteArray(32) { (it * 7).toByte() }
    private val invite = PairingInvite(host = "192.168.1.20", port = 40123, publicKey = key, sessionId = session)

    private fun advert(
        name: String = "K74Q9M",
        host: String = invite.host,
        attributes: Map<String, String> = invite.advertAttributes(),
    ) = AdvertisedTv(name, host, invite.port, attributes)

    @Test
    fun theServiceTypeIsTheAgreedOne() {
        assertEquals("_saikouneo._tcp", PAIRING_SERVICE_TYPE)
    }

    @Test
    fun theAdvertCarriesTheSameKeyAndSessionAsTheQrCode() {
        val attributes = invite.advertAttributes()
        assertEquals(setOf("v", "key", "session"), attributes.keys)
        assertEquals("1", attributes["v"])
        assertTrue(invite.toQrText().contains("key=${attributes["key"]}&session=${attributes["session"]}"))
    }

    @Test
    fun anAdvertSurvivesTheTrip() {
        assertEquals(invite, advert().toInvite())
    }

    @Test
    fun anAdvertOffTheLocalNetworkIsRefused() {
        for (host in listOf("8.8.8.8", "127.0.0.1", "tv.example.com", "fe80::1")) {
            assertNull(advert(host = host).toInvite(), host)
        }
    }

    @Test
    fun aDamagedOrOtherVersionAdvertIsRefused() {
        val good = invite.advertAttributes()
        assertNull(advert(attributes = good + ("v" to "2")).toInvite())
        assertNull(advert(attributes = good - "key").toInvite())
        assertNull(advert(attributes = good + ("session" to "short")).toInvite())
        assertNull(advert(attributes = good + ("extra" to "x")).toInvite())
    }

    private fun named(name: String) = TvSighting.Named(name)

    private fun resolved(advert: AdvertisedTv) = TvSighting.Resolved(advert)

    @Test
    fun theTvShowingTheCodeIsFound() =
        runTest {
            val sightings = flowOf(named("ABC234"), resolved(advert(name = "ABC234")), named("K74Q9M"), resolved(advert()))
            assertEquals(CodeLookup.Found(invite), findTvByCode("K74Q9M", sightings))
        }

    @Test
    fun anImpostorOffTheNetworkIsSkippedForTheRealTv() =
        runTest {
            val sightings = flowOf(named("K74Q9M"), resolved(advert(host = "8.8.8.8")), resolved(advert()))
            assertEquals(CodeLookup.Found(invite), findTvByCode("K74Q9M", sightings))
        }

    @Test
    fun aCodeNoTvIsShowingGivesUpAfterEightSecondsWhenNoTvAnswers() =
        runTest {
            val search = async { findTvByCode("K74Q9M", flow { awaitCancellation() }) }
            advanceTimeBy(7_999)
            runCurrent()
            assertFalse(search.isCompleted)
            advanceTimeBy(2)
            runCurrent()
            assertEquals(CodeLookup.NoTv, search.await())
        }

    @Test
    fun aWrongCodeIsToldApartWithinTwoSecondsOfSeeingAnotherTv() =
        runTest {
            val search =
                async {
                    findTvByCode(
                        "K74Q9M",
                        flow {
                            emit(named("ABC234"))
                            awaitCancellation()
                        },
                    )
                }
            advanceTimeBy(1_499)
            runCurrent()
            assertFalse(search.isCompleted)
            advanceTimeBy(2)
            runCurrent()
            assertEquals(CodeLookup.WrongCode, search.await())
        }

    @Test
    fun theTvShowingTheCodeStillWinsWhenItAnswersAfterAnother() =
        runTest {
            val sightings =
                flow {
                    emit(named("9f0c2a51-tv-id"))
                    delay(1_000)
                    emit(named("K74Q9M"))
                    delay(3_000)
                    emit(resolved(advert()))
                    awaitCancellation()
                }
            assertEquals(CodeLookup.Found(invite), findTvByCode("K74Q9M", sightings))
        }

    // A TV that's open advertises its ID too, and on a slow network that can come in well before its code does.
    @Test
    fun aTvIdIsNotTakenForAnotherTvsCode() =
        runTest {
            val sightings =
                flow {
                    emit(named("9f0c2a51-7d3e-4b8a-9c11-2f6e8d4a1b70"))
                    delay(2_500)
                    emit(named("K74Q9M"))
                    delay(1_000)
                    emit(resolved(advert()))
                    awaitCancellation()
                }
            assertEquals(CodeLookup.Found(invite), findTvByCode("K74Q9M", sightings))
        }

    @Test
    fun aCodeThatIsSeenButNeverResolvesIsNotCalledWrong() =
        runTest {
            val sightings =
                flow {
                    emit(named("ABC234"))
                    emit(named("k74q9m"))
                    awaitCancellation()
                }
            assertEquals(CodeLookup.NoTv, findTvByCode("K74Q9M", sightings))
        }

    // An open TV that isn't showing a code still answers with its ID, so the network works and the code is wrong (#747).
    @Test
    fun aCodeNoTvIsShowingIsWrongWhenOnlyOpenTvsAnswer() =
        runTest {
            val sightings =
                flow {
                    emit(named("9f0c2a51-7d3e-4b8a-9c11-2f6e8d4a1b70"))
                    awaitCancellation()
                }
            assertEquals(CodeLookup.WrongCode, findTvByCode("K74Q9M", sightings))
        }

    @Test
    fun aSearchThatEndsWithOnlyOtherTvsIsAWrongCode() =
        runTest {
            assertEquals(CodeLookup.WrongCode, findTvByCode("K74Q9M", flowOf(named("ABC234"))))
        }

    @Test
    fun aSearchThatEndsWithNothingFindsNoTv() =
        runTest {
            assertEquals(CodeLookup.NoTv, findTvByCode("K74Q9M", flowOf()))
        }

    private fun reachable(
        name: String = "tv-1",
        host: String = "192.168.1.20",
        attributes: Map<String, String> = REACHABLE_TV_ATTRIBUTES,
    ) = AdvertisedTv(name, host, 40123, attributes)

    @Test
    fun aPairedTvIsFoundByItsId() =
        runTest {
            val adverts = flowOf(advert(), reachable(name = "tv-2"), reachable())

            assertEquals(TvAddress("192.168.1.20", 40123), findTvById("tv-1", adverts))
        }

    @Test
    fun aPairedTvAdvertThatIsDamagedOrOffTheNetworkIsSkipped() =
        runTest {
            val adverts =
                flowOf(
                    reachable(host = "8.8.8.8"),
                    reachable(attributes = REACHABLE_TV_ATTRIBUTES + ("x" to "y")),
                    reachable(name = "TV-1"),
                )

            assertNull(findTvById("tv-1", adverts))
        }
}
