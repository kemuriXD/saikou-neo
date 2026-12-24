package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.pairing.TvDiscord
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.signin.ProfileAvatar
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoConfirmButtons
import ani.saikou.neo.tv.ui.NeoDialogButton
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.remembersFocus

/**
 * Settings > Account: the AniList [profile] this TV is signed in to, or null. [onSignIn] opens Sign in, and
 * [onSignOut] forgets the account on this TV once the user says so. [malUser] is the MyAnimeList user the TV mirrors to
 * (ADR 0082), or null, and [onRemoveMal] forgets it once the user says so. [discord] is Discord on this TV (ADR 0045),
 * or null until it's read, and [onDisconnectDiscord] disconnects it once the user says so.
 */
data class AccountSettings(
    val profile: AniListProfile? = null,
    val onSignIn: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    val malUser: String? = null,
    val onRemoveMal: () -> Unit = {},
    val discord: TvDiscord? = null,
    val onDisconnectDiscord: () -> Unit = {},
)

internal const val SIGN_IN_ENTRY_TAG = "settings-sign-in"
internal const val SIGN_IN_LOGO_TAG = "settings-sign-in-logo"
internal const val SIGN_OUT_TAG = "settings-sign-out"
internal const val SIGN_OUT_DIALOG_TAG = "settings-sign-out-dialog"
internal const val MAL_REMOVE_TAG = "settings-mal-remove"
internal const val MAL_REMOVE_DIALOG_TAG = "settings-mal-remove-dialog"
internal const val DISCORD_DISCONNECT_TAG = "settings-discord-disconnect"
internal const val DISCORD_DISCONNECT_DIALOG_TAG = "settings-discord-disconnect-dialog"
internal const val DISCORD_ENDED_TAG = "settings-discord-ended"

/** Where focus goes in Account, and whether Sign out, Remove MyAnimeList or Disconnect Discord is asking. */
internal class AccountUi {
    val signIn = FocusRequester()
    val signOut = FocusRequester()
    val removeMal = FocusRequester()
    val disconnectDiscord = FocusRequester()
    var asking by mutableStateOf(false)
    var askingMal by mutableStateOf(false)
    var askingDiscord by mutableStateOf(false)

    /** Where focus goes once a dialog closes: Sign in after signing out, back to the pill after staying. */
    var focusNext by mutableStateOf<FocusRequester?>(null)
}

/**
 * Laid out like Sources. Signed out, it's the empty look: an icon, a line on signing in, and Sign in with your phone as
 * a button with AniList's mark. Signed in, Sign in with your phone sits on top, as Add a source does, then the account
 * with Sign out where a source has Remove. Left goes back to [category].
 */
@Composable
internal fun AccountPane(
    account: AccountSettings,
    ui: AccountUi,
    category: FocusRequester,
) {
    val colors = NeoTheme.colors
    val profile = account.profile
    val signedOut = profile == null
    LaunchedEffect(ui.focusNext, profile, account.malUser, account.discord) {
        ui.focusNext?.requestFocus()
        ui.focusNext = null
    }
    val toCategory = Modifier.focusProperties { left = category }
    // One column for both looks, so Sign in stays the same node and takes focus once the account goes.
    Column(
        if (signedOut) Modifier.fillMaxWidth().height(EmptyHeight) else Modifier,
        verticalArrangement = if (signedOut) Arrangement.spacedBy(16.dp, Alignment.CenterVertically) else Arrangement.spacedBy(12.dp),
        horizontalAlignment = if (signedOut) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        if (signedOut) {
            EmptyHeader(NeoIcons.Person, R.string.settings_account_signed_out_title, R.string.settings_account_signed_out_intro)
        } else {
            Text(stringResource(R.string.settings_account_intro), style = Body, color = colors.textMuted)
        }
        WideRow(
            onClick = account.onSignIn,
            height = if (signedOut) ButtonHeight else AccountRowHeight,
            container = if (signedOut) colors.fillTonal else colors.surfaceRaised,
            modifier =
                toCategory
                    .testTag(SIGN_IN_ENTRY_TAG)
                    .focusRequester(ui.signIn)
                    .remembersFocus(SIGN_IN_ENTRY_TAG)
                    .padding(top = if (signedOut) 4.dp else 0.dp),
            button = signedOut,
        ) {
            if (signedOut) {
                Image(
                    painterResource(R.drawable.ic_anilist_tile),
                    contentDescription = null,
                    modifier = Modifier.testTag(SIGN_IN_LOGO_TAG).size(20.dp),
                )
                Text(stringResource(R.string.settings_account_sign_in), style = RowTitle.copy(fontSize = 16.sp))
            } else {
                Icon(NeoIcons.Phone, contentDescription = null, modifier = Modifier.size(22.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.settings_account_sign_in), style = RowTitle)
                    Text(
                        stringResource(R.string.settings_account_sign_in_help),
                        style = Small,
                        color = LocalContentColor.current.copy(alpha = 0.72f),
                    )
                }
            }
        }
        if (profile == null) {
            EmptyNote(R.string.settings_account_signed_out_note)
        } else {
            Text(
                stringResource(R.string.settings_account_signed_in).uppercase(),
                style = Overline,
                color = colors.textFaint,
                modifier = Modifier.padding(top = 4.dp),
            )
            SignedInRow(
                profile,
                stringResource(R.string.settings_account_from_phone),
                stringResource(R.string.settings_account_sign_out),
                SIGN_OUT_TAG,
                onPill = { ui.asking = true },
                pillFocus = ui.signOut,
                category = category,
            )
            MalSection(account.malUser, onRemove = { ui.askingMal = true }, pillFocus = ui.removeMal, category = category)
            account.discord?.let { discord ->
                DiscordSection(discord, onDisconnect = { ui.askingDiscord = true }, pillFocus = ui.disconnectDiscord, category = category)
            }
        }
    }
}

/**
 * MyAnimeList under the account (ADR 0082): who the TV mirrors to with Remove MyAnimeList, or how to connect it from
 * the phone, as only the phone can.
 */
@Composable
private fun MalSection(
    malUser: String?,
    onRemove: () -> Unit,
    pillFocus: FocusRequester,
    category: FocusRequester,
) {
    Text(
        stringResource(R.string.settings_account_mal).uppercase(),
        style = Overline,
        color = NeoTheme.colors.textFaint,
        modifier = Modifier.padding(top = 4.dp),
    )
    if (malUser == null) {
        Text(stringResource(R.string.settings_account_mal_none), style = Body, color = NeoTheme.colors.textMuted)
    } else {
        SignedInRow(
            AniListProfile(0, malUser, null),
            stringResource(R.string.settings_account_mal_from_phone),
            stringResource(R.string.settings_account_mal_remove),
            MAL_REMOVE_TAG,
            onPill = onRemove,
            pillFocus = pillFocus,
            category = category,
        )
    }
}

/**
 * Discord after MyAnimeList (ADR 0045): who's connected with Disconnect Discord, or where to connect on the phone, as only
 * the phone can. When Discord ended the grant, a warning line says so first.
 */
@Composable
private fun DiscordSection(
    discord: TvDiscord,
    onDisconnect: () -> Unit,
    pillFocus: FocusRequester,
    category: FocusRequester,
) {
    val colors = NeoTheme.colors
    Text(
        stringResource(R.string.settings_account_discord).uppercase(),
        style = Overline,
        color = colors.textFaint,
        modifier = Modifier.padding(top = 4.dp),
    )
    when (discord) {
        is TvDiscord.Connected -> {
            SignedInRow(
                AniListProfile(0, discord.profile.username, siteUrl = null, avatarUrl = discord.profile.avatarUrl),
                stringResource(R.string.settings_account_discord_from_phone),
                stringResource(R.string.settings_account_discord_disconnect),
                DISCORD_DISCONNECT_TAG,
                onPill = onDisconnect,
                pillFocus = pillFocus,
                category = category,
            )
        }

        is TvDiscord.NotConnected -> {
            if (discord.endedByDiscord) {
                Row(
                    Modifier.testTag(DISCORD_ENDED_TAG),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NeoIcons.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(14.dp))
                    Text(stringResource(R.string.settings_account_discord_ended), style = Small, color = colors.textMuted)
                }
            }
            Text(
                stringResource(
                    if (discord.endedByDiscord) R.string.settings_account_discord_ended_again else R.string.settings_account_discord_none,
                ),
                style = Body,
                color = colors.textMuted,
            )
        }
    }
}

/**
 * An account: its picture or initial, name, and [detail] on how it got here, with a [pill] at the end. MyAnimeList has
 * no picture, so its row shows the initial. Left from the pill goes to [category].
 */
@Composable
private fun SignedInRow(
    profile: AniListProfile,
    detail: String,
    pill: String,
    pillTag: String,
    onPill: () -> Unit,
    pillFocus: FocusRequester,
    category: FocusRequester,
) {
    val colors = NeoTheme.colors
    var focused by remember { mutableStateOf(false) }
    val lift by animateColorAsState(if (focused) colors.surfaceRaised else colors.surface, label = "row")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SignedInRowHeight)
            .background(lift, RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .onFocusChanged { focused = it.hasFocus },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileAvatar(profile, 40.dp, NeoTheme.typography.label)
        Column(Modifier.weight(1f).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(profile.name, style = RowTitle, color = colors.paper, maxLines = 1)
            Text(detail, style = Small, color = colors.textMuted)
        }
        RowPill(
            pill,
            NeoIcons.SignOut,
            "${profile.name}, $detail. $pill",
            onPill,
            Modifier
                .focusProperties { left = category }
                .focusRequester(pillFocus)
                .testTag(pillTag),
        )
    }
}

/**
 * Sign out on this TV? In the middle of the dimmed screen, with Stay signed in focused first. Focus stays in it, and
 * Back stays signed in, while it's [active].
 */
@Composable
internal fun BoxScope.SignOutDialog(
    active: Boolean,
    onStay: () -> Unit,
    onSignOut: () -> Unit,
) {
    ConfirmDialog(
        title = stringResource(R.string.settings_account_sign_out_title),
        body = stringResource(R.string.settings_account_sign_out_body),
        stay = stringResource(R.string.settings_account_stay),
        go = stringResource(R.string.settings_account_sign_out),
        active = active,
        onStay = onStay,
        onGo = onSignOut,
        tag = SIGN_OUT_DIALOG_TAG,
    )
}

/** Remove MyAnimeList? Like Sign out, with Keep MyAnimeList focused first, and Back keeps it. */
@Composable
internal fun BoxScope.RemoveMalDialog(
    active: Boolean,
    onKeep: () -> Unit,
    onRemove: () -> Unit,
) {
    ConfirmDialog(
        title = stringResource(R.string.settings_account_mal_remove_title),
        body = stringResource(R.string.settings_account_mal_remove_body),
        stay = stringResource(R.string.settings_account_mal_keep),
        go = stringResource(R.string.settings_account_mal_remove),
        active = active,
        onStay = onKeep,
        onGo = onRemove,
        tag = MAL_REMOVE_DIALOG_TAG,
    )
}

/** Disconnect Discord? Like Sign out, with Stay connected focused first, and Back stays connected. */
@Composable
internal fun BoxScope.DisconnectDiscordDialog(
    active: Boolean,
    onStay: () -> Unit,
    onDisconnect: () -> Unit,
) {
    ConfirmDialog(
        title = stringResource(R.string.settings_account_discord_disconnect_title),
        body = stringResource(R.string.settings_account_discord_disconnect_body),
        stay = stringResource(R.string.settings_account_discord_stay),
        go = stringResource(R.string.settings_account_discord_disconnect_confirm),
        active = active,
        onStay = onStay,
        onGo = onDisconnect,
        tag = DISCORD_DISCONNECT_DIALOG_TAG,
    )
}

/**
 * A question in the middle of the dimmed screen, [title] then [body], with [stay] focused first and [go] under it. Focus
 * stays in it, and Back is [stay], while it's [active].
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
) {
    BackHandler(enabled = active, onBack = onStay)
    val colors = NeoTheme.colors
    Box(Modifier.fillMaxSize().background(colors.scrimPlayer.copy(alpha = DIALOG_SCRIM_ALPHA)))
    Column(
        Modifier
            .align(Alignment.Center)
            .testTag(tag)
            .width(DialogWidth)
            .background(colors.surface, RoundedCornerShape(20.dp))
            .padding(24.dp)
            .semantics { paneTitle = title }
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // A title can carry a name from another device, so it never runs past two lines.
        Text(title, style = PaneTitle, color = colors.paper, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(body, style = Body, color = colors.textMuted)
        NeoConfirmButtons(stay, onStay, go, onGo, Modifier.padding(top = 6.dp))
    }
}

// From the design: the Sign in row is 60 dp like Add a source, the account 68 dp like a source; the dialog is 420 dp.
private val AccountRowHeight = 60.dp
private val SignedInRowHeight = 68.dp
private val DialogWidth = 420.dp
internal const val DIALOG_SCRIM_ALPHA = 0.55f
