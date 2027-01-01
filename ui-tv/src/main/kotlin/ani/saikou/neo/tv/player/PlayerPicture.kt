package ani.saikou.neo.tv.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.tv.material3.Text
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.ShowTitle
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest

internal const val PLAYER_LOGO_TAG = "player-logo"

// Decoded at half the screen, which a darkened picture hides and costs a Fire TV a quarter of the memory.
private const val PICTURE_WIDTH = 960
private const val PICTURE_HEIGHT = 540
private const val LOGO_WAIT_MILLIS = 2_000L

/** [picture] filling the screen, under [scrims]. With none to show, the scrims sit on the player's own black. */
@Composable
internal fun BoxScope.PlayerPicture(
    picture: String?,
    vararg scrims: Brush,
) {
    Box(Modifier.matchParentSize().background(NeoTheme.colors.bgPlayer))
    if (picture != null) {
        val context = LocalPlatformContext.current
        AsyncImage(
            model =
                remember(picture) {
                    ImageRequest
                        .Builder(context)
                        .data(picture)
                        .size(PICTURE_WIDTH, PICTURE_HEIGHT)
                        .build()
                },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
    }
    for (scrim in scrims) Box(Modifier.matchParentSize().background(scrim))
}

/** The darkness under words at the bottom left of a [PlayerPicture], for Up next and a long pause. */
@Composable
internal fun cornerScrims(): Array<Brush> {
    val night = NeoTheme.colors.bgBase
    return arrayOf(
        Brush.horizontalGradient(
            0f to night.copy(alpha = 0.94f),
            0.45f to night.copy(alpha = 0.6f),
            1f to night.copy(alpha = 0f),
        ),
        Brush.verticalGradient(0.3f to night.copy(alpha = 0f), 1f to night.copy(alpha = 0.94f)),
    )
}

/** The show's logo as big as fits [box], or its title in words in [style]. */
@Composable
internal fun PlayerTitle(
    request: PlayRequest,
    box: DpSize,
    style: TextStyle,
    textAlign: TextAlign = TextAlign.Start,
) {
    val title = request.show.card.displayTitle()
    ShowTitle(
        title = title,
        // Without one yet, the player doesn't wait for it: the words are there at once.
        logo = request.logo.takeIf { it is Logo.Image } ?: Logo.None,
        logoTag = PLAYER_LOGO_TAG,
        waitMillis = LOGO_WAIT_MILLIS,
        placeholder = { Spacer(Modifier.height(box.height)) },
        box = box,
    ) {
        Text(
            title,
            style = style,
            color = NeoTheme.colors.textPrimary,
            textAlign = textAlign,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
