package ani.saikou.neo.phone

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.discord.DiscordProfile
import ani.saikou.neo.shared.discord.status.DiscordActivity
import ani.saikou.neo.shared.discord.status.DiscordStatusOption
import ani.saikou.neo.shared.discord.status.DiscordStatusPage
import ani.saikou.neo.shared.discord.status.DiscordStatusSettings
import ani.saikou.neo.shared.discord.status.DiscordStatusTv
import ani.saikou.neo.shared.discord.status.TvSettingsSync

/** What the sample episode's cover is called in the preview, as no real show is playing. */
internal const val SAMPLE_COVER = "sample-cover"

/** What the logo is called in the preview. */
internal const val PREVIEW_LOGO = "logo"

/** The sample episode: 5 of 28, 12:04 into 24:10. */
internal const val SAMPLE_EPISODE = 5
internal const val SAMPLE_EPISODES = 28
internal const val SAMPLE_POSITION_MILLIS = 724_000L
internal const val SAMPLE_DURATION_MILLIS = 1_450_000L

/** Any AniList ID: the preview's button only shows its label. */
internal const val SAMPLE_ANILIST_ID = 1

/** 10.2 Your status: what your status shows, which opens Discord status. */
@Composable
internal fun YourDiscordStatus(
    settings: DiscordStatusSettings,
    onOpen: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(R.string.discord_your_status)
        ListItem(
            supportingContent = { Text(summary(settings)) },
            trailingContent = { Icon(painterResource(R.drawable.icon_chevron_right), contentDescription = null, Modifier.size(24.dp)) },
            colors = ListItemDefaults.colors(containerColor = PhoneColors.surface),
            modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen),
        ) {
            Text(stringResource(R.string.discord_status_row), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** "Title, cover, episode, progress and an AniList button", from what's on. */
@Composable
private fun summary(settings: DiscordStatusSettings): String {
    val parts =
        listOfNotNull(
            stringResource(R.string.discord_status_part_title).takeIf { settings.title },
            stringResource(R.string.discord_status_part_cover).takeIf { settings.cover },
            stringResource(R.string.discord_status_part_episode).takeIf { settings.episode },
            stringResource(R.string.discord_status_part_progress).takeIf { settings.progress },
            stringResource(R.string.discord_status_part_anilist).takeIf { settings.showsAniListButton },
        )
    if (parts.isEmpty()) return stringResource(R.string.discord_status_row_nothing)
    val comma = stringResource(R.string.discord_status_list_comma)
    val and = stringResource(R.string.discord_status_list_and)
    val list =
        if (parts.size == 1) {
            parts.single()
        } else {
            and.format(parts.dropLast(1).reduce { a, b -> comma.format(a, b) }, parts.last())
        }
    return list.replaceFirstChar { it.uppercase() }
}

/**
 * 10.8 and 10.9 Discord status: a preview drawn like a Discord profile card, the switches for what it shows, and which
 * of Your TVs have the latest settings.
 */
@Composable
internal fun DiscordStatusScreen(
    page: DiscordStatusPage,
    profile: DiscordProfile,
    onBack: () -> Unit,
    onChoose: (DiscordStatusOption, Boolean) -> Unit,
) {
    ConnectionPage(stringResource(R.string.discord_status_title), onBack) {
        Muted(stringResource(R.string.discord_status_body))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DiscordPreview(profile, page.preview, page.previewNowMillis)
            MemberListPreview(profile, page.preview.memberListName)
        }
        StatusOptions(page.settings, onChoose)
        if (page.tvs.isNotEmpty()) StatusTvs(page.tvs)
    }
}

@Composable
private fun Heading(
    @StringRes text: Int,
) {
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth().semantics { heading() })
}

@Composable
private fun StatusOptions(
    settings: DiscordStatusSettings,
    onChoose: (DiscordStatusOption, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(R.string.discord_status_what)
        Column(Modifier.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val sample = stringResource(R.string.discord_status_sample_title)
            SwitchRow(
                stringResource(R.string.discord_status_show_title),
                stringResource(R.string.discord_status_show_title_body, sample),
                settings.title,
            ) { onChoose(DiscordStatusOption.Title, it) }
            // Naming the status after the show would show its name, so it's off while the title is hidden.
            SwitchRow(
                stringResource(R.string.discord_status_show_as_name),
                if (settings.title) {
                    stringResource(
                        R.string.discord_status_show_as_name_body,
                        stringResource(R.string.discord_status_watching, sample),
                        stringResource(R.string.discord_status_watching, stringResource(R.string.app_name)),
                    )
                } else {
                    stringResource(R.string.discord_status_show_anilist_off)
                },
                settings.namesTheShow,
                enabled = settings.title,
            ) { onChoose(DiscordStatusOption.ShowAsName, it) }
            // Naming the status after the show names it here too, so then it's on and can't be changed.
            SwitchRow(
                stringResource(R.string.discord_status_show_in_member_list),
                when {
                    !settings.title -> {
                        stringResource(R.string.discord_status_show_anilist_off)
                    }

                    settings.namesTheShow -> {
                        stringResource(R.string.discord_status_show_in_member_list_named)
                    }

                    else -> {
                        stringResource(
                            R.string.discord_status_show_in_member_list_body,
                            stringResource(R.string.discord_status_watching, sample),
                        )
                    }
                },
                settings.showsTitleInMemberList,
                enabled = settings.title && !settings.namesTheShow,
            ) { onChoose(DiscordStatusOption.TitleInMemberList, it) }
            SwitchRow(
                stringResource(R.string.discord_status_show_cover),
                stringResource(R.string.discord_status_show_cover_body),
                settings.cover,
            ) { onChoose(DiscordStatusOption.Cover, it) }
            SwitchRow(
                stringResource(R.string.discord_status_show_episode),
                stringResource(R.string.discord_status_episode_of, SAMPLE_EPISODE, SAMPLE_EPISODES),
                settings.episode,
            ) { onChoose(DiscordStatusOption.Episode, it) }
            SwitchRow(
                stringResource(R.string.discord_status_show_episode_title),
                when {
                    !settings.title -> {
                        stringResource(R.string.discord_status_show_anilist_off)
                    }

                    !settings.episode -> {
                        stringResource(R.string.discord_status_show_episode_title_off)
                    }

                    else -> {
                        stringResource(
                            R.string.discord_status_show_episode_title_body,
                            stringResource(R.string.discord_status_sample_episode_title),
                        )
                    }
                },
                settings.showsEpisodeTitle,
                enabled = settings.title && settings.episode,
            ) { onChoose(DiscordStatusOption.EpisodeTitle, it) }
            SwitchRow(
                stringResource(R.string.discord_status_show_progress),
                stringResource(R.string.discord_status_show_progress_body),
                settings.progress,
            ) { onChoose(DiscordStatusOption.Progress, it) }
            // The link names the show, so it's off while the title is hidden.
            SwitchRow(
                stringResource(R.string.discord_status_show_anilist),
                stringResource(if (settings.title) R.string.discord_status_show_anilist_body else R.string.discord_status_show_anilist_off),
                settings.showsAniListButton,
                enabled = settings.title,
            ) { onChoose(DiscordStatusOption.AniListButton, it) }
            SwitchRow(
                stringResource(R.string.discord_status_link),
                stringResource(if (settings.title) R.string.discord_status_link_body else R.string.discord_status_show_anilist_off),
                settings.linksToAniList,
                enabled = settings.title,
            ) { onChoose(DiscordStatusOption.Links, it) }
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    body: String,
    on: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    ListItem(
        supportingContent = { Text(body) },
        trailingContent = { Switch(checked = on, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = PhoneColors.surface),
        modifier = Modifier.toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (enabled) Color.Unspecified else muted)
    }
}

@Composable
private fun StatusTvs(tvs: List<DiscordStatusTv>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(R.string.discord_status_your_tvs)
        Column(Modifier.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            tvs.forEach { tv ->
                val body =
                    when (tv.sync) {
                        TvSettingsSync.UpToDate -> R.string.discord_status_tv_up_to_date
                        TvSettingsSync.Sending -> R.string.discord_status_tv_sending
                        TvSettingsSync.Behind -> R.string.discord_status_tv_behind
                    }
                ListItem(
                    supportingContent = { Text(stringResource(body)) },
                    leadingContent = { Icon(painterResource(R.drawable.icon_tv), contentDescription = null, Modifier.size(24.dp)) },
                    colors = ListItemDefaults.colors(containerColor = PhoneColors.surface),
                ) {
                    Text(tv.name, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

/** Discord's own greys, only ever used inside the preview. */
private object DiscordLook {
    val card = Color(0xFF232428)
    val banner = Color(0xFF4A5A78)
    val muted = Color(0xFFB5BAC1)
    val divider = Color(0xFF3F4147)
    val control = Color(0xFF4E5058)
    val online = Color(0xFF23A55A)

    // The Saikou mark's own deep pink, behind the logo. It isn't the accent, so alpha builds keep it too.
    val logo = Color(0xFFC50053)

    // The sample poster's dusk, only ever drawn in the preview.
    val posterSky = Color(0xFF2E3B6E)
    val posterDusk = Color(0xFFE27D8F)
    val posterMoon = Color(0xFFFFE6B0)
    val posterFarHill = Color(0xFF5A4A7A)
    val posterNearHill = Color(0xFF241D3A)
    val posterLabel = Color(0x99000000)
}

/** Your Discord profile card with [activity], the status a sample episode would show. */
@Composable
private fun DiscordPreview(
    profile: DiscordProfile,
    activity: DiscordActivity,
    nowMillis: Long,
) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DiscordLook.card)) {
        Column {
            Box(Modifier.fillMaxWidth().height(64.dp).background(DiscordLook.banner))
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 44.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column {
                    Text(profile.displayName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(profile.username, style = MaterialTheme.typography.bodyMedium, color = DiscordLook.muted)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(DiscordLook.divider))
                PreviewActivity(activity, nowMillis)
            }
        }
        // The avatar overlaps the banner, ringed in the card's colour, with the online dot on its corner.
        Box(
            Modifier
                .offset(x = 10.dp, y = 18.dp)
                .size(84.dp)
                .background(DiscordLook.card, CircleShape)
                .padding(6.dp),
        ) {
            Avatar(profile.displayName, profile.avatarUrl, size = 72.dp, style = MaterialTheme.typography.headlineSmall)
        }
        Box(
            Modifier
                .offset(x = 66.dp, y = 74.dp)
                .size(26.dp)
                .background(DiscordLook.card, CircleShape)
                .padding(4.dp)
                .background(DiscordLook.online, CircleShape),
        )
    }
}

/** You in a server's member list, where Discord shows one line of the status, [watching], under your name (#778). */
@Composable
private fun MemberListPreview(
    profile: DiscordProfile,
    watching: String,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(DiscordLook.card, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.discord_status_in_member_list),
            style = MaterialTheme.typography.titleSmall,
            color = DiscordLook.muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp)) {
                Avatar(profile.displayName, profile.avatarUrl, size = 36.dp, style = MaterialTheme.typography.titleSmall)
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(14.dp)
                        .background(DiscordLook.card, CircleShape)
                        .padding(2.dp)
                        .background(DiscordLook.online, CircleShape),
                )
            }
            Column(Modifier.weight(1f)) {
                // The card above already names you.
                Text(
                    profile.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                Text(
                    stringResource(R.string.discord_status_watching, watching),
                    style = MaterialTheme.typography.bodySmall,
                    color = DiscordLook.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PreviewActivity(
    activity: DiscordActivity,
    nowMillis: Long,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.discord_status_watching, activity.name),
            style = MaterialTheme.typography.titleSmall,
            color = DiscordLook.muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            LargeImage(
                cover = activity.largeImage != PREVIEW_LOGO,
                logoOnCorner = activity.smallImage != null,
                largeText = activity.largeText,
                smallText = activity.smallText,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                activity.details?.let {
                    // Discord underlines a link only while it's hovered. The preview always does, so the option shows.
                    val underline = TextDecoration.Underline.takeIf { activity.detailsUrl != null }
                    Text(it, style = MaterialTheme.typography.titleSmall, textDecoration = underline)
                }
                activity.state?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DiscordLook.muted) }
                val start = activity.startMillis
                val end = activity.endMillis
                if (start != null && end != null && end > start) TimeLeft(nowMillis - start, end - start)
            }
        }
        activity.buttons.forEach { button ->
            Box(
                Modifier.fillMaxWidth().height(36.dp).background(DiscordLook.control, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) { Text(button.label, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/**
 * The cover with the logo on its corner, or the logo alone when the cover is hidden. The cover is a drawn sample poster,
 * as no real show is playing (#777). Each image is described by the text Discord shows when it's hovered.
 */
@Composable
private fun LargeImage(
    cover: Boolean,
    logoOnCorner: Boolean,
    largeText: String?,
    smallText: String?,
) {
    Box(Modifier.size(80.dp)) {
        val described = Modifier.size(80.dp).semantics { largeText?.let { contentDescription = it } }
        if (cover) {
            SamplePoster(described.testTag(SAMPLE_POSTER_TAG))
        } else {
            Box(described.background(DiscordLook.logo, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.saikou_neo_mark), contentDescription = null, Modifier.size(56.dp))
            }
        }
        if (logoOnCorner) {
            Box(
                Modifier
                    .offset(x = 60.dp, y = 60.dp)
                    .size(26.dp)
                    .background(DiscordLook.logo, CircleShape)
                    .border(3.dp, DiscordLook.card, CircleShape)
                    .semantics { smallText?.let { contentDescription = it } },
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.saikou_neo_mark), contentDescription = null, Modifier.size(16.dp))
            }
        }
    }
}

/** A poster drawn for the preview: a dusk sky, a moon and two hills, marked Sample so it can't pass for a real show's. */
@Composable
private fun SamplePoster(modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp))) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(DiscordLook.posterSky, DiscordLook.posterDusk)))
            drawCircle(DiscordLook.posterMoon, radius = size.width * 0.14f, center = Offset(size.width * 0.68f, size.height * 0.3f))
            drawPath(hill(size.width, size.height, peak = 0.52f, at = 0.3f), DiscordLook.posterFarHill)
            drawPath(hill(size.width, size.height, peak = 0.68f, at = 0.75f), DiscordLook.posterNearHill)
        }
        Text(
            stringResource(R.string.discord_status_sample),
            style = MaterialTheme.typography.labelSmall,
            color = PhoneColors.paper,
            modifier =
                Modifier
                    .padding(4.dp)
                    .background(DiscordLook.posterLabel, RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp)
                    .clearAndSetSemantics {},
        )
    }
}

/** A hill across the bottom of a [width] by [height] poster, highest at [peak] of the height, [at] across. */
private fun hill(
    width: Float,
    height: Float,
    peak: Float,
    at: Float,
): Path =
    Path().apply {
        moveTo(0f, height)
        lineTo(0f, height * (peak + 0.18f))
        quadraticTo(width * at, height * (peak - 0.12f), width, height * (peak + 0.14f))
        lineTo(width, height)
        close()
    }

/** Tags the drawn sample poster, for tests. */
internal const val SAMPLE_POSTER_TAG = "discord-sample-poster"

@Composable
private fun TimeLeft(
    playedMillis: Long,
    lengthMillis: Long,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(clock(playedMillis), style = MaterialTheme.typography.labelSmall, color = DiscordLook.muted)
        Box(Modifier.weight(1f).height(4.dp).background(DiscordLook.control, RoundedCornerShape(2.dp))) {
            Box(
                Modifier
                    .fillMaxWidth((playedMillis.toFloat() / lengthMillis).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(PhoneColors.paper, RoundedCornerShape(2.dp)),
            )
        }
        Text(clock(lengthMillis), style = MaterialTheme.typography.labelSmall, color = DiscordLook.muted)
    }
}

/** 12:04, as Discord shows minutes and seconds. */
internal fun clock(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1_000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
