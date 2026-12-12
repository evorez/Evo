package com.evo.evorez.media

/**
 * Pure Kotlin contract for MediaSession playback actions and privacy-safe metadata.
 */
object MediaSessionContract {

    // Mirrors android.media.session.PlaybackState bitmask constants so JVM unit tests can verify cleanly.
    const val ACTION_STOP: Long = 1L shl 0
    const val ACTION_PAUSE: Long = 1L shl 1
    const val ACTION_PLAY: Long = 1L shl 2
    const val ACTION_REWIND: Long = 1L shl 3
    const val ACTION_FAST_FORWARD: Long = 1L shl 6
    const val ACTION_SEEK_TO: Long = 1L shl 8
    const val ACTION_PLAY_PAUSE: Long = 1L shl 9

    data class ResolvedMetadata(
        val title: String,
        val artist: String,
        val durationMs: Long,
        val includeArtwork: Boolean
    )

    fun computeSupportedActionsMask(isSeekable: Boolean): Long {
        val base = ACTION_PLAY_PAUSE or ACTION_PLAY or ACTION_PAUSE or ACTION_STOP
        return if (isSeekable) {
            base or ACTION_SEEK_TO or ACTION_REWIND or ACTION_FAST_FORWARD
        } else {
            base
        }
    }

    fun resolveMetadata(
        isIncognito: Boolean,
        mediaTitle: String,
        mediaArtist: String,
        host: String,
        durationSec: Float,
        defaultTitle: String,
        incognitoTitle: String,
        incognitoSubtitle: String,
        appName: String
    ): ResolvedMetadata {
        if (isIncognito) {
            return ResolvedMetadata(
                title = incognitoTitle,
                artist = incognitoSubtitle,
                durationMs = -1L,
                includeArtwork = false
            )
        }
        val safeTitle = mediaTitle.trim().ifBlank { defaultTitle }
        val safeArtist = mediaArtist.trim().ifBlank {
            host.trim().ifBlank { appName }
        }
        val durationMs = if (durationSec > 0f && durationSec.isFinite()) {
            (durationSec * 1000f).toLong()
        } else {
            -1L
        }
        return ResolvedMetadata(
            title = safeTitle,
            artist = safeArtist,
            durationMs = durationMs,
            includeArtwork = true
        )
    }
}
