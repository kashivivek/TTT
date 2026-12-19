package online.tvtime.app.data

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Count
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Same numbers as the web profile (src/app/profile/page.tsx): ~45 min an episode, ~120 min a movie. */
data class Stats(val episodes: Long, val movies: Long, val tracked: Long) {
    val tvTime get() = split(episodes * 45)
    val movieTime get() = split(movies * 120)

    /** Months / days / hours, with a month counted as 30 days like the web. */
    data class Span(val months: Long, val days: Long, val hours: Long)

    private fun split(minutes: Long): Span {
        val h = minutes / 60
        return Span(h / (24 * 30), (h % (24 * 30)) / 24, h % 24)
    }
}

data class HistoryItem(val tmdbId: Int, val mediaType: String, val name: String, val posterPath: String?)

/** One episode in the Upcoming calendar (src/app/calendar/page.tsx). */
data class CalendarEntry(val tmdbId: Int, val showName: String, val backdrop: String?, val episode: EpisodeRef)

data class CalendarData(val tracked: Int, val upcoming: List<CalendarEntry>, val recent: List<CalendarEntry>)

object ProfileRepo {
    private val db get() = Backend.supabase

    fun displayName(): String {
        val user = db.auth.currentUserOrNull() ?: return ""
        val meta = user.userMetadata
        return meta?.get("display_name")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: meta?.get("full_name")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@").orEmpty()
    }

    suspend fun stats(userId: String): Stats = coroutineScope {
        val episodes = async { count("watch_history", userId, "tv") }
        val movies = async { count("watch_history", userId, "movie") }
        val tracked = async { count("tracked_shows", userId, null) }
        Stats(episodes.await(), movies.await(), tracked.await())
    }

    private suspend fun count(table: String, userId: String, mediaType: String?): Long =
        db.from(table).select(Columns.list("user_id")) {
            limit(1) // only the count (Content-Range header) is used
            count(Count.EXACT)
            filter {
                eq("user_id", userId)
                if (mediaType != null) eq("media_type", mediaType)
            }
        }.countOrNull() ?: 0

    /** The 20 most recent different titles the user watched, with posters (same as the web History tab). */
    suspend fun recentHistory(userId: String): List<HistoryItem> = coroutineScope {
        val rows = db.from("watch_history").select(Columns.list("tmdb_id", "media_type", "watched_at")) {
            filter { eq("user_id", userId) }
            order("watched_at", Order.DESCENDING)
            limit(100)
        }.decodeList<WatchRow>()
        val unique = rows.distinctBy { "${it.mediaType}_${it.tmdbId}" }.take(20)
        unique.map { r ->
            async {
                runCatching {
                    if (r.mediaType == "movie") TitleRepo.movieBasic(r.tmdbId).let { HistoryItem(r.tmdbId, "movie", it.title, it.posterPath ?: it.backdropPath) }
                    else TitleRepo.showBasic(r.tmdbId).let { HistoryItem(r.tmdbId, "tv", it.name, it.posterPath ?: it.backdropPath) }
                }.getOrNull()
            }
        }.mapNotNull { it.await() }
    }

    /** Episodes airing in the next 60 days and in the last 7, from shows the user tracks. */
    suspend fun calendar(userId: String): CalendarData = coroutineScope {
        val rows = db.from("tracked_shows").select(Columns.list("tmdb_id", "name", "backdrop_path", "media_type")) {
            filter {
                eq("user_id", userId)
                isIn("media_type", listOf("tv", "awaiting", "completed"))
            }
        }.decodeList<CalendarRow>()
        val today = Progress.today()
        val until = shiftDays(60)
        val since = shiftDays(-7)
        val gate = Semaphore(6)
        val results = rows.map { row ->
            async {
                gate.withPermit {
                    runCatching { TitleRepo.showBasic(row.tmdbId) }.getOrNull()?.let { d ->
                        val name = d.name.ifBlank { row.name }
                        val backdrop = d.backdropPath ?: row.backdropPath
                        val up = d.nextEpisodeToAir?.takeIf { e -> e.airDate != null && e.airDate >= today && e.airDate <= until }
                        val past = d.lastEpisodeToAir?.takeIf { e -> e.airDate != null && e.airDate >= since && e.airDate < today }
                        Pair(up?.let { CalendarEntry(row.tmdbId, name, backdrop, it) }, past?.let { CalendarEntry(row.tmdbId, name, backdrop, it) })
                    }
                }
            }
        }.mapNotNull { it.await() }
        CalendarData(
            tracked = rows.size,
            upcoming = results.mapNotNull { it.first }.sortedBy { it.episode.airDate },
            recent = results.mapNotNull { it.second }.sortedByDescending { it.episode.airDate },
        )
    }

    fun shiftDays(days: Int): String {
        val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, days) }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
    }

    /** "Today", "Tomorrow", "Yesterday" or "Friday, Dec 19", like the web calendar. */
    fun formatDay(iso: String): String = when (iso) {
        Progress.today() -> "Today"
        shiftDays(1) -> "Tomorrow"
        shiftDays(-1) -> "Yesterday"
        else -> runCatching {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!
            SimpleDateFormat("EEEE, MMM d", Locale.US).format(d)
        }.getOrDefault(iso)
    }

    // --- Notification preferences (public.notification_preferences, same as NotificationSettings.tsx) ---

    suspend fun notificationPrefs(userId: String): NotificationPrefs? =
        db.from("notification_preferences").select(Columns.list("email_enabled", "push_enabled")) {
            filter { eq("user_id", userId) }
        }.decodeList<NotificationPrefs>().firstOrNull()

    suspend fun savePrefs(userId: String, email: Boolean? = null, push: Boolean? = null) {
        val row = buildMap<String, kotlinx.serialization.json.JsonElement> {
            put("user_id", kotlinx.serialization.json.JsonPrimitive(userId))
            put("updated_at", kotlinx.serialization.json.JsonPrimitive(Progress.nowIso()))
            email?.let { put("email_enabled", kotlinx.serialization.json.JsonPrimitive(it)) }
            push?.let { put("push_enabled", kotlinx.serialization.json.JsonPrimitive(it)) }
        }
        db.from("notification_preferences").upsert(kotlinx.serialization.json.JsonObject(row)) { onConflict = "user_id" }
    }

    @Serializable
    data class NotificationPrefs(
        @SerialName("email_enabled") val email: Boolean = false,
        @SerialName("push_enabled") val push: Boolean = false,
    )

    @Serializable
    private data class WatchRow(
        @SerialName("tmdb_id") val tmdbId: Int,
        @SerialName("media_type") val mediaType: String,
    )

    @Serializable
    private data class CalendarRow(
        @SerialName("tmdb_id") val tmdbId: Int,
        val name: String = "",
        @SerialName("backdrop_path") val backdropPath: String? = null,
    )
}
