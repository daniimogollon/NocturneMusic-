package com.metrolist.music.utils

import android.net.ConnectivityManager
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.Thumbnail as PlayerThumbnail
import com.metrolist.innertube.models.Thumbnails as PlayerThumbnails
import com.metrolist.innertube.models.YouTubeClient
import com.metrolist.innertube.models.response.PlayerResponse
import com.metrolist.music.constants.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Stream resolution entry point for the Android app.
 *
 * Fast path first: one player request to a client that hands back an already signed audio URL,
 * exactly the recipe OpenYTMusic/InnerTune use — no poToken, no WebView, no signature cipher and
 * no player-config download, so the first request normally lands in a few hundred milliseconds.
 *
 * [InnerTubeXPlayer] stays as the fallback: slower because it may go through the remote player
 * config and a JS signature solver, but it survives what the direct clients cannot serve
 * (bot walls, ciphered-only formats, age restricted content).
 *
 * Order matters for quality and robustness: an audio-only format is always preferred and every
 * direct client is tried for one before settling. A muxed (video+audio) progressive stream is
 * used only as the very last resort, after the fallback — it forces a video decoder nobody needs
 * and googlevideo frequently serves it truncated, which surfaces as an EOFException mid-read and
 * made tracks skip to the next one.
 */
object StreamResolver {
    private const val TAG = "StreamResolver"
    private const val DEFAULT_STREAM_TTL_SECONDS = 5 * 60

    /**
     * Per-attempt budget. A direct client that does not answer within this window is not worth
     * waiting for: the next candidate (or the fallback) is cheaper than a stalled request.
     */
    private const val ATTEMPT_TIMEOUT_MS = 2_000L

    /**
     * Direct clients that still hand back usable URLs. Only these two are kept:
     *
     *  - `TVHTML5_SIMPLY_EMBEDDED_PLAYER` was dropped after answering `status=ERROR`
     *    ("YouTube ya no es compatible con esta aplicación o dispositivo") on *every*
     *    single request, i.e. the client is retired server-side.
     *  - `ANDROID_VR_NO_AUTH` was dropped after answering `status=LOGIN_REQUIRED`
     *    ("Inicia sesión para confirmar que no eres un bot") on *every* request, i.e.
     *    it is bot-walled and useless without a poToken/cookie.
     *
     * Both only guaranteed a failing round-trip (~200 ms each) before every play.
     */
    private val directClients by lazy {
        listOf(
            YouTubeClient.ANDROID,
            YouTubeClient.IOS,
        )
    }

    suspend fun playerResponseForPlayback(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        contentHints: ContentHints = ContentHints(),
        allowBoundedRange: Boolean = true,
        requireAudioOnly: Boolean = false,
    ): Result<InnerTubeXPlayer.PlaybackData> {
        val startedAtMs = System.currentTimeMillis()
        val elapsedMs = { System.currentTimeMillis() - startedAtMs }

        // The cipher-solving engine goes FIRST. Measured on device: the direct clients now
        // answer with ciphered adaptive audio only (ANDROID adaptive=25, IOS adaptive=23,
        // zero signed URLs), so they cannot produce an audio-only stream at all — they only
        // burn ~480-550 ms per play before this engine resolves the same track in ~270-300 ms.
        // They stay below as a fallback for the day a client serves signed audio again.
        val cipher =
            InnerTubeXPlayer.playerResponseForPlayback(
                videoId = videoId,
                playlistId = playlistId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
                contentHints = contentHints,
                allowBoundedRange = allowBoundedRange,
            )
        if (cipher.isSuccess) {
            Timber.tag(TAG).i("resolved in ${elapsedMs()}ms via InnerTubeX ($videoId)")
            return cipher
        }

        // No cipher route either: try the direct clients for a signed audio-only URL.
        val candidates =
            extractDirectStream(
                videoId = videoId,
                playlistId = playlistId,
                lowBandwidth = audioQuality.isLowBandwidth(connectivityManager),
            )
        candidates.audioOnly?.let {
            Timber.tag(TAG).i("resolved in ${elapsedMs()}ms via direct audio-only ($videoId)")
            return Result.success(it)
        }

        // Nothing better left. A muxed stream still beats a silent failure, but the caller
        // can veto it (downloads/Cast must never save a video track they never play).
        if (!requireAudioOnly) {
            candidates.muxed?.let { muxed ->
                Timber.tag(TAG).w(
                    "resolved in ${elapsedMs()}ms via muxed direct [itag=${muxed.format.itag}] ($videoId)",
                )
                return Result.success(muxed)
            }
        }
        Timber.tag(TAG).e("every route failed for $videoId after ${elapsedMs()}ms")
        return cipher
    }

    /** Audio-only (preferred) and muxed (last resort) picks from the direct clients. */
    private class DirectCandidates(
        val audioOnly: InnerTubeXPlayer.PlaybackData?,
        val muxed: InnerTubeXPlayer.PlaybackData?,
    )

    /** A watchable YouTube video to use as the player background, with its fetch headers. */
    class BackgroundVideo(
        val url: String,
        val headers: Map<String, String>,
        /** Exact file size YouTube reports for the clip, when it does. */
        val bytes: Long? = null,
    )

    /** videoId → resolved answer (null inside = "this track has no background video"). */
    private class BackgroundEntry(val value: BackgroundVideo?, val atMs: Long)

    private val backgroundCache = java.util.concurrent.ConcurrentHashMap<String, BackgroundEntry>()

    /**
     * How long a resolved URL is reused. It has to outlive the player screen being reopened:
     * a re-resolved googlevideo URL is a different cache key, so ExoPlayer would throw away
     * the clip it had already downloaded and fetch the whole video again.
     */
    private const val BACKGROUND_TTL_MS = 90 * 60 * 1000L

    /**
     * A real YouTube video to use as the now-playing background, or null.
     *
     * Two requests, because no single client answers both questions. WEB_REMIX is the only one
     * that reports `musicVideoType`, which is how an art track is told apart from a real video;
     * the direct clients are the only ones that hand back a progressive (video+audio) format
     * with an already signed URL, so nothing has to be deciphered and resolving stays fast.
     *
     * Art tracks are refused on purpose: their "video" is the album art itself, so the caller
     * keeps the static cover instead of downloading a few megabytes of the same image and
     * blowing it up full-bleed.
     */
    suspend fun backgroundVideo(
        videoId: String,
        maxVideoHeight: Int = 1080,
        bypassCache: Boolean = false,
    ): BackgroundVideo? {
        if (videoId.isBlank()) return null
        val cacheKey = if (maxVideoHeight >= 1080) videoId else "$videoId@$maxVideoHeight"
        if (!bypassCache) {
            backgroundCache[cacheKey]?.let { entry ->
                if (System.currentTimeMillis() - entry.atMs < BACKGROUND_TTL_MS) return entry.value
            }
        }
        val resolved = resolveBackgroundVideo(videoId, maxVideoHeight)
        backgroundCache[cacheKey] = BackgroundEntry(resolved, System.currentTimeMillis())
        return resolved
    }

    private suspend fun resolveBackgroundVideo(
        videoId: String,
        maxVideoHeight: Int = 1080,
    ): BackgroundVideo? {
        if (musicVideoType(videoId) == ART_TRACK_TYPE) {
            Timber.tag(TAG).d("background video skipped: art track ($videoId)")
            return null
        }
        // Quality first: the extraction engine deciphers the adaptive (video-only) track,
        // which is the only way past the 360p the direct clients sign by themselves.
        InnerTubeXPlayer.videoStream(videoId, maxVideoHeight)?.let { stream ->
            Timber.tag(TAG).i("background video [${stream.height ?: "?"}p deciphered] ($videoId)")
            return BackgroundVideo(url = stream.url, headers = stream.headers, bytes = stream.bytes)
        }
        // Fallback: the progressive (video+audio) file the direct clients hand over already
        // signed, so nothing has to be deciphered. 360p most of the time.
        for (client in directClients) {
            val response =
                try {
                    withTimeoutOrNull(ATTEMPT_TIMEOUT_MS) {
                        YouTube.player(videoId = videoId, client = client)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    null
                }
            val playerResponse = response?.getOrNull() ?: continue
            if (playerResponse.playabilityStatus.status != "OK") continue
            val video =
                playerResponse.streamingData
                    ?.formats
                    .orEmpty()
                    .filter { it.hasSignedUrl() && (it.height ?: 0) in 1..maxVideoHeight }
                    .maxByOrNull { it.bitrate }
                    ?: continue
            Timber
                .tag(TAG)
                .i(
                    "background video [client=${client.clientName}, itag=${video.itag}, " +
                        "bitrate=${video.bitrate}] ($videoId)",
                )
            return BackgroundVideo(
                url = video.url.orEmpty(),
                headers = mapOf("User-Agent" to client.userAgent),
                bytes = video.contentLength,
            )
        }
        return null
    }

    /**
     * The track's `musicVideoType`, or null when it cannot be read. Only WEB_REMIX
     * carries it: the direct clients strip the whole music metadata block, which is
     * why an art track looks exactly like a real video to them.
     */
    private suspend fun musicVideoType(videoId: String): String? =
        try {
            withTimeoutOrNull(ATTEMPT_TIMEOUT_MS) {
                YouTube.player(videoId = videoId, client = YouTubeClient.WEB_REMIX)
            }?.getOrNull()?.videoDetails?.musicVideoType
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

    /** YouTube Music's marker for a track whose "video" is just the cover art. */
    private const val ART_TRACK_TYPE = "MUSIC_VIDEO_TYPE_ATV"

    /**
     * Walks the direct clients collecting the two things they can offer: an already signed
     * audio-only format (preferred, returns immediately) and the best muxed (video+audio)
     * stream seen so far. Returns both empty when every candidate is walled, ciphered or
     * too slow, which is the signal that the fallback has to take over.
     */
    private suspend fun extractDirectStream(
        videoId: String,
        playlistId: String?,
        lowBandwidth: Boolean,
    ): DirectCandidates {
        val startedAtMs = System.currentTimeMillis()
        var muxed: InnerTubeXPlayer.PlaybackData? = null
        for (client in directClients) {
            val attemptStartedAtMs = System.currentTimeMillis()
            val response =
                try {
                    withTimeoutOrNull(ATTEMPT_TIMEOUT_MS) {
                        YouTube.player(videoId = videoId, playlistId = playlistId, client = client)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Timber
                        .tag(TAG)
                        .d("direct request failed [client=${client.clientName}]: ${error.javaClass.simpleName}")
                    null
                }

            if (response == null) {
                Timber.tag(TAG).d("direct request timed out [client=${client.clientName}]")
                continue
            }

            val playerResponse = response.getOrNull()
            if (playerResponse == null) {
                Timber
                    .tag(TAG)
                    .d(
                        "direct request returned no data [client=${client.clientName}]: " +
                            response.exceptionOrNull()?.javaClass?.simpleName,
                    )
                continue
            }

            val status = playerResponse.playabilityStatus.status
            if (status != "OK") {
                Timber
                    .tag(TAG)
                    .d(
                        "direct client not playable [client=${client.clientName}, status=$status, " +
                            "reason=${playerResponse.playabilityStatus.reason}]",
                    )
                continue
            }

            val formats = playerResponse.pickDirectFormats(lowBandwidth)
            val audioOnly = formats.audioOnly
            if (audioOnly == null) {
                // Keep this client's muxed stream only if nothing better has shown up yet,
                // and carry on: another client may still answer with real audio.
                if (formats.muxed != null && muxed == null) {
                    muxed = playerResponse.toPlaybackData(formats.muxed, client)
                }
                Timber
                    .tag(TAG)
                    .d(
                        "direct client has no audio-only url [client=${client.clientName}, " +
                            "adaptive=${playerResponse.streamingData?.adaptiveFormats?.size ?: 0}, " +
                            "muxed=${formats.muxed != null}]",
                    )
                continue
            }

            Timber
                .tag(TAG)
                .i(
                    "direct stream [client=${client.clientName}, itag=${audioOnly.itag}, " +
                        "bitrate=${audioOnly.bitrate}, attemptMs=${System.currentTimeMillis() - attemptStartedAtMs}, " +
                        "totalMs=${System.currentTimeMillis() - startedAtMs}]",
                )
            return DirectCandidates(playerResponse.toPlaybackData(audioOnly, client), muxed)
        }
        return DirectCandidates(audioOnly = null, muxed = muxed)
    }

    private fun PlayerResponse.StreamingData.Format.hasSignedUrl(): Boolean {
        val directUrl = url
        return directUrl != null && directUrl.isNotBlank()
    }

    private fun AudioQuality.isLowBandwidth(connectivityManager: ConnectivityManager): Boolean =
        when (this) {
            AudioQuality.LOW -> true
            AudioQuality.HIGH -> false
            AudioQuality.AUTO -> connectivityManager.isActiveNetworkMetered
        }

    /**
     * Prefers audio-only formats that already carry a signed [PlayerResponse.StreamingData.Format.url]:
     * a ciphered format (only [PlayerResponse.StreamingData.Format.signatureCipher]/`cipher`) would
     * drag the slow JS solver back in, so it is left for the fallback.
     *
     * Muxed (video+audio) is reported separately, never as the primary pick: it forces a video
     * decoder and googlevideo often serves it truncated, so the caller only uses it when every
     * other option (the remaining clients, then the fallback) is exhausted. Callers that will save
     * the bytes (downloads, Wrapped analysis) must therefore never read [DirectFormats.muxed].
     */
    private fun PlayerResponse.pickDirectFormats(lowBandwidth: Boolean): DirectFormats {
        val streamingData = streamingData ?: return DirectFormats(null, null)
        val directAudio =
            streamingData.adaptiveFormats
                .filter { it.isAudio && it.hasSignedUrl() }
                .sortedBy { it.bitrate }
                .let { candidates -> candidates.filter { it.isOriginal }.ifEmpty { candidates } }
        val audioOnly =
            directAudio
                .takeIf { it.isNotEmpty() }
                ?.let { if (lowBandwidth) it.first() else it.last() }

        // Some clients only hand back muxed (video+audio) formats with a signed url.
        val muxed =
            streamingData.formats
                .orEmpty()
                .filter { it.hasSignedUrl() }
                .sortedBy { it.bitrate }
                .takeIf { it.isNotEmpty() }
                ?.let { if (lowBandwidth) it.first() else it.last() }
        return DirectFormats(audioOnly, muxed)
    }

    /** The two kinds of direct format a client can offer; see [pickDirectFormats]. */
    private class DirectFormats(
        val audioOnly: PlayerResponse.StreamingData.Format?,
        val muxed: PlayerResponse.StreamingData.Format?,
    )

    private fun PlayerResponse.toPlaybackData(
        format: PlayerResponse.StreamingData.Format,
        client: YouTubeClient,
    ): InnerTubeXPlayer.PlaybackData {
        val audioConfig = playerConfig?.audioConfig
        val details = videoDetails
        return InnerTubeXPlayer.PlaybackData(
            audioConfig =
                if (audioConfig == null || (audioConfig.loudnessDb == null && audioConfig.perceptualLoudnessDb == null)) {
                    null
                } else {
                    PlayerResponse.PlayerConfig.AudioConfig(
                        audioConfig.loudnessDb,
                        audioConfig.perceptualLoudnessDb,
                    )
                },
            videoDetails =
                details?.let {
                    PlayerResponse.VideoDetails(
                        videoId = it.videoId,
                        title = it.title,
                        author = it.author,
                        channelId = it.channelId,
                        lengthSeconds = it.lengthSeconds,
                        musicVideoType = it.musicVideoType,
                        viewCount = it.viewCount,
                        thumbnail =
                            PlayerThumbnails(
                                it.thumbnail.thumbnails.map { thumbnail ->
                                    PlayerThumbnail(thumbnail.url, thumbnail.width, thumbnail.height)
                                },
                            ),
                    )
                },
            playbackTracking =
                playbackTracking?.let { tracking ->
                    PlayerResponse.PlaybackTracking(
                        videostatsPlaybackUrl =
                            tracking.videostatsPlaybackUrl?.baseUrl
                                ?.let(PlayerResponse.PlaybackTracking::VideostatsPlaybackUrl),
                        videostatsWatchtimeUrl =
                            tracking.videostatsWatchtimeUrl?.baseUrl
                                ?.let(PlayerResponse.PlaybackTracking::VideostatsWatchtimeUrl),
                        atrUrl = null,
                    )
                },
            format = format,
            streamUrl = format.url.orEmpty(),
            streamExpiresInSeconds = streamingData?.expiresInSeconds ?: DEFAULT_STREAM_TTL_SECONDS,
            streamClient = client.clientName,
            // Direct googlevideo URLs are fetched with the same client identity that signed them.
            streamHeaders = mapOf("User-Agent" to client.userAgent),
            requireBoundedRange = false,
            rangeChunkSizeBytes = 0L,
            useRangeChunks = false,
        )
    }
}
