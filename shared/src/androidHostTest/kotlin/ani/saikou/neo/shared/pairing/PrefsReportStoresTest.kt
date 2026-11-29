package ani.saikou.neo.shared.pairing

import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class PrefsReportStoresTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun aWaitingReportKeepsItsSecret() {
        val report = WaitingReport(CODE, SECRET, 5, setOf("phone-1"))
        PrefsWaitingReportStore(context).update { listOf(report) }

        assertEquals(listOf(report), PrefsWaitingReportStore(context).update { it })
    }

    @Test
    fun aReportFromATvKeepsItsSecret() {
        val report = ReportFromTv(CODE, SECRET, 5, "tv-1", "Living room")
        PrefsReportsFromTvsStore(context).add(listOf(report))

        assertEquals(listOf(report), PrefsReportsFromTvsStore(context).read())
    }

    @Test
    fun savedReportsWithoutASecretAreLeftOut() {
        // As saved before reports had secrets (#572): they can't take details any more.
        context
            .getSharedPreferences("reports_from_tvs", Context.MODE_PRIVATE)
            .edit()
            .putString("reports", """[{"code":"$CODE","sentAt":5,"tvId":"tv-1","tvName":"Living room"}]""")
            .commit()
        context
            .getSharedPreferences("waiting_reports", Context.MODE_PRIVATE)
            .edit()
            .putString("reports", """[{"code":"$CODE","sentAt":5,"phones":["phone-1"]}]""")
            .commit()

        assertEquals(emptyList(), PrefsReportsFromTvsStore(context).read())
        assertEquals(emptyList(), PrefsWaitingReportStore(context).update { it })
    }

    private companion object {
        const val CODE = "SN-4K7QX"
        const val SECRET = "ntQLaE2e5-Fh7yzLq2ToHhX4obE3Ih49lXuzDpOtkg8"
    }
}
