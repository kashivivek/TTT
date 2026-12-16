package online.tvtime.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Row of public.tracked_shows (see src/lib/progress.ts for what media_type means). */
@Serializable
data class TrackedShow(
    @SerialName("tmdb_id") val tmdbId: Int,
    val name: String,
    @SerialName("media_type") val mediaType: String,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("current_season") val season: Int? = null,
    @SerialName("current_episode") val episode: Int? = null,
    @SerialName("episode_title") val episodeTitle: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    /** Same wording rules as the web dashboard. */
    val subtitle: String
        get() = when (mediaType) {
            "tv" -> "S${season ?: 1} E${episode ?: 1}" + (episodeTitle?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
            "awaiting" -> AIRS.find(episodeTitle.orEmpty())?.let { "New episode ${it.groupValues[1]}" }
                ?: "Waiting for new episodes"
            "completed" -> "Finished"
            "movie" -> "Movie"
            else -> ""
        }

    private companion object {
        val AIRS = Regex("""^Airs: (\d{4}-\d{2}-\d{2})""")
    }
}

@Serializable
data class TmdbItem(
    val id: Int,
    val name: String? = null,
    val title: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
) {
    val displayName: String get() = name ?: title ?: ""
    val year: String get() = (firstAirDate ?: releaseDate).orEmpty().take(4)
}

@Serializable
data class TmdbPage(val results: List<TmdbItem> = emptyList())
