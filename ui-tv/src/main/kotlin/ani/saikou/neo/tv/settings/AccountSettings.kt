package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.SignInCheck
import ani.saikou.neo.shared.account.SignInStanding
import ani.saikou.neo.shared.pairing.TvDiscord
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.signin.ProfileAvatar
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.ListTileSize
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoConfirmButtons
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoListRow
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoRowState
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.remembersFocus

/**
 * Settings > Connections: the AniList [profile] this TV is signed in to, or null. [onSignIn] opens Sign in, and
 * [onSignOut] forgets the account on this TV once the user says so. [malUser] is the MyAnimeList user the TV mirrors to
 * (ADR 0082), or null, and [onRemoveMal] forgets it once the user says so. [discord] is Discord on this TV (ADR 0045),
 * or null until it's read, and [onDisconnectDiscord] disconnects it once the user says so. [signIn] is how the AniList
 * sign-in stands, once AniList was asked, and [malDown] whether MyAnimeList stopped answering. [onTryAgain] asks a service
 * again after it didn't answer.
 */
data class AccountSettings(
    val profile: AniListProfile? = null,
    val onSignIn: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    val malUser: String? = null,
    val onRemoveMal: () -> Unit = {},
    val discord: TvDiscord? = null,
    val onDisconnectDiscord: () -> Unit = {},
    val signIn: SignInCheck? = null,
    val malDown: Boolean = false,
    val onTryAgain: (Service) -> Unit = {},
)

internal const val SIGN_IN_ENTRY_TAG = "settings-sign-in"
internal const val SIGN_IN_LOGO_TAG = "settings-sign-in-logo"
internal const val SIGN_OUT_TAG = "settings-sign-out"
internal const val SIGN_OUT_DIALOG_TAG = "settings-sign-out-dialog"
internal const val MAL_REMOVE_TAG = "settings-mal-remove"
internal const val MAL_REMOVE_DIALOG_TAG = "settings-mal-remove-dialog"
internal const val DISCORD_DISCONNECT_TAG = "settings-discord-disconnect"
internal const val DISCORD_DISCONNECT_DIALOG_TAG = "settings-discord-disconnect-dialog"
internal const val TRY_AGAIN_TAG = "settings-try-again"
internal const val CONNECT_DIALOG_TAG = "settings-connect-dialog"

internal fun accountTag(service: Service) = "settings-account-${service.name.lowercase()}"

/** The accounts this TV can use, in the order Settings lists them. */
enum class Service(
    @param:StringRes val title: Int,
    @param:DrawableRes val logo: Int,
) {
    ANILIST(R.string.settings_account_anilist, R.drawable.ic_anilist_tile),
    MAL(R.string.settings_account_mal, R.drawable.ic_mal_tile),
    DISCORD(R.string.settings_account_discord, R.drawable.ic_discord_tile),
}

/** What's open over the accounts, and where focus goes once it closes. */
internal class AccountUi {
    /** Sign in, while there's no account. */
    val signIn = FocusRequester()
    val rows = Service.entries.associateWith { FocusRequester() }

    /** The account whose panel is open. */
    var open by mutableStateOf<Service?>(null)

    /** The account asking whether to sign out or disconnect. */
    var asking by mutableStateOf<Service?>(null)

    /** The account saying how to connect it from the phone. */
    var connecting by mutableStateOf<Service?>(null)

    /** The row focus goes to once what's open closes. Signed out, it's Sign in instead. */
    var focusNext by mutableStateOf<Service?>(null)

    /** Where Right from the category goes. */
    fun entry(account: AccountSettings): FocusRequester = if (account.profile == null) signIn else rows.getValue(Service.ANILIST)
}

/**
 * Your accounts, where OK on one opens what can be done with it, or how to connect it. Signed out, it's signing in to
 * AniList instead. Left goes back to [category].
 */
@Composable
internal fun AccountList(
    account: AccountSettings,
    ui: AccountUi,
    category: FocusRequester,
) {
    val profile = account.profile
    LaunchedEffect(ui.focusNext, profile) {
        val next = ui.focusNext ?: return@LaunchedEffect
        (if (profile == null) ui.signIn else ui.rows.getValue(next)).requestFocus()
        ui.focusNext = null
    }
    val toCategory = Modifier.focusProperties { left = category }
    if (profile == null) {
        SignedOut(account.onSignIn, ui.signIn, category)
        return
    }
    SettingsListGroup(stringResource(R.string.settings_account_yours)) {
        Service.entries.forEach { service ->
            val look = account.look(service) ?: return@forEach
            NeoListRow(
                stringResource(service.title),
                look.detail,
                onClick = { if (look.connected) ui.open = service else ui.connecting = service },
                modifier =
                    toCategory
                        .testTag(accountTag(service))
                        .focusRequester(ui.rows.getValue(service))
                        .remembersFocus(accountTag(service)),
                state = look.state,
            ) {
                if (service == Service.ANILIST) {
                    ProfileAvatar(profile, ListTileSize, NeoTheme.typography.rowTitle)
                } else {
                    ServiceLogo(service, ListTileSize)
                }
            }
        }
    }
}

/** How an account stands: its row's [detail] and [state]. */
private class ServiceLook(
    val detail: String,
    val state: NeoRowState,
    val connected: Boolean,
    val trouble: Trouble? = null,
)

/** What's wrong with a connected account, and so what its panel offers first. */
private enum class Trouble { SIGN_IN_ENDED, NO_ANSWER }

private fun AccountSettings.trouble(service: Service): Trouble? =
    when (service) {
        Service.ANILIST -> {
            when (signIn?.standing) {
                SignInStanding.ENDED -> Trouble.SIGN_IN_ENDED
                SignInStanding.NO_ANSWER -> Trouble.NO_ANSWER
                else -> null
            }
        }

        Service.MAL -> {
            Trouble.NO_ANSWER.takeIf { malDown }
        }

        // Discord ending it takes the account off the TV, which its row says on its own.
        Service.DISCORD -> {
            Trouble.NO_ANSWER.takeIf { (discord as? TvDiscord.Connected)?.answered == false }
        }
    }

/** The row of a connected account that needs something done. */
@Composable
private fun AccountSettings.troubleLook(
    service: Service,
    trouble: Trouble,
): ServiceLook {
    val colors = NeoTheme.colors
    if (trouble == Trouble.SIGN_IN_ENDED) {
        val waiting = signIn?.waiting ?: 0
        val detail =
            if (waiting > 0) {
                pluralStringResource(R.plurals.settings_account_ended_waiting, waiting, waiting)
            } else {
                stringResource(R.string.settings_account_ended)
            }
        val state = NeoRowState(stringResource(R.string.settings_account_sign_in_again), colors.warning)
        return ServiceLook(detail, state, connected = true, trouble)
    }
    val detail =
        when (service) {
            Service.ANILIST -> R.string.settings_account_anilist_no_answer
            Service.MAL -> R.string.settings_account_mal_no_answer
            Service.DISCORD -> R.string.settings_account_discord_no_answer
        }
    val state = NeoRowState(stringResource(R.string.settings_account_try_again), colors.error)
    return ServiceLook(stringResource(detail), state, connected = true, trouble)
}

/** How [service] stands, or null while that's still being read. */
@Composable
private fun AccountSettings.look(service: Service): ServiceLook? {
    val name =
        when (service) {
            Service.ANILIST -> profile?.name
            Service.MAL -> malUser
            Service.DISCORD -> (discord ?: return null).let { (it as? TvDiscord.Connected)?.profile?.username }
        }
    val colors = NeoTheme.colors
    if (name != null) {
        trouble(service)?.let { return troubleLook(service, it) }
        val does =
            when (service) {
                Service.ANILIST -> R.string.settings_account_anilist_does
                Service.MAL -> R.string.settings_account_mal_does
                Service.DISCORD -> R.string.settings_account_discord_does
            }
        val state = NeoRowState(stringResource(R.string.settings_account_connected), colors.good)
        return ServiceLook(stringResource(R.string.settings_account_detail, name, stringResource(does)), state, connected = true)
    }
    val ended = service == Service.DISCORD && (discord as? TvDiscord.NotConnected)?.endedByDiscord == true
    return if (ended) {
        ServiceLook(
            stringResource(R.string.settings_account_discord_ended),
            NeoRowState(stringResource(R.string.settings_account_connect_again), colors.warning),
            connected = false,
        )
    } else {
        ServiceLook(
            stringResource(R.string.settings_account_connect_from_phone),
            NeoRowState(stringResource(R.string.settings_account_not_connected), colors.textSecondary),
            connected = false,
        )
    }
}

@Composable
private fun ServiceLogo(
    service: Service,
    size: Dp,
    modifier: Modifier = Modifier,
) = Image(painterResource(service.logo), contentDescription = null, modifier = modifier.size(size))

/** Sign in with AniList, in place of the accounts while there are none. */
@Composable
private fun SignedOut(
    onSignIn: () -> Unit,
    focus: FocusRequester,
    category: FocusRequester,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Column(Modifier.width(SignedOutWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ServiceLogo(Service.ANILIST, SignedOutLogo, Modifier.testTag(SIGN_IN_LOGO_TAG))
        Text(stringResource(R.string.settings_account_signed_out_title), style = typography.headline, color = colors.textPrimary)
        Text(stringResource(R.string.settings_account_signed_out_intro), style = typography.bodyLarge, color = colors.textSecondary)
        NeoButton(
            stringResource(R.string.settings_account_sign_in),
            onClick = onSignIn,
            icon = NeoIcons.Phone,
            modifier =
                Modifier
                    .padding(top = 6.dp)
                    .focusProperties { left = category }
                    .focusRequester(focus)
                    .remembersFocus(SIGN_IN_ENTRY_TAG)
                    .testTag(SIGN_IN_ENTRY_TAG),
        )
        Text(stringResource(R.string.settings_account_signed_out_note), style = typography.caption, color = colors.textTertiary)
    }
}

/** What the accounts open over the screen: what can be done with one, how to connect one, and asking before one goes. */
@Composable
internal fun BoxScope.AccountPanels(
    account: AccountSettings,
    ui: AccountUi,
) {
    SlidingPanel(ui.open) { service, active, motion ->
        val look = account.look(service)
        ServicePanel(
            service,
            look?.detail,
            look?.trouble,
            active,
            onTryAgain = {
                ui.open = null
                ui.focusNext = service
                account.onTryAgain(service)
            },
            onSignIn = {
                ui.open = null
                ui.focusNext = service
                account.onSignIn()
            },
            onLeave = {
                ui.open = null
                ui.asking = service
            },
            onClose = {
                ui.open = null
                ui.focusNext = service
            },
            modifier = motion,
        )
    }
    SlidingPanel(ui.connecting) { service, active, _ ->
        ConnectDialog(service, active) {
            ui.connecting = null
            ui.focusNext = service
        }
    }
    SlidingPanel(ui.asking) { service, active, _ ->
        LeaveDialog(
            service,
            active,
            onStay = {
                ui.asking = null
                ui.focusNext = service
            },
            onLeave = {
                ui.asking = null
                ui.focusNext = service
                when (service) {
                    Service.ANILIST -> account.onSignOut()
                    Service.MAL -> account.onRemoveMal()
                    Service.DISCORD -> account.onDisconnectDiscord()
                }
            },
        )
    }
}

/**
 * One account: AniList can be signed in to again, as someone else too, and each can be signed out of or disconnected. One
 * that didn't answer can be tried again first.
 */
@Composable
private fun BoxScope.ServicePanel(
    service: Service,
    detail: String?,
    trouble: Trouble?,
    active: Boolean,
    onTryAgain: () -> Unit,
    onSignIn: () -> Unit,
    onLeave: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val title = stringResource(service.title)
    SidePanel(title, active, onClose, modifier) {
        PanelHeading(title, detail)
        val noAnswer = trouble == Trouble.NO_ANSWER
        val firstWhenFine = if (noAnswer) Modifier else Modifier.focusRequester(first)
        if (noAnswer) {
            NeoOptionRow(
                stringResource(R.string.settings_account_try_again),
                onTryAgain,
                Modifier.focusRequester(first).testTag(TRY_AGAIN_TAG),
                icon = NeoIcons.Reset,
            )
        }
        if (service == Service.ANILIST) {
            val ended = trouble == Trouble.SIGN_IN_ENDED
            NeoOptionRow(
                stringResource(if (ended) R.string.settings_account_sign_in_again else R.string.settings_account_sign_in),
                onSignIn,
                firstWhenFine.testTag(SIGN_IN_ENTRY_TAG),
                help = stringResource(R.string.settings_account_sign_in_help),
                icon = NeoIcons.Phone,
            )
            NeoOptionRow(
                stringResource(R.string.settings_account_sign_out),
                onLeave,
                Modifier.testTag(SIGN_OUT_TAG),
                icon = NeoIcons.SignOut,
            )
        } else {
            val mal = service == Service.MAL
            NeoOptionRow(
                stringResource(if (mal) R.string.settings_account_mal_remove else R.string.settings_account_discord_disconnect),
                onLeave,
                firstWhenFine.testTag(if (mal) MAL_REMOVE_TAG else DISCORD_DISCONNECT_TAG),
                icon = NeoIcons.SignOut,
            )
        }
    }
}

/** How to connect [service], as only the phone can. Done and Back close it. */
@Composable
private fun BoxScope.ConnectDialog(
    service: Service,
    active: Boolean,
    onClose: () -> Unit,
) {
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { done.requestFocus() }
    BackHandler(enabled = active, onBack = onClose)
    NeoDialog(
        stringResource(R.string.settings_account_connect_title, stringResource(service.title)),
        Modifier
            .testTag(CONNECT_DIALOG_TAG)
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .focusGroup(),
        body =
            stringResource(
                if (service ==
                    Service.MAL
                ) {
                    R.string.settings_account_mal_connect
                } else {
                    R.string.settings_account_discord_connect
                },
            ),
        icon = NeoIcons.Phone,
    ) {
        NeoDialogButtons(Modifier.padding(top = NeoTheme.dimensions.space3)) {
            NeoButton(stringResource(R.string.about_code_done), onClick = onClose, modifier = Modifier.focusRequester(done))
        }
    }
}

/** Asks before [service] is signed out of or disconnected, with staying focused first. Back stays. */
@Composable
private fun BoxScope.LeaveDialog(
    service: Service,
    active: Boolean,
    onStay: () -> Unit,
    onLeave: () -> Unit,
) {
    val text =
        when (service) {
            Service.ANILIST -> {
                LeaveText(
                    R.string.settings_account_sign_out_title,
                    R.string.settings_account_sign_out_body,
                    R.string.settings_account_stay,
                    R.string.settings_account_sign_out,
                    SIGN_OUT_DIALOG_TAG,
                )
            }

            Service.MAL -> {
                LeaveText(
                    R.string.settings_account_mal_remove_title,
                    R.string.settings_account_mal_remove_body,
                    R.string.settings_account_mal_keep,
                    R.string.settings_account_mal_remove,
                    MAL_REMOVE_DIALOG_TAG,
                )
            }

            Service.DISCORD -> {
                LeaveText(
                    R.string.settings_account_discord_disconnect_title,
                    R.string.settings_account_discord_disconnect_body,
                    R.string.settings_account_discord_stay,
                    R.string.settings_account_discord_disconnect_confirm,
                    DISCORD_DISCONNECT_DIALOG_TAG,
                )
            }
        }
    ConfirmDialog(
        title = stringResource(text.title),
        body = stringResource(text.body),
        stay = stringResource(text.stay),
        go = stringResource(text.leave),
        active = active,
        onStay = onStay,
        onGo = onLeave,
        tag = text.tag,
        icon = NeoIcons.SignOut,
        goIcon = NeoIcons.SignOut,
    )
}

private class LeaveText(
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
    @param:StringRes val stay: Int,
    @param:StringRes val leave: Int,
    val tag: String,
)

/**
 * A question in the middle of the dimmed screen: an [icon], [title] and [body], with [stay] focused first and [go] beside
 * it. Focus stays in it, and Back is [stay], while it's [active].
 */
@Composable
internal fun BoxScope.ConfirmDialog(
    title: String,
    body: String,
    stay: String,
    go: String,
    active: Boolean,
    onStay: () -> Unit,
    onGo: () -> Unit,
    tag: String,
    icon: ImageVector? = null,
    goIcon: ImageVector? = null,
    iconTint: Color = Color.Unspecified,
) {
    BackHandler(enabled = active, onBack = onStay)
    NeoDialog(
        title,
        Modifier
            .testTag(tag)
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .focusGroup(),
        body = body,
        icon = icon,
        iconTint = iconTint,
    ) { NeoConfirmButtons(stay, onStay, go, onGo, Modifier.padding(top = NeoTheme.dimensions.space3), goIcon) }
}

private val SignedOutWidth = 440.dp
private val SignedOutLogo = 56.dp
