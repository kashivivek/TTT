package online.tvtime.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram

/**
 * Google TV / Android TV home screen "Continue watching" (Watch Next) row: the user's next episodes.
 * Each card opens https://tvtime.online/shows/<id> in this app. Re-synced every time the TV home loads.
 */
object WatchNext {
    private const val PREFS = "watch_next"
    private const val KEY_IDS = "program_ids"
    private const val MAX = 10

    fun sync(context: Context, upNext: List<TrackedShow>) {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching {
            val resolver = context.contentResolver
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.getStringSet(KEY_IDS, emptySet()).orEmpty().forEach { id ->
                runCatching { resolver.delete(TvContractCompat.buildWatchNextProgramUri(id.toLong()), null, null) }
            }
            val ids = upNext.take(MAX).mapNotNull { show ->
                val program = WatchNextProgram.Builder()
                    .setType(TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE)
                    .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT)
                    .setLastEngagementTimeUtcMillis(System.currentTimeMillis())
                    .setTitle(show.name)
                    .setEpisodeTitle(show.episodeTitle.orEmpty())
                    .setSeasonNumber(show.season ?: 1)
                    .setEpisodeNumber(show.episode ?: 1)
                    .setDescription(show.subtitle)
                    .setPosterArtUri(Uri.parse(Backend.image(show.backdropPath) ?: return@mapNotNull null))
                    .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
                    .setIntentUri(
                        Uri.parse(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("${Backend.SITE_URL}/shows/${show.tmdbId}"))
                                .setPackage(context.packageName)
                                .toUri(android.content.Intent.URI_INTENT_SCHEME)
                        )
                    )
                    .setInternalProviderId(show.tmdbId.toString())
                    .build()
                resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, program.toContentValues())
                    ?.let { ContentUris.parseId(it).toString() }
            }.toSet()
            prefs.edit().putStringSet(KEY_IDS, ids).apply()
        }
    }
}
