package ani.saikou.neo.shared.report

/**
 * Implemented by the app's Application, which finds the unexpected close and holds the bug report sender, so the phone
 * and the TV reach them without either UI module needing the other.
 */
public interface ReportsOwner {
    public val unexpectedCloses: UnexpectedCloses
    public val bugReports: BugReports
}
