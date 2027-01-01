package ani.saikou.neo.tv.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.SelectableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.signin.ProfileAvatar
import ani.saikou.neo.tv.theme.NeoTheme

internal const val RAIL_TAG = "rail"
internal const val RAIL_SCRIM_TAG = "rail-scrim"
internal const val RAIL_LOGO_TAG = "rail-logo"
internal const val RAIL_AVATAR_TAG = "rail-avatar"
internal const val RAIL_AVATAR_ICON_TAG = "rail-avatar-icon"

internal fun railTag(section: Section) = "rail-${section.name.lowercase()}"

/** The parts of the app the rail moves between, top to bottom. The profile, which holds the library, shows a picture. */
enum class Section(
    @param:StringRes val label: Int,
) {
    SEARCH(R.string.section_search),
    HOME(R.string.section_home),
    DISCOVER(R.string.section_discover),
    SCHEDULE(R.string.section_schedule),
    SETTINGS(R.string.section_settings),
    PROFILE(R.string.section_profile),
    ;

    val icon: ImageVector?
        get() =
            when (this) {
                SEARCH -> NeoIcons.Search
                HOME -> NeoIcons.Home
                DISCOVER -> NeoIcons.Discover
                SCHEDULE -> NeoIcons.Schedule
                SETTINGS -> NeoIcons.Settings
                PROFILE -> null
            }
}

// From the design: 88 dp of icons, opening to names over a shade 400 dp wide. The icons, logo and picture stay put as it
// opens. The logo is centred 47 dp down and the picture 50 dp up, with the sections centred between them.
val RailWidth = 88.dp
private val ShadeWidth = 400.dp
private val ItemStart = 16.dp
private val ItemSize = 44.dp
private val OpenItemWidth = 208.dp
private val OpenWidth = ItemStart + OpenItemWidth
private val ItemShape = RoundedCornerShape(15.dp)
private val ItemGap = 6.dp
private val ItemIcon = 20.dp
private val ItemPadding = 12.dp
private val LabelGap = 16.dp
private val PictureSize = 36.dp
private val PicturePadding = 4.dp
private val PictureGap = 12.dp
private val LogoTop = 25.dp
private val PictureBottom = 28.dp
private val LogoSize = 38.dp
private val NameGap = 10.dp
private val MarkWidth = 3.dp
private val MarkHeight = 20.dp
private val MarkShape = RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)
private const val DIM_ALPHA = 0.5f

// The names come in once the sidebar has started to open, and go at once.
private const val OPEN_MILLIS = 220
private const val LABEL_DELAY_MILLIS = 60

// Signed out: a soft grey circle with a person in it. Signed in, the AniList picture fills the circle.
private val PictureIcon = 18.dp

private val PlaceholderTop = 40.dp
private val PlaceholderGap = 6.dp

/**
 * The sidebar down the left of every screen but the player, with the [section] on show marked. Focus coming in lands on
 * that section and opens the sidebar, with names and the screen dimmed behind it. Selecting another section calls
 * [onSelect]. Right, Back or selecting [section] calls [onClose] to send focus back to the screen; from a page further in
 * than the section's [top] one, selecting it goes back to that page instead. Signed in, the profile shows the AniList
 * [profile]'s picture, and its name while open. When [hidden], nothing shows until it opens.
 */
@Composable
fun NeoRail(
    section: Section,
    onSelect: (Section) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    profile: AniListProfile? = null,
    top: Boolean = true,
    hidden: Boolean = false,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    var open by remember { mutableStateOf(false) }
    val marked = remember { FocusRequester() }
    // Back comes through the activity, not as a key, and is the sidebar's while it's open.
    BackHandler(enabled = open, onBack = onClose)
    val opened by animateFloatAsState(if (open) 1f else 0f, tween(OPEN_MILLIS, easing = dimensions.easeStandard))
    val named by animateFloatAsState(
        if (open) 1f else 0f,
        tween(OPEN_MILLIS - LABEL_DELAY_MILLIS, LABEL_DELAY_MILLIS, dimensions.easeStandard),
    )
    val itemWidth by animateDpAsState(if (open) OpenItemWidth else ItemSize, tween(OPEN_MILLIS, easing = dimensions.easeStandard))
    Box(Modifier.fillMaxSize()) {
        if (opened > 0f) {
            Box(
                Modifier
                    .testTag(RAIL_SCRIM_TAG)
                    .fillMaxSize()
                    .graphicsLayer { alpha = opened }
                    .background(colors.bgBase.copy(alpha = DIM_ALPHA)),
            )
            Box(
                Modifier
                    .width(ShadeWidth)
                    .fillMaxHeight()
                    .graphicsLayer { alpha = opened }
                    .background(
                        Brush.horizontalGradient(
                            0f to colors.bgBase,
                            0.62f to colors.bgBase.copy(alpha = 0.97f),
                            1f to colors.bgBase.copy(alpha = 0f),
                        ),
                    ),
            )
        }
        if (!hidden) {
            Box(
                Modifier
                    .width(RailWidth)
                    .fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(colors.bgBase.copy(alpha = 0.82f), colors.bgBase.copy(alpha = 0f)))),
            )
        }
        Column(
            Modifier
                .testTag(RAIL_TAG)
                .width(if (open) OpenWidth else RailWidth)
                .fillMaxHeight()
                // Only as wide as the sidebar: a focus group over the whole screen wouldn't be left of anything.
                .then(modifier)
                .graphicsLayer { alpha = if (hidden) opened else 1f }
                .onFocusChanged { open = it.hasFocus }
                .onPreviewKeyEvent {
                    if (it.key != Key.DirectionRight) return@onPreviewKeyEvent false
                    if (it.type == KeyEventType.KeyDown) onClose()
                    true
                }.focusProperties {
                    onEnter = { marked.requestFocus() }
                    // Up and Down stop at the ends.
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                            cancelFocusChange()
                        }
                    }
                }.focusGroup()
                .padding(top = LogoTop, bottom = PictureBottom),
        ) {
            Row(
                Modifier.padding(start = ItemStart).height(ItemSize),
                horizontalArrangement = Arrangement.spacedBy(NameGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(ItemSize), contentAlignment = Alignment.Center) {
                    Image(
                        painterResource(R.drawable.saikou_neo_mark),
                        contentDescription = null,
                        modifier = Modifier.testTag(RAIL_LOGO_TAG).size(LogoSize),
                    )
                }
                if (open) {
                    Text(
                        stringResource(R.string.app_name),
                        style = NeoTheme.typography.rowTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer { alpha = named },
                    )
                }
            }
            val item: @Composable (Section) -> Unit = {
                val selected = it == section
                RailItem(
                    section = it,
                    selected = selected,
                    open = open,
                    width = { itemWidth },
                    named = { named },
                    onClick = { if (selected && top) onClose() else onSelect(it) },
                    account = profile.takeIf { _ -> it == Section.PROFILE },
                    modifier = if (selected) Modifier.focusRequester(marked) else Modifier,
                )
            }
            Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                Section.entries.filter { it != Section.PROFILE }.forEach { item(it) }
            }
            Spacer(Modifier.weight(1f))
            item(Section.PROFILE)
        }
    }
}

/** One section: its icon, and its name while the sidebar is [open]. The one on show is filled, with the accent's mark at the edge. */
@Composable
private fun RailItem(
    section: Section,
    selected: Boolean,
    open: Boolean,
    width: () -> Dp,
    named: () -> Float,
    onClick: () -> Unit,
    account: AniListProfile?,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val name = account?.name ?: stringResource(section.label)
    Box(contentAlignment = Alignment.CenterStart) {
        if (selected) Box(Modifier.size(MarkWidth, MarkHeight).background(colors.accentFill, MarkShape))
        Surface(
            selected = selected,
            onClick = onClick,
            modifier =
                Modifier
                    .padding(start = ItemStart)
                    .testTag(railTag(section))
                    .then(modifier)
                    // Closed, only the icon shows, so TalkBack is told the name.
                    .then(if (open) Modifier else Modifier.semantics { contentDescription = name })
                    .width(width())
                    .height(ItemSize),
            shape = SelectableSurfaceDefaults.shape(ItemShape),
            colors =
                SelectableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    contentColor = colors.textSecondary,
                    focusedContainerColor = colors.focusFill,
                    focusedContentColor = colors.focusText,
                    pressedContainerColor = colors.focusFill,
                    pressedContentColor = colors.focusText,
                    selectedContainerColor = colors.glassHigh,
                    selectedContentColor = colors.textPrimary,
                    focusedSelectedContainerColor = colors.focusFill,
                    focusedSelectedContentColor = colors.focusText,
                    pressedSelectedContainerColor = colors.focusFill,
                    pressedSelectedContentColor = colors.focusText,
                ),
            // The names line up down the sidebar, so the focused one doesn't grow.
            scale = SelectableSurfaceDefaults.scale(focusedScale = 1f, focusedSelectedScale = 1f),
            glow = SelectableSurfaceDefaults.glow(focusedGlow = focusLift(), focusedSelectedGlow = focusLift()),
        ) {
            val icon = section.icon
            Row(
                Modifier.fillMaxSize().padding(start = if (icon == null) PicturePadding else ItemPadding),
                horizontalArrangement = Arrangement.spacedBy(if (icon == null) PictureGap else LabelGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    icon != null -> {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(ItemIcon))
                    }

                    account != null -> {
                        Box(
                            Modifier.testTag(RAIL_AVATAR_TAG),
                        ) { ProfileAvatar(account, PictureSize, NeoTheme.typography.rowTitle) }
                    }

                    else -> {
                        NoPicture()
                    }
                }
                if (open) {
                    Text(
                        name,
                        style = NeoTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = ItemPadding).graphicsLayer { alpha = named() },
                    )
                }
            }
        }
    }
}

/** The profile's circle while the TV is signed out. */
@Composable
private fun NoPicture() =
    Box(
        Modifier
            .testTag(RAIL_AVATAR_TAG)
            .size(PictureSize)
            .background(NeoTheme.colors.glassMid, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(NeoIcons.Profile, contentDescription = null, modifier = Modifier.testTag(RAIL_AVATAR_ICON_TAG).size(PictureIcon))
    }

/** A section whose screen isn't built yet: its name and a line saying it's coming. */
@Composable
fun SectionPlaceholder(section: Section) {
    val colors = NeoTheme.colors
    Box(Modifier.fillMaxSize().background(colors.bgBase)) {
        Column(
            Modifier.padding(start = NeoTheme.dimensions.contentStart, top = PlaceholderTop),
            verticalArrangement = Arrangement.spacedBy(PlaceholderGap),
        ) {
            Text(stringResource(section.label), style = NeoTheme.typography.headline, color = colors.textPrimary)
            Text(stringResource(R.string.section_coming_soon), style = NeoTheme.typography.bodyLarge, color = colors.textSecondary)
        }
    }
}
