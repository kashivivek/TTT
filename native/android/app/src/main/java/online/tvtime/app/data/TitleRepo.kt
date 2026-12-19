package online.tvtime.app.data

import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.async
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Show and movie pages: TMDB details plus the user's own rows (watch_history, tracked_shows).
 * Writes mirror ShowDetailsClient.tsx / MovieDetailsClient.tsx so web and app stay identical.
 */
object TitleRepo {
    private val json get() = Backend.json

    suspend fun show(id: Int): ShowDetails = json.decodeFromString(Backend.tmdb("/tv/$id?append_to_response=credits"))
    suspend fun showBasic(id: Int): ShowDetails = json.decodeFromString(Backend.tmdb("/tv/$id"))
    suspend fun movie(id: Int): MovieDetails = json.decodeFromString(Backend.tmdb("/movie/$id?append_to_response=credits"))
    suspend fun movieBasic(id: Int): MovieDetails = json.decodeFromString(Backend.tmdb("/movie/$id"))
    suspend fun season(id: Int, season: Int): SeasonDetails = json.decodeFromString(Backend.tmdb("/tv/$id/season/$season"))

    suspend fun providers(type: String, id: Int): ProvidersResponse =
        json.decodeFromString(Backend.tmdb("/$type/$id/watch/providers"))

    /** Exact title pages on streaming services (/api/watch-links), keyed like Streaming.Service.key. */
    suspend fun watchLinks(type: String, id: Int): Map<String, String> = runCatching {
        val obj = json.parseToJsonElement(Backend.api("/api/watch-links?type=$type&id=$id")).jsonObject
        (obj["links"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
    }.getOrDefault(emptyMap())

    suspend fun preferredCountry(userId: String): String? = runCatching {
        Backend.supabase.from("user_preferences").select(Columns.list("watch_country")) {
            filter { eq("user_id", userId) }
        }.decodeList<CountryRow>().firstOrNull()?.watchCountry
    }.getOrNull()

    // --- The user's rows ---

    suspend fun trackedRow(userId: String, tmdbId: Int): TrackedShow? =
        Backend.supabase.from("tracked_shows")
            .select(Columns.list("tmdb_id", "name", "media_type", "backdrop_path", "current_season", "current_episode", "episode_title", "updated_at")) {
                filter { eq("user_id", userId); eq("tmdb_id", tmdbId) }
            }.decodeList<TrackedShow>().firstOrNull()

    suspend fun watchedEpisodes(userId: String, tmdbId: Int): Set<EpKey> =
        Backend.supabase.from("watch_history").select(Columns.list("season_number", "episode_number")) {
            filter { eq("user_id", userId); eq("tmdb_id", tmdbId) }
        }.decodeList<HistoryRow>()
            .mapNotNull { r -> if (r.season != null && r.episode != null) EpKey(r.season, r.episode) else null }
            .toSet()

    suspend fun markEpisodes(userId: String, tmdbId: Int, season: Int, episodes: List<Int>) {
        if (episodes.isEmpty()) return
        val at = Progress.nowIso()
        Backend.supabase.from("watch_history").upsert(
            episodes.map { EpisodeWrite(userId, tmdbId, "tv", season, it, at) }
        ) { onConflict = "user_id,tmdb_id,season_number,episode_number" }
    }

    suspend fun unmarkEpisodes(userId: String, tmdbId: Int, season: Int, episodes: List<Int>) {
        if (episodes.isEmpty()) return
        Backend.supabase.from("watch_history").delete {
            filter {
                eq("user_id", userId); eq("tmdb_id", tmdbId); eq("season_number", season)
                isIn("episode_number", episodes)
            }
        }
    }

    /** Recompute "what's next" from the watched set and save it (syncShowPointer on the web). */
    suspend fun syncShowPointer(userId: String, show: ShowDetails, watched: Set<EpKey>): TrackState {
        val latest = watched.maxOrNull()
        val firstSeason = show.seasons.map { it.number }.filter { it >= 1 }.minOrNull() ?: 1
        val state = if (latest != null) Progress.resolveNextAfter(show.id, latest.season, latest.episode)
        else Progress.resolveNextAfter(show.id, firstSeason, 0)
        Backend.supabase.from("tracked_shows").upsert(
            TrackedWrite(userId, show.id, show.name, show.backdropPath, state.mediaType, state.season, state.episode, state.title, Progress.nowIso())
        ) { onConflict = "user_id,tmdb_id" }
        return state
    }

    suspend fun untrack(userId: String, tmdbId: Int) {
        Backend.supabase.from("tracked_shows").delete { filter { eq("user_id", userId); eq("tmdb_id", tmdbId) } }
    }

    // --- Movies ---

    suspend fun movieWatched(userId: String, tmdbId: Int): Boolean =
        Backend.supabase.from("watch_history").select(Columns.list("tmdb_id")) {
            filter { eq("user_id", userId); eq("tmdb_id", tmdbId); eq("media_type", "movie") }
        }.decodeList<IdRow>().isNotEmpty()

    suspend fun trackMovie(userId: String, movie: MovieDetails, watched: Boolean) {
        Backend.supabase.from("tracked_shows").upsert(
            TrackedWrite(userId, movie.id, movie.title, movie.backdropPath, if (watched) "completed_movie" else "movie", 0, 0, "", Progress.nowIso())
        ) { onConflict = "user_id,tmdb_id" }
    }

    suspend fun setMovieWatched(userId: String, movie: MovieDetails, watched: Boolean, tracked: Boolean) {
        val db = Backend.supabase
        if (watched) {
            db.from("watch_history").insert(MovieWrite(userId, movie.id, "movie", Progress.nowIso()))
            trackMovie(userId, movie, watched = true)
        } else {
            db.from("watch_history").delete {
                filter { eq("user_id", userId); eq("tmdb_id", movie.id); eq("media_type", "movie") }
            }
            if (tracked) {
                db.from("tracked_shows").update(MediaTypeUpdate("movie", Progress.nowIso())) {
                    filter { eq("user_id", userId); eq("tmdb_id", movie.id) }
                }
            }
        }
    }

    // --- Rows ---

    @Serializable
    private data class CountryRow(@SerialName("watch_country") val watchCountry: String? = null)

    @Serializable
    private data class HistoryRow(
        @SerialName("season_number") val season: Int? = null,
        @SerialName("episode_number") val episode: Int? = null,
    )

    @Serializable
    private data class IdRow(@SerialName("tmdb_id") val tmdbId: Int)

    @Serializable
    private data class EpisodeWrite(
        @SerialName("user_id") val userId: String,
        @SerialName("tmdb_id") val tmdbId: Int,
        @SerialName("media_type") val mediaType: String,
        @SerialName("season_number") val season: Int,
        @SerialName("episode_number") val episode: Int,
        @SerialName("watched_at") val watchedAt: String,
    )

    @Serializable
    private data class MovieWrite(
        @SerialName("user_id") val userId: String,
        @SerialName("tmdb_id") val tmdbId: Int,
        @SerialName("media_type") val mediaType: String,
        @SerialName("watched_at") val watchedAt: String,
    )

    @Serializable
    private data class TrackedWrite(
        @SerialName("user_id") val userId: String,
        @SerialName("tmdb_id") val tmdbId: Int,
        val name: String,
        @SerialName("backdrop_path") val backdropPath: String?,
        @SerialName("media_type") val mediaType: String,
        @SerialName("current_season") val season: Int,
        @SerialName("current_episode") val episode: Int,
        @SerialName("episode_title") val episodeTitle: String,
        @SerialName("updated_at") val updatedAt: String,
    )

    @Serializable
    private data class MediaTypeUpdate(
        @SerialName("media_type") val mediaType: String,
        @SerialName("updated_at") val updatedAt: String,
    )
}

/** Search and Explore (AI suggestions run on the server, like the website). */
object ExploreRepo {
    suspend fun search(query: String): List<TmdbItem> =
        Backend.json.decodeFromString<TmdbPage>(Backend.tmdb("/search/multi?query=${query.encodeURLParameter()}"))
            .results.filter { it.isTitle }

    @Serializable
    private data class Suggestions(val suggestions: List<TmdbItem> = emptyList())

    @Serializable
    private data class SuggestRequest(val query: String)

    /** POST /api/groq-suggestions. Throws ApiException(429) when the user hits the limit. */
    suspend fun suggest(query: String): List<TmdbItem> =
        Backend.json.decodeFromString<Suggestions>(
            Backend.apiPost("/api/groq-suggestions", Backend.json.encodeToString(SuggestRequest.serializer(), SuggestRequest(query)))
        ).suggestions.filter { it.isTitle }

    @Serializable
    private data class RecentRow(@SerialName("tmdb_id") val tmdbId: Int, @SerialName("media_type") val mediaType: String? = null)

    /** "Suggest me something": same prompt and filtering as handleSuggestMe on the web. */
    suspend fun suggestForMe(userId: String): List<TmdbItem> {
        val db = Backend.supabase
        val recent = db.from("watch_history").select(Columns.list("tmdb_id", "media_type")) {
            filter { eq("user_id", userId) }
            order("watched_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
            limit(50)
        }.decodeList<RecentRow>()
        val trackedIds = db.from("tracked_shows").select(Columns.list("tmdb_id")) {
            filter { eq("user_id", userId) }
        }.decodeList<RecentRow>().map { it.tmdbId }
        val exclude = (recent.map { it.tmdbId } + trackedIds).toSet()

        val recentIds = recent.distinctBy { it.tmdbId }.take(24)
        val titles = kotlinx.coroutines.coroutineScope {
            recentIds.map { r ->
                async {
                    runCatching {
                        if (r.mediaType == "movie") TitleRepo.movie(r.tmdbId).title else TitleRepo.showBasic(r.tmdbId).name
                    }.getOrNull()
                }
            }.mapNotNull { it.await() }
        }.take(12)

        val prompt = "Suggest up to 12 movies or TV shows for this user based on their recent watch history. " +
            "Do NOT recommend anything the user has already watched or is tracking. Recent watches:\n" +
            titles.joinToString("\n") + "\nReturn only a JSON array of title strings."
        return suggest(prompt).filter { it.id !in exclude }
    }
}
