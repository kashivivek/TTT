package online.tvtime.app.data

import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order

/** The user's tracked shows and movies (RLS limits rows to the signed-in user). */
object LibraryRepo {
    suspend fun tracked(userId: String): List<TrackedShow> =
        Backend.supabase.from("tracked_shows")
            .select(Columns.list("tmdb_id", "name", "media_type", "backdrop_path", "current_season", "current_episode", "episode_title", "updated_at")) {
                filter { eq("user_id", userId) }
                order("updated_at", Order.DESCENDING)
            }
            .decodeList<TrackedShow>()

    suspend fun trending(): List<TmdbItem> =
        Backend.json.decodeFromString<TmdbPage>(Backend.tmdb("/trending/all/week")).results
            .filter { it.mediaType == "tv" || it.mediaType == "movie" }
}
