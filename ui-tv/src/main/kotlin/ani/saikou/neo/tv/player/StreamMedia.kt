package ani.saikou.neo.tv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import ani.saikou.neo.extension.api.SourceException
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.extension.api.StreamFormat
import ani.saikou.neo.extension.api.SubtitleFormat
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.PlayerError
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.playback.failReason
import ani.saikou.neo.shared.playback.startingSubtitle
import ani.saikou.neo.shared.settings.SubtitleLanguage
import okhttp3.Call

/** What plays: the [video], with its subtitles, and the [audio] served apart from it, if any. */
class StreamParts(
    val video: MediaItem,
    val audio: MediaItem?,
)

/**
 * The quality of [height], or else the best, with the separate audio track at [audio] and every subtitle. On a Sub
 * server the subtitle [subtitleLanguage] picks is on.
 */
fun Stream.parts(
    edition: ServerEdition,
    height: Int? = null,
    audio: Int = 0,
    subtitleLanguage: SubtitleLanguage = SubtitleLanguage.SERVER,
): StreamParts {
    val quality = qualities.firstOrNull { it.height == height } ?: qualities.maxBy { it.height }
    val type = quality.format.mimeType()
    val starting = subtitles.startingSubtitle(subtitleLanguage).takeIf { edition == ServerEdition.SUB }
    val subtitles =
        subtitles.mapIndexed { index, track ->
            MediaItem.SubtitleConfiguration
                .Builder(track.url.toUri())
                .setMimeType(track.format.mimeType())
                .setLanguage(track.language)
                .setLabel(track.label)
                .setSelectionFlags(if (index == starting) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
    val video =
        MediaItem
            .Builder()
            .setUri(quality.url)
            .setMimeType(type)
            .setSubtitleConfigurations(subtitles)
            .build()
    // Audio playlists come in the video's format, whatever their links look like.
    val apart =
        (audioTracks.getOrNull(audio) ?: audioTracks.firstOrNull())?.let {
            MediaItem
                .Builder()
                .setUri(it.url)
                .setMimeType(type)
                .build()
        }
    return StreamParts(video, apart)
}

/** The media for [parts] of this stream, with every request going through the shared client [callFactory]. */
@OptIn(UnstableApi::class)
fun Stream.mediaSource(
    context: Context,
    edition: ServerEdition,
    callFactory: Call.Factory,
    height: Int? = null,
    audio: Int = 0,
    subtitleLanguage: SubtitleLanguage = SubtitleLanguage.SERVER,
): MediaSource {
    val factory = DefaultMediaSourceFactory(context).setDataSourceFactory(dataSourceFactory(callFactory))
    val parts = parts(edition, height, audio, subtitleLanguage)
    val video = factory.createMediaSource(parts.video)
    val audio = parts.audio ?: return video
    return MergingMediaSource(video, factory.createMediaSource(audio))
}

/**
 * Why the player stopped. A link that's forbidden or gone has expired, and a source's own errors keep their reason. An
 * HTTP status the server sent comes along to show.
 */
@OptIn(UnstableApi::class)
fun PlaybackException.toPlayerError(online: Boolean = true): PlayerError {
    // Without a connection every server fails, so the reason is the TV's, not the site's (#361).
    if (!online) return PlayerError.Failed(FailReason.Offline)
    val causes = generateSequence<Throwable>(cause) { it.cause }.take(MAX_CAUSES).toList()
    causes.firstNotNullOfOrNull { it as? SourceException }?.let { error ->
        return if (error is SourceException.LinkExpired) PlayerError.Expired else PlayerError.Failed(error.failReason())
    }
    val code = causes.firstNotNullOfOrNull { it as? HttpDataSource.InvalidResponseCodeException }?.responseCode
    return when {
        code == HTTP_FORBIDDEN || code == HTTP_GONE -> PlayerError.Expired
        code == HTTP_TOO_MANY -> PlayerError.Failed(FailReason.RateLimited(null), code)
        code != null -> PlayerError.Failed(FailReason.SourceDown, code)
        errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> PlayerError.Failed(FailReason.NoAnswer)
        else -> PlayerError.Failed(FailReason.SourceDown)
    }
}

// A cause chain can loop, so only the first few are looked at.
private const val MAX_CAUSES = 10
private const val HTTP_FORBIDDEN = 403
private const val HTTP_GONE = 410
private const val HTTP_TOO_MANY = 429

private fun StreamFormat.mimeType() =
    when (this) {
        StreamFormat.Hls -> MimeTypes.APPLICATION_M3U8
        StreamFormat.Dash -> MimeTypes.APPLICATION_MPD
        StreamFormat.Progressive -> null
    }

private fun SubtitleFormat.mimeType() =
    when (this) {
        SubtitleFormat.Vtt -> MimeTypes.TEXT_VTT
        SubtitleFormat.Srt -> MimeTypes.APPLICATION_SUBRIP
        SubtitleFormat.Ass -> MimeTypes.TEXT_SSA
    }
