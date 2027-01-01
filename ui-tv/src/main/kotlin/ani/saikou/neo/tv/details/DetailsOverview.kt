package ani.saikou.neo.tv.details

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.catalogue.ShowCharacter
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.EpisodeNews
import ani.saikou.neo.shared.details.Ratings
import ani.saikou.neo.shared.details.episodeNews
import ani.saikou.neo.shared.details.scoreOutOfTen
import ani.saikou.neo.shared.library.Library
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.PanelDivider
import ani.saikou.neo.tv.ui.remembersFocus
import ani.saikou.neo.tv.ui.statusName
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest

internal const val DETAILS_TILES_TAG = "details-tiles"
internal const val DETAILS_ABOUT_TAG = "details-about"
internal const val DETAILS_FACTS_TAG = "details-facts"
internal const val DETAILS_CHARACTERS_TAG = "details-characters"

/** One of the facts, by its name's string. */
internal fun factTag(name: Int) = "details-fact-$name"

/**
 * The Overview. At the top of the page there's room for the newest episode, where the show is on your list and what it
 * plays on, with the characters under them. [lifted], from 0 to 1, swaps those for the synopsis, the genres and the facts.
 * Selecting the synopsis calls [onRead].
 */
@Composable
internal fun Overview(
    state: DetailsState.Loaded,
    list: ListButtonState.Shown?,
    lifted: () -> Float,
    onTop: Boolean,
    reading: Boolean,
    synopsisFocus: FocusRequester,
    onRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isLittleKnown) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(TilesGap)) {
            Tiles(state, list, Modifier)
            Text(
                stringResource(R.string.details_little_known),
                style = NeoTheme.typography.bodyLarge,
                color = NeoTheme.colors.textSecondary,
                modifier = Modifier.width(AboutWidth).padding(top = LiftedInset),
            )
        }
        return
    }
    Layout(
        contents =
            listOf(
                { Tiles(state, list, Modifier.seenWhen(onTop)) },
                { About(state, reading, synopsisFocus, onRead, Modifier.seenWhen(!onTop)) },
                { Facts(state, Modifier.seenWhen(!onTop)) },
                { Characters(state.details.characters) },
            ),
        modifier = modifier,
    ) { (tiles, about, facts, characters), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val top = tiles.firstOrNull()?.measure(loose)
        val aside = facts.firstOrNull()?.measure(loose)
        val left = about.firstOrNull()?.measure(loose)
        val people = characters.firstOrNull()?.measure(loose)
        val inset = LiftedInset.roundToPx()
        val peopleOnTop = top?.let { it.height + TilesGap.roundToPx() } ?: 0
        // Clear of the facts beside the synopsis as well, though the heading can sit level with their end.
        val under = maxOf(left?.let { it.height + AboutGap.roundToPx() } ?: 0, aside?.let { it.height - FactsOverlap.roundToPx() } ?: 0)
        val peopleLifted = inset + under
        val height = maxOf(peopleOnTop, peopleLifted) + (people?.height ?: 0)
        layout(constraints.maxWidth, maxOf(height, inset + (aside?.height ?: 0))) {
            top?.placeWithLayer(0, 0) { alpha = 1f - lifted() }
            left?.placeWithLayer(0, inset) { alpha = lifted() }
            aside?.placeWithLayer(FactsStart.roundToPx(), inset) { alpha = lifted() }
            people?.placeWithLayer(0, 0) { translationY = lerp(peopleOnTop.toFloat(), peopleLifted.toFloat(), lifted()) }
        }
    }
}

/** Nothing but the title is known, as for a show just announced, so the Overview says so instead of staying empty. */
private val DetailsState.Loaded.isLittleKnown: Boolean
    get() =
        synopsis.story == null && ratings.headline == null && ratings.rottenTomatoes == null &&
            with(details) {
                genres.isEmpty() && studios.isEmpty() && characters.isEmpty() && startDate == null && nextEpisode == null &&
                    episodeMinutes == null && source == null
            }

private fun Modifier.seenWhen(seen: Boolean) = if (seen) this else semantics { hideFromAccessibility() }

/** The newest episode or the next one, your list and what the show plays on. Any the app doesn't know is left out. */
@Composable
private fun Tiles(
    state: DetailsState.Loaded,
    list: ListButtonState.Shown?,
    modifier: Modifier,
) {
    val news = remember(state.details, state.saved) { state.episodeNews(System.currentTimeMillis() / 1000) }
    val status = list?.status
    val from = state.playsFrom
    if (news == null && status == null && from == null) return
    Row(modifier.testTag(DETAILS_TILES_TAG), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
        news?.let { EpisodeTile(it) }
        status?.let {
            val watched = state.aniList?.progress
            val episodes = state.details.card.episodes
            val place =
                if (watched == null || watched == 0) {
                    statusName(it)
                } else if (episodes != null) {
                    stringResource(R.string.details_list_place, statusName(it), watched, episodes)
                } else {
                    stringResource(R.string.details_list_place_open, statusName(it), watched)
                }
            InfoTile(NeoIcons.Episodes, stringResource(R.string.details_on_your_list), place)
        }
        from?.let { InfoTile(NeoIcons.Puzzle, stringResource(R.string.details_playing_from), "${it.source} · ${it.server}") }
    }
}

@Composable
private fun EpisodeTile(news: EpisodeNews) {
    val accent = NeoTheme.colors.accentText
    when (news) {
        is EpisodeNews.OutNow -> {
            InfoTile(
                NeoIcons.Schedule,
                stringResource(R.string.details_episode_out, news.episode),
                news.next?.let { stringResource(R.string.details_episode_then, it.number, airTime(it.airingAtEpochSeconds)) },
                tint = accent,
            )
        }

        is EpisodeNews.Airs -> {
            InfoTile(
                NeoIcons.Schedule,
                stringResource(R.string.details_episode_number, news.next.number),
                stringResource(R.string.details_airs_on, airTime(news.next.airingAtEpochSeconds)),
                tint = accent,
            )
        }

        is EpisodeNews.AllOut -> {
            InfoTile(
                NeoIcons.Schedule,
                stringResource(R.string.details_finished),
                pluralStringResource(R.plurals.details_all_out, news.count, news.count),
            )
        }
    }
}

@Composable
private fun InfoTile(
    icon: ImageVector,
    title: String,
    body: String?,
    tint: Color = NeoTheme.colors.textPrimary,
) {
    val colors = NeoTheme.colors
    Row(
        Modifier
            .size(TileWidth, TileHeight)
            .background(colors.glassLow, RoundedCornerShape(TileCorner))
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = TilePadding),
        horizontalArrangement = Arrangement.spacedBy(TileIconGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(TileIcon))
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = NeoTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            body?.let {
                Text(it, style = NeoTheme.typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The start of the synopsis, then the genres. */
@Composable
private fun About(
    state: DetailsState.Loaded,
    reading: Boolean,
    synopsisFocus: FocusRequester,
    onRead: () -> Unit,
    modifier: Modifier,
) {
    val story = state.synopsis.story
    val genres = state.details.genres
    if (story == null && genres.isEmpty()) return
    Column(modifier.width(AboutWidth).testTag(DETAILS_ABOUT_TAG), verticalArrangement = Arrangement.spacedBy(AboutLineGap)) {
        if (story != null) {
            // The box focus draws sits out from the text, which lines up with everything else.
            Column(verticalArrangement = Arrangement.spacedBy(SynopsisGap)) {
                SectionTitle(stringResource(R.string.details_about))
                SynopsisPreview(
                    story = story,
                    enabled = !reading,
                    onRead = onRead,
                    modifier =
                        Modifier
                            .requiredWidth(AboutWidth + SynopsisPaddingX * 2)
                            .focusRequester(synopsisFocus)
                            .remembersFocus("synopsis"),
                )
            }
        }
        if (genres.isNotEmpty()) {
            SectionTitle(stringResource(R.string.details_genres))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GenreGap),
                verticalArrangement = Arrangement.spacedBy(GenreGap),
                maxLines = 1,
            ) {
                for (genre in genres) Genre(genre)
            }
        }
    }
}

@Composable
private fun Genre(name: String) =
    Box(
        Modifier.height(GenreHeight).background(NeoTheme.colors.glassLow, CircleShape).padding(horizontal = GenrePadding),
        contentAlignment = Alignment.Center,
    ) { Text(name, style = NeoTheme.typography.label, color = NeoTheme.colors.textPrimary, maxLines = 1) }

@Composable
private fun SectionTitle(text: String) = Text(text, style = NeoTheme.typography.rowTitle, color = NeoTheme.colors.textPrimary, maxLines = 1)

/** What the show is made of, a line each: its studio, where the story is from, its dates, its length and its scores. */
@Composable
private fun Facts(
    state: DetailsState.Loaded,
    modifier: Modifier,
) {
    val details = state.details
    val next = details.nextEpisode?.takeUnless { state.saved }
    val facts =
        listOfNotNull(
            details.studios
                .take(2)
                .joinToString(", ")
                .ifEmpty { null }
                ?.let { R.string.details_fact_studio to it },
            sourceNames[details.source]?.let {
                (if (details.source == ORIGINAL) R.string.details_fact_story else R.string.details_fact_adapted) to stringResource(it)
            },
            details.startDate?.let {
                val name = if (details.card.format == "MOVIE") R.string.details_fact_released else R.string.details_fact_started
                name to it.inFull()
            },
            next?.let { R.string.details_fact_next to airTime(it.airingAtEpochSeconds) },
            details.episodeMinutes?.let { R.string.details_fact_length to duration(it) },
        )
    val sites = state.ratings.sites()
    val tomatoes = state.ratings.rottenTomatoes?.let { Site(R.string.rating_rotten_tomatoes, R.drawable.rating_rotten_tomatoes, it) }
    if (facts.isEmpty() && sites.isEmpty() && tomatoes == null) return
    Column(
        modifier
            .width(FactsWidth)
            .background(NeoTheme.colors.glassLow, RoundedCornerShape(NeoTheme.dimensions.radiusXl))
            .testTag(DETAILS_FACTS_TAG)
            .padding(horizontal = FactsPaddingX, vertical = FactsPaddingY),
    ) {
        facts.forEachIndexed { index, (name, value) ->
            if (index > 0) PanelDivider()
            Fact(stringResource(name), Modifier.testTag(factTag(name)).semantics(mergeDescendants = true) {}) {
                Text(
                    value,
                    style = NeoTheme.typography.label,
                    color = NeoTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (sites.isNotEmpty()) {
            if (facts.isNotEmpty()) PanelDivider()
            Fact(stringResource(R.string.details_fact_score), Modifier.testTag(DETAILS_RATINGS_TAG)) {
                Row(horizontalArrangement = Arrangement.spacedBy(SitesGap), verticalAlignment = Alignment.CenterVertically) {
                    for (site in sites) SiteRating(site)
                }
            }
        }
        if (tomatoes != null) {
            if (facts.isNotEmpty() || sites.isNotEmpty()) PanelDivider()
            Fact(stringResource(tomatoes.name), Modifier.testTag(DETAILS_TOMATOES_TAG)) { SiteRating(tomatoes) }
        }
    }
}

@Composable
private fun Fact(
    name: String,
    modifier: Modifier,
    value: @Composable () -> Unit,
) = Row(
    modifier.fillMaxWidth().height(FactHeight),
    horizontalArrangement = Arrangement.spacedBy(FactGap),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(name, style = NeoTheme.typography.label, color = NeoTheme.colors.textTertiary, maxLines = 1)
    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { value() }
}

private class Site(
    val name: Int,
    val logo: Int,
    val rating: Int,
)

/** The sites that score the show. Rotten Tomatoes counts good reviews instead, so it has a row of its own. */
private fun Ratings.sites() =
    listOfNotNull(
        aniList?.let { Site(R.string.rating_anilist, R.drawable.rating_anilist, it) },
        mal?.let { Site(R.string.rating_mal, R.drawable.rating_mal, it) },
        imdb?.let { Site(R.string.rating_imdb, R.drawable.rating_imdb, it) },
    )

/** One site's logo with its rating out of 10 beside it. Each logo keeps its own shape, centred on the score. */
@Composable
private fun SiteRating(site: Site) {
    val name = stringResource(site.name)
    val score = scoreOutOfTen(site.rating).orEmpty()
    val description = stringResource(R.string.details_site_rating, name, score)
    Row(
        modifier = Modifier.testTag(ratingTag(name)).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(SiteGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(site.logo), contentDescription = null)
        Text(text = score, style = NeoTheme.typography.label, color = NeoTheme.colors.textPrimary, maxLines = 1)
    }
}

/** Who's in the show, as many as fit across the page. */
@Composable
private fun Characters(characters: List<ShowCharacter>) {
    if (characters.isEmpty()) return
    val colors = NeoTheme.colors
    Column(Modifier.testTag(DETAILS_CHARACTERS_TAG), verticalArrangement = Arrangement.spacedBy(CharactersGap)) {
        SectionTitle(stringResource(R.string.details_characters))
        Row(horizontalArrangement = Arrangement.spacedBy(CharacterGap)) {
            for (character in characters) {
                Column(
                    Modifier.width(CharacterWidth).semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val context = LocalPlatformContext.current
                    val size = with(LocalDensity.current) { CharacterPicture.roundToPx() }
                    AsyncImage(
                        model =
                            remember(character.imageUrl, size) {
                                ImageRequest
                                    .Builder(context)
                                    .data(character.imageUrl)
                                    .size(size)
                                    .build()
                            },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        // The pictures are portraits with the face near the top.
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.size(CharacterPicture).clip(CircleShape).background(colors.bgHigh),
                    )
                    Text(
                        character.name,
                        style = NeoTheme.typography.label,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = CharacterNameGap),
                    )
                    Text(
                        stringResource(if (character.main) R.string.details_character_main else R.string.details_character_supporting),
                        style = NeoTheme.typography.caption,
                        color = colors.textTertiary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private const val ORIGINAL = "ORIGINAL"

/** AniList's sources worth naming. */
private val sourceNames =
    mapOf(
        ORIGINAL to R.string.details_source_original,
        "MANGA" to R.string.details_source_manga,
        "LIGHT_NOVEL" to R.string.details_source_light_novel,
        "VISUAL_NOVEL" to R.string.details_source_visual_novel,
        "VIDEO_GAME" to R.string.details_source_video_game,
        "NOVEL" to R.string.details_source_novel,
        "WEB_NOVEL" to R.string.details_source_web_novel,
        "DOUJINSHI" to R.string.details_source_doujinshi,
        "ANIME" to R.string.details_source_anime,
        "LIVE_ACTION" to R.string.details_source_live_action,
        "GAME" to R.string.details_source_game,
        "COMIC" to R.string.details_source_comic,
        "PICTURE_BOOK" to R.string.details_source_picture_book,
    )

// From the design. The lifted page's sections start a little lower than the top's.
private val LiftedInset = 6.dp
private val TilesGap = 30.dp
private val TileGap = 16.dp
private val TileWidth = 256.dp
private val TileHeight = 72.dp
private val TileCorner = 18.dp
private val TilePadding = 18.dp
private val TileIconGap = 14.dp
private val TileIcon = 22.dp
private val AboutWidth = 440.dp
private val AboutGap = 26.dp
private val AboutLineGap = 10.dp
private val SynopsisGap = 2.dp
private val GenreHeight = 34.dp
private val GenrePadding = 14.dp
private val GenreGap = 8.dp
private val FactsStart = 504.dp
private val FactsWidth = 296.dp
private val FactsPaddingX = 20.dp
private val FactsPaddingY = 8.dp
private val FactHeight = 34.dp
private val FactGap = 12.dp
private val FactsOverlap = 11.dp
private val SitesGap = 12.dp
private val SiteGap = 6.dp
private val CharactersGap = 12.dp
private val CharacterGap = 20.dp
private val CharacterWidth = 112.dp
private val CharacterPicture = 84.dp
private val CharacterNameGap = 6.dp
