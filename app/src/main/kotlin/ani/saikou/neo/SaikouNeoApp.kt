package ani.saikou.neo

import ani.saikou.neo.crash.newCrashReporter
import ani.saikou.neo.report.newBugReportSender
import ani.saikou.neo.shared.crash.CrashReporter
import ani.saikou.neo.shared.report.BugReportSender
import ani.saikou.neo.tv.NeoApp

/**
 * The app's Application. It adds the crash reporter and bug report sender, which only builds with google-services.json
 * have, and tells reports the channel and whether the TV or phone screens open. It says where updates come from (#78).
 */
class SaikouNeoApp : NeoApp() {
    override fun crashReporter(): CrashReporter = newCrashReporter(this)

    override fun bugReportSender(): BugReportSender = newBugReportSender(this)

    override val channel: String = BuildConfig.FLAVOR

    override val builtOn: String? = BuildConfig.BUILT_ON.ifEmpty { null }

    override val releasesUrl: String = BuildConfig.RELEASES_URL

    override val updatesUrl: String? = BuildConfig.UPDATES_URL.ifEmpty { null }

    override val stableAppId: String = BuildConfig.STABLE_APP_ID

    override fun opensTvScreens(): Boolean = deviceUi() == Ui.Tv
}
