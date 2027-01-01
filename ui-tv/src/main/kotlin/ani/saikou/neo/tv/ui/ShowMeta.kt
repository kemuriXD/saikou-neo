package ani.saikou.neo.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.details.Ratings
import ani.saikou.neo.shared.details.scoreOutOfTen
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.formatName
import ani.saikou.neo.tv.theme.NeoTheme

private val MetaGap = 10.dp
private val DotSize = 3.dp

/**
 * A show's facts on one line, with a dot between each: its rating with a star, its format and year and, unless [short],
 * how many episodes it has and its first genre. With [yearKnown], such as in a list of one year's shows, a short line has
 * the episodes in place of the year.
 */
@Composable
internal fun ShowMeta(
    card: AnimeCard,
    modifier: Modifier = Modifier,
    short: Boolean = false,
    yearKnown: Boolean = false,
) {
    // Only AniList's is known here. Details asks the other sites too, so its number can differ.
    val rating = scoreOutOfTen(Ratings(card.averageScore).headline)
    val facts =
        listOfNotNull(
            card.formatName(),
            if (short && yearKnown) card.episodesOrYear() else card.seasonYear?.toString(),
            card.episodes?.takeUnless { short }?.let { pluralStringResource(R.plurals.home_episodes, it, it) },
            card.genres.firstOrNull()?.takeUnless { short },
        )
    MetaLine(rating, facts, modifier)
}

/** A [rating] with a star, then [facts] with a dot between each, on one line. TalkBack reads it in one go. */
@Composable
internal fun MetaLine(
    rating: String?,
    facts: List<String>,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val style = NeoTheme.typography.label
    val spoken = (listOfNotNull(rating?.let { stringResource(R.string.home_rating, it) }) + facts).joinToString(" · ")
    Row(
        modifier.clearAndSetSemantics { text = AnnotatedString(spoken) },
        horizontalArrangement = Arrangement.spacedBy(MetaGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        rating?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(NeoIcons.Star, contentDescription = null, tint = colors.warning, modifier = Modifier.size(14.dp))
                Text(it, style = style, color = colors.textPrimary, maxLines = 1)
            }
        }
        facts.forEachIndexed { index, fact ->
            if (index > 0 || rating != null) Box(Modifier.size(DotSize).background(colors.textTertiary, CircleShape))
            Text(fact, style = style, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "12 episodes", or the year while nobody knows how many there will be. */
@Composable
internal fun AnimeCard.episodesOrYear(): String? =
    episodes?.let { pluralStringResource(R.plurals.home_episodes, it, it) } ?: seasonYear?.toString()
