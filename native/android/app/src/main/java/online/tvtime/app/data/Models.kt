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
    val overview: String? = null,
) {
    val displayName: String get() = name ?: title ?: ""
    val year: String get() = (firstAirDate ?: releaseDate).orEmpty().take(4)
    val isTitle: Boolean get() = mediaType == "tv" || mediaType == "movie"
}

@Serializable
data class TmdbPage(val results: List<TmdbItem> = emptyList())

/** Where a tracked_shows row should open: its movie page or its show page. */
val TrackedShow.isMovie: Boolean get() = mediaType == "movie" || mediaType == "completed_movie"

@Serializable
data class Genre(val id: Int, val name: String)

@Serializable
data class CastMember(
    val id: Int,
    val name: String,
    val character: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
data class Credits(val cast: List<CastMember> = emptyList())

@Serializable
data class SeasonSummary(
    @SerialName("season_number") val number: Int,
    @SerialName("episode_count") val episodeCount: Int = 0,
    val name: String = "",
    @SerialName("air_date") val airDate: String? = null,
)

@Serializable
data class ShowDetails(
    val id: Int,
    val name: String,
    val overview: String = "",
    val status: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    val genres: List<Genre> = emptyList(),
    val seasons: List<SeasonSummary> = emptyList(),
    val credits: Credits? = null,
    @SerialName("next_episode_to_air") val nextEpisodeToAir: EpisodeRef? = null,
    @SerialName("last_episode_to_air") val lastEpisodeToAir: EpisodeRef? = null,
) {
    /** Real seasons, without "Specials" (season 0). */
    val mainSeasons: List<SeasonSummary> get() = seasons.filter { it.number > 0 }
}

@Serializable
data class MovieDetails(
    val id: Int,
    val title: String,
    val overview: String = "",
    val status: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    val runtime: Int? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    val genres: List<Genre> = emptyList(),
    val credits: Credits? = null,
)

@Serializable
data class Episode(
    @SerialName("episode_number") val number: Int,
    val name: String = "",
    @SerialName("air_date") val airDate: String? = null,
    val overview: String? = null,
    val runtime: Int? = null,
)

@Serializable
data class SeasonDetails(val episodes: List<Episode> = emptyList())

@Serializable
data class Provider(
    @SerialName("provider_id") val id: Int,
    @SerialName("provider_name") val name: String,
    @SerialName("logo_path") val logoPath: String? = null,
)

@Serializable
data class RegionProviders(
    val link: String? = null,
    val flatrate: List<Provider> = emptyList(),
    val rent: List<Provider> = emptyList(),
    val buy: List<Provider> = emptyList(),
)

@Serializable
data class ProvidersResponse(val results: Map<String, RegionProviders> = emptyMap())

/** TMDB next_episode_to_air / last_episode_to_air. */
@Serializable
data class EpisodeRef(
    @SerialName("season_number") val season: Int = 0,
    @SerialName("episode_number") val episode: Int = 0,
    val name: String = "",
    @SerialName("air_date") val airDate: String? = null,
)
