package ani.saikou.neo.shared.update

/**
 * The app, which knows where updates come from and makes the in-app updates model (#78). The TV and phone layouts both
 * reach it through this, as the phone can't see the TV module (#642).
 */
public interface AppUpdatesOwner {
    /** Whether this build checks for updates of itself. Debug builds don't. */
    public val checksForUpdates: Boolean

    /** A new in-app updates model, for a build that [checksForUpdates]. */
    public fun newAppUpdates(): AppUpdateViewModel
}
