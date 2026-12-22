package online.tvtime.app.data

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Count
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Same badges, in the same order, as BADGES in src/lib/badges.ts. Names are stored in user_badges.badge_name. */
data class BadgeDef(val name: String, val emoji: String, val description: String, val earned: (BadgeStats) -> Boolean)

data class BadgeStats(val episodes: Long, val movies: Long, val completedShows: Long, val longestStreak: Int, val reviews: Long, val comments: Long)

val BADGES = listOf(
    BadgeDef("First Episode", "🎬", "Watch your first episode") { it.episodes >= 1 },
    BadgeDef("Binge Starter", "📺", "Watch 100 episodes") { it.episodes >= 100 },
    BadgeDef("Couch Commander", "🛋️", "Watch 500 episodes") { it.episodes >= 500 },
    BadgeDef("Screen Legend", "🏆", "Watch 1,000 episodes") { it.episodes >= 1000 },
    BadgeDef("Movie Buff", "🍿", "Watch 10 movies") { it.movies >= 10 },
    BadgeDef("Cinephile", "🎥", "Watch 50 movies") { it.movies >= 50 },
    BadgeDef("Finisher", "✅", "Complete 5 shows") { it.completedShows >= 5 },
    BadgeDef("On a Roll", "🔥", "Watch something 7 days in a row") { it.longestStreak >= 7 },
    BadgeDef("Unstoppable", "⚡", "Watch something 30 days in a row") { it.longestStreak >= 30 },
    BadgeDef("Critic", "✍️", "Rate or review 5 titles") { it.reviews >= 5 },
    BadgeDef("Conversation Starter", "💬", "Post your first community comment") { it.comments >= 1 },
)

/** Imported TV Time badges are not in the list: they get a medal, like badgeMeta() on the web. */
fun badgeEmoji(name: String) = BADGES.firstOrNull { it.name == name }?.emoji ?: "🏅"
fun badgeDescription(name: String) = BADGES.firstOrNull { it.name == name }?.description ?: "Imported from TV Time"

data class EarnedBadge(val name: String, val earnedAt: String)
data class Streak(val current: Int, val longest: Int)
data class Recap(val year: Int, val episodes: Int, val movies: Int, val hours: Int, val topShows: List<String>)
data class InsightsData(val streak: Streak, val recap: Recap, val badges: List<EarnedBadge>)

/** Port of ProfileInsights.tsx: streak, "your year so far", and awarding newly earned badges. */
object Insights {
    private val db get() = Backend.supabase
    private const val PAGE = 1000L
    private const val MAX_PAGES = 20

    /** Postgres returns "2026-12-22T21:50:40.123+00:00"; Instant.parse on Android only accepts "Z". */
    fun parseTime(t: String): Instant? =
        runCatching { java.time.OffsetDateTime.parse(t).toInstant() }.getOrNull() ?: runCatching { Instant.parse(t) }.getOrNull()

    /** Current and longest run of consecutive local days with at least one watch (computeStreaks). */
    fun streaks(timestamps: List<String>, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): Streak {
        val days = timestamps.mapNotNull { t -> parseTime(t)?.atZone(zone)?.toLocalDate() }.toSet()
        if (days.isEmpty()) return Streak(0, 0)
        val sorted = days.sorted()
        var longest = 1
        var run = 1
        for (i in 1 until sorted.size) {
            run = if (sorted[i - 1].plusDays(1) == sorted[i]) run + 1 else 1
            longest = maxOf(longest, run)
        }
        var cursor = if (today in days) today else today.minusDays(1)
        var current = 0
        while (cursor in days) { current++; cursor = cursor.minusDays(1) }
        return Streak(current, longest)
    }

    suspend fun load(userId: String): InsightsData = coroutineScope {
        val zone = ZoneId.systemDefault()
        val now = LocalDate.now(zone)
        val yearStart = LocalDate.of(now.year, 1, 1).atStartOfDay(zone).toInstant()
        val since = minOf(yearStart, Instant.now().minusSeconds(400L * 86400))

        val rows = mutableListOf<HistoryRow>()
        for (page in 0 until MAX_PAGES) {
            val batch = db.from("watch_history").select(Columns.list("tmdb_id", "media_type", "watched_at")) {
                filter { eq("user_id", userId); gte("watched_at", since.toString()) }
                order("watched_at", Order.DESCENDING)
                range(page * PAGE, page * PAGE + PAGE - 1)
            }.decodeList<HistoryRow>()
            rows += batch
            if (batch.size < PAGE) break
        }

        val streak = streaks(rows.mapNotNull { it.watchedAt }, zone, now)
        val thisYear = rows.filter { r -> r.watchedAt?.let { parseTime(it)?.atZone(zone)?.year } == now.year }
        val eps = thisYear.filter { it.mediaType == "tv" }
        val movies = thisYear.count { it.mediaType == "movie" }
        val topIds = eps.groupingBy { it.tmdbId }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
        val topShows = topIds.map { id -> async { runCatching { TitleRepo.showBasic(id).name }.getOrNull() } }.mapNotNull { it.await() }
        val recap = Recap(now.year, eps.size, movies, Math.round((eps.size * 45 + movies * 120) / 60.0).toInt(), topShows)

        val badges = awardBadges(userId, streak.longest)
        InsightsData(streak, recap, badges)
    }

    /** Inserts badges the user has earned but not yet received; returns all earned badges, newest first. */
    private suspend fun awardBadges(userId: String, longestStreak: Int): List<EarnedBadge> = coroutineScope {
        val tv = async { count("watch_history") { eq("media_type", "tv") } }
        val movies = async { count("watch_history") { eq("media_type", "movie") } }
        val completed = async { count("tracked_shows") { eq("media_type", "completed") } }
        val reviews = async { count("user_ratings") {} }
        val comments = async { count("user_comments") {} }
        val existing = async { earned(userId) }
        val stats = BadgeStats(tv.await(), movies.await(), completed.await(), longestStreak, reviews.await(), comments.await())
        val have = existing.await()
        val names = have.map { it.name }.toSet()
        val fresh = BADGES.filter { it.earned(stats) && it.name !in names }
        if (fresh.isEmpty()) return@coroutineScope have
        val at = Instant.now().toString()
        runCatching { db.from("user_badges").insert(fresh.map { BadgeWrite(userId, it.name, at) }) }
            .fold(onSuccess = { fresh.reversed().map { EarnedBadge(it.name, at) } + have }, onFailure = { have })
    }

    suspend fun earned(userId: String): List<EarnedBadge> =
        db.from("user_badges").select(Columns.list("badge_name", "earned_at")) {
            filter { eq("user_id", userId) }
            order("earned_at", Order.DESCENDING)
        }.decodeList<BadgeRow>().map { EarnedBadge(it.badgeName, it.earnedAt.orEmpty()) }

    private suspend fun count(table: String, extra: io.github.jan.supabase.postgrest.query.filter.PostgrestFilterBuilder.() -> Unit): Long {
        val userId = db.auth.currentUserOrNull()?.id ?: return 0
        return db.from(table).select(Columns.list("user_id")) {
            limit(1)
            count(Count.EXACT)
            filter { eq("user_id", userId); extra() }
        }.countOrNull() ?: 0
    }

    /** Public share link, same query as recapQuery() in src/lib/recap.ts (rendered by /share/recap). */
    fun recapUrl(name: String, recap: Recap, longestStreak: Int): String {
        fun e(v: String) = URLEncoder.encode(v, "UTF-8")
        val q = listOf(
            "name" to name.take(30), "year" to recap.year.toString(), "eps" to recap.episodes.toString(),
            "movies" to recap.movies.toString(), "hours" to recap.hours.toString(), "streak" to longestStreak.toString(),
            "top" to recap.topShows.joinToString("|").take(120),
        ).joinToString("&") { (k, v) -> "$k=${e(v)}" }
        return "${Backend.SITE_URL}/share/recap?$q"
    }

    fun recapText(r: Recap) = "My ${r.year} in TV: ${r.episodes} episodes, ${r.movies} movies, ${r.hours} hours 📺"

    @Serializable private data class HistoryRow(
        @SerialName("tmdb_id") val tmdbId: Int,
        @SerialName("media_type") val mediaType: String? = null,
        @SerialName("watched_at") val watchedAt: String? = null,
    )
    @Serializable private data class BadgeRow(@SerialName("badge_name") val badgeName: String, @SerialName("earned_at") val earnedAt: String? = null)
    @Serializable private data class BadgeWrite(
        @SerialName("user_id") val userId: String, @SerialName("badge_name") val badgeName: String, @SerialName("earned_at") val earnedAt: String,
    )
}
