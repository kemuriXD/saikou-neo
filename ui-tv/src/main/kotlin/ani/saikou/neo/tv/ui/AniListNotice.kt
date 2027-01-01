package ani.saikou.neo.tv.ui

import android.graphics.Rect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.account.NoticeChange
import ani.saikou.neo.shared.account.Service
import ani.saikou.neo.shared.account.ShownNotice
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.unlessMovingLess
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import android.view.KeyEvent as AndroidKeyEvent

internal const val NOTICE_TAG = "anilist-notice"
internal const val NOTICE_UNDO_TAG = "anilist-notice-undo"

/** What the notice's Undo does, and how Up next's Undo tells the notice it has real focus, so it stays. */
internal data class NoticeActions(
    val onUndo: () -> Unit = {},
    val onUndoFocused: (Boolean) -> Unit = {},
)

/**
 * Undo over every screen but the player. It never takes real focus, so focus can't get lost in the screen under it on
 * the way back. While Undo shows focused, the app hands every key here first: OK presses Undo, and any D-pad key or Back
 * only takes the focus off Undo, leaving focus where it was on the screen. Showing focused doesn't keep the notice up.
 */
@Stable
internal class NoticeKeys {
    var focused by mutableStateOf(false)
        internal set

    internal var onUndo: () -> Unit = {}

    /** True when the key was Undo's. */
    fun onKey(event: KeyEvent): Boolean {
        if (!focused) return false
        val down = event.type == KeyEventType.KeyDown
        when (event.nativeKeyEvent.keyCode) {
            AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (!down) {
                    focused = false
                    onUndo()
                }
            }

            // Back acts as it lifts, so the press doesn't go on to the screen.
            AndroidKeyEvent.KEYCODE_BACK -> {
                if (!down) focused = false
            }

            AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN, AndroidKeyEvent.KEYCODE_DPAD_LEFT,
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
            -> {
                if (down) focused = false
            }

            else -> {
                return false
            }
        }
        return true
    }
}

/**
 * Says what the TV just changed on AniList, with Undo. Once Undo has failed there's no Undo, just the warning. Up next
 * gives Undo real focus through [undo] and keeps the notice in its [corner]. Elsewhere [undoFocused] only draws it
 * focused, for [NoticeKeys].
 */
@Composable
internal fun BoxScope.AniListNotice(
    shown: ShownNotice,
    actions: NoticeActions,
    undo: FocusRequester?,
    modifier: Modifier = Modifier,
    undoFocused: Boolean = false,
    corner: Alignment? = null,
) {
    val (title, detail) = words(shown)
    val change = shown.notice.change
    val look =
        when {
            shown.failed || change is NoticeChange.NotSaved || change == NoticeChange.Refused -> NoticeLook.Warning
            change is NoticeChange.SavedForLater -> NoticeLook.Later
            change is NoticeChange.CatchingUp -> NoticeLook.Sending
            else -> NoticeLook.Done(shown.notice.coverImageUrl)
        }
    NoticeCard(look, title, detail, shown.canUndo, actions, undo, NOTICE_TAG, modifier, undoFocused, corner)
}

/** What a notice shows before its words. */
internal sealed interface NoticeLook {
    /** Something changed: the show's [picture], or a tick without one. */
    data class Done(
        val picture: String? = null,
    ) : NoticeLook

    data object Sending : NoticeLook

    data object Later : NoticeLook

    data object Warning : NoticeLook
}

/**
 * The card of every notice: how it [look]s, what changed and Undo when [canUndo]. It sits at the top right, or at the
 * bottom right while what has focus is under it, so it never covers that. Given a [corner], it stays there instead. Past
 * reports uses it for a deleted report too. [undo] gives Undo real focus; without it, [undoFocused] only draws it
 * focused, for [NoticeKeys].
 */
@Composable
internal fun BoxScope.NoticeCard(
    look: NoticeLook,
    title: String,
    detail: String,
    canUndo: Boolean,
    actions: NoticeActions,
    undo: FocusRequester?,
    tag: String,
    modifier: Modifier = Modifier,
    undoFocused: Boolean = false,
    corner: Alignment? = null,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    var size by remember { mutableStateOf(IntSize.Zero) }
    val place = corner ?: clearOfFocus(size)
    val shape = RoundedCornerShape(NeoTheme.dimensions.radiusXl)
    Row(
        modifier
            .align(place)
            .padding(start = NoticeStart, top = NoticeTop, end = NoticeEnd, bottom = NoticeBottom)
            .onSizeChanged { size = it }
            .background(colors.panel.copy(alpha = NOTICE_ALPHA), shape)
            .border(1.dp, colors.lineSoft, shape)
            .testTag(tag)
            .padding(start = NoticePadding, end = if (canUndo) NoticePadding else 20.dp)
            .heightIn(min = if (canUndo) NoticeWithUndoHeight else NoticeHeight),
        horizontalArrangement = Arrangement.spacedBy(NoticePadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NoticePicture(look)
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!canUndo) return@Row
        val label = stringResource(R.string.notice_undo)
        if (undo != null) {
            NeoButton(
                label,
                actions.onUndo,
                Modifier
                    .focusRequester(undo)
                    .onFocusChanged { actions.onUndoFocused(it.isFocused) }
                    .testTag(NOTICE_UNDO_TAG),
                icon = NeoIcons.Undo,
            )
        } else {
            // Drawn as the focused button looks, without taking focus.
            val content = if (undoFocused) colors.focusText else colors.textPrimary
            Row(
                Modifier
                    .semantics { selected = undoFocused }
                    .testTag(NOTICE_UNDO_TAG)
                    .scale(if (undoFocused) NeoTheme.dimensions.focusScale else 1f)
                    .height(44.dp)
                    .background(if (undoFocused) colors.focusFill else colors.glassMid, CircleShape)
                    .padding(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NeoIcons.Undo, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                Text(label, style = typography.labelLarge, color = content)
            }
        }
    }
}

private val NoticeTop = 32.dp
private val NoticeEnd = 30.dp
private val NoticeBottom = 27.dp
private val NoticeStart = 48.dp
private val NoticePadding = 14.dp
private val NoticeHeight = 68.dp
private val NoticeWithUndoHeight = 72.dp
private val NoticePictureSize = 46.dp
private val NoticeTileSize = 40.dp
private const val NOTICE_ALPHA = 0.9f

// How often the place is checked against what has focus, which Compose has no event for.
private const val PLACE_CHECK_MILLIS = 100L

@Composable
private fun NoticePicture(look: NoticeLook) {
    val colors = NeoTheme.colors
    val shape = RoundedCornerShape(NeoTheme.dimensions.radiusMd)
    val picture = (look as? NoticeLook.Done)?.picture
    if (picture != null) {
        AsyncImage(
            picture,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.size(NoticePictureSize).clip(shape).background(colors.bgHigh),
        )
        return
    }
    val icon =
        when (look) {
            is NoticeLook.Done -> NeoIcons.Tick
            NoticeLook.Sending -> NeoIcons.Reset
            NoticeLook.Later -> NeoIcons.Waiting
            NoticeLook.Warning -> NeoIcons.Warning
        }
    val accent = look is NoticeLook.Done || look == NoticeLook.Sending
    Box(
        Modifier.size(NoticeTileSize).background(if (accent) colors.accentSoft else colors.glassMid, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (accent) colors.accentText else colors.warning, modifier = Modifier.size(20.dp))
    }
}

/** The top right corner, or the bottom right one while a notice of [size] would cover what has focus there. */
@Composable
private fun clearOfFocus(size: IntSize): Alignment {
    val view = LocalView.current
    val density = LocalDensity.current
    var low by remember { mutableStateOf(false) }
    LaunchedEffect(size) {
        if (size == IntSize.Zero) return@LaunchedEffect
        val focused = Rect()
        while (true) {
            // Compose gives the bounds of what has focus inside it, or the whole view's without any.
            view.getFocusedRect(focused)
            low =
                with(density) {
                    noticeGoesLow(
                        focused,
                        IntSize(view.width, view.height),
                        size,
                        NoticeTop.roundToPx(),
                        NoticeEnd.roundToPx(),
                        NoticeBottom.roundToPx(),
                    )
                }
            delay(PLACE_CHECK_MILLIS)
        }
    }
    return if (low) Alignment.BottomEnd else Alignment.TopEnd
}

/**
 * True when a notice of [size] at the top right of a [screen] would cover [focused], and at the bottom right it wouldn't.
 * [top], [end] and [bottom] are how far it sits from the edges.
 */
internal fun noticeGoesLow(
    focused: Rect,
    screen: IntSize,
    size: IntSize,
    top: Int,
    end: Int,
    bottom: Int,
): Boolean {
    val left = screen.width - end - size.width
    val right = screen.width - end
    val lowTop = screen.height - bottom - size.height
    val high = Rect.intersects(focused, Rect(left, top, right, top + size.height))
    return high && !Rect.intersects(focused, Rect(left, lowTop, right, lowTop + size.height))
}

/**
 * The notice over every screen but the player, where Up next shows it. Undo shows focused as it comes, and [keys] takes
 * the remote's keys while it is. The notice still goes on its own time, and the keys go back to the screen with it
 * (#501). It has a box of its own, so a parent that stretches its children, like the app's
 * Surface, doesn't stretch the notice.
 */
@Composable
internal fun NoticeOverScreens(
    shown: ShownNotice?,
    actions: NoticeActions,
    keys: NoticeKeys,
) {
    keys.onUndo = actions.onUndo
    val canUndo = shown?.canUndo == true
    LaunchedEffect(shown?.notice, canUndo) { keys.focused = canUndo }
    DisposableEffect(keys) { onDispose { keys.focused = false } }
    NoticeDrop(shown) { AniListNotice(it, actions, undo = null, undoFocused = keys.focused) }
}

/** Drops a notice in from a little above its place, and fades it out once [shown] is null. */
@Composable
internal fun <T : Any> NoticeDrop(
    shown: T?,
    content: @Composable BoxScope.(T) -> Unit,
) {
    val dimensions = NeoTheme.dimensions
    // What to draw while it goes.
    var last by remember { mutableStateOf(shown) }
    if (shown != null && shown != last) last = shown
    val distance = DROP.unlessMovingLess()
    val drop = with(LocalDensity.current) { distance.roundToPx() }
    AnimatedVisibility(
        visible = shown != null,
        enter =
            fadeIn(tween(DROP_MILLIS, easing = dimensions.easeStandard)) +
                slideInVertically(tween(DROP_MILLIS, easing = dimensions.easeStandard)) { -drop },
        exit = fadeOut(tween(dimensions.durationPanelOutMillis, easing = dimensions.easeExit)),
    ) {
        Box(Modifier.fillMaxSize()) { last?.let { content(it) } }
    }
}

private val DROP = 16.dp
private const val DROP_MILLIS = 220

@Composable
private fun words(shown: ShownNotice): Pair<String, String> {
    val notice = shown.notice
    val show = notice.title?.displayTitle()?.ifBlank { null } ?: stringResource(R.string.notice_this_show)
    if (shown.failed) return stringResource(R.string.notice_couldnt_undo, show) to stringResource(R.string.notice_couldnt_undo_why)
    val before = notice.before
    return when (val change = notice.change) {
        // A mark from Details that went back (#512).
        is NoticeChange.NotSaved -> {
            val title = if (change.watched) R.string.notice_not_marked_watched else R.string.notice_not_marked_unwatched
            stringResource(title, show, change.episode) to stringResource(R.string.notice_not_saved_why)
        }

        is NoticeChange.SavedForLater -> {
            val episode = change.pending.episode
            val title =
                if (episode != null) {
                    stringResource(R.string.notice_saved_for_later, show, episode)
                } else {
                    stringResource(R.string.notice_change_saved_for_later, show)
                }
            title to stringResource(R.string.notice_sent_when_online)
        }

        NoticeChange.Refused -> {
            stringResource(R.string.notice_refused, show) to stringResource(R.string.notice_refused_why)
        }

        is NoticeChange.CatchingUp -> {
            val service = stringResource(if (change.service == Service.ANILIST) R.string.rating_anilist else R.string.rating_mal)
            pluralStringResource(R.plurals.notice_catching_up, change.count, service, change.count) to
                stringResource(R.string.notice_catching_up_detail)
        }

        NoticeChange.Removed -> {
            stringResource(R.string.notice_off_your_list, show) to
                (before?.let { stringResource(R.string.notice_it_was_status, statusName(it.status), it.progress) } ?: "")
        }

        is NoticeChange.Updated -> {
            // An episode that changed the status, such as one starting a rewatch, names the new status too.
            val title =
                when {
                    !change.byEpisode || change.status == ListStatus.COMPLETED -> {
                        stringResource(R.string.notice_status_on_anilist, show, statusName(change.status))
                    }

                    before?.status != change.status -> {
                        stringResource(R.string.notice_status_episode_on_anilist, show, statusName(change.status), change.progress)
                    }

                    else -> {
                        stringResource(R.string.notice_episode_on_anilist, show, change.progress)
                    }
                }
            val detail =
                when {
                    before == null -> {
                        stringResource(R.string.notice_wasnt_on_your_list)
                    }

                    !change.byEpisode -> {
                        stringResource(R.string.notice_it_was, statusName(before.status))
                    }

                    before.status != change.status -> {
                        stringResource(
                            R.string.notice_it_was_status,
                            statusName(before.status),
                            before.progress,
                        )
                    }

                    else -> {
                        stringResource(R.string.notice_it_was_episode, before.progress)
                    }
                }
            title to detail
        }
    }
}
