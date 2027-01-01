package ani.saikou.neo.tv.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.NextEpisode
import ani.saikou.neo.shared.details.timeLeft
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import kotlinx.coroutines.delay

internal const val DETAILS_COUNTDOWN_TAG = "details-countdown"

// From the design.
private val CardWidth = 800.dp
private val CardHeight = 80.dp
private val CardPadding = 24.dp
private val CardGap = 22.dp
private const val MINUTE_MILLIS = 60_000L

/** How long until [first], the show's first episode, airs, and when that is. */
@Composable
internal fun Countdown(
    first: NextEpisode,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MINUTE_MILLIS)
            now = System.currentTimeMillis()
        }
    }
    Row(
        modifier
            .size(CardWidth, CardHeight)
            .background(colors.glassLow, RoundedCornerShape(NeoTheme.dimensions.radiusXl))
            .padding(horizontal = CardPadding)
            .semantics(mergeDescendants = true) {}
            .testTag(DETAILS_COUNTDOWN_TAG),
        horizontalArrangement = Arrangement.spacedBy(CardGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val left = timeLeft(first.airingAtEpochSeconds, now / 1000)
        Text(
            when {
                left.days > 0 -> stringResource(R.string.details_days_hours, left.days, left.hours)
                left.hours > 0 -> stringResource(R.string.details_hours_minutes, left.hours, left.minutes)
                else -> stringResource(R.string.details_minutes, left.minutes)
            },
            style = typography.display,
            color = colors.textPrimary,
            maxLines = 1,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.details_until_episode, first.number), style = typography.labelLarge, color = colors.textPrimary)
            Text(
                stringResource(R.string.details_your_time, airTime(first.airingAtEpochSeconds)),
                style = typography.caption,
                color = colors.textSecondary,
            )
        }
    }
}
