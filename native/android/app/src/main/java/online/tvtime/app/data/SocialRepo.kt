package online.tvtime.app.data

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant

/** Emotions after an episode: same labels as EMOTIONS in src/lib/types.ts (stored in watch_history.emotion). */
val EMOTIONS = listOf(
    "Happy" to "😊", "Confusing" to "😕", "Sad" to "😢", "Scary" to "😱",
    "Frustrated" to "😤", "Shocking" to "😲", "Exciting" to "🤩", "Boring" to "😴",
)

/** Community reactions: same ids as REACTIONS in src/components/CommunityTab.tsx. */
val REACTIONS = listOf("like" to "👍", "love" to "❤️", "funny" to "😂", "downvote" to "👎")

const val MAX_COMMENT = 2000

data class MyReview(val rating: Double, val text: String)

data class Comment(
    val id: String,
    val userId: String,
    val text: String,
    val createdAt: String,
    val spoiler: Boolean,
    val author: String,
    val counts: Map<String, Int>,
    val mine: String?,
)

/** Saved titles shown in the profile tabs. */
data class SavedTitle(val tmdbId: Int, val mediaType: String, val name: String, val posterPath: String?, val rating: Double? = null, val review: String? = null)

/**
 * Favourites, ratings, reviews, community comments, episode emotions and watch country.
 * Mirrors FavoriteButton, ReviewEditor, CommunityTab and the dashboard's emotion prompt on the web.
 */
object SocialRepo {
    private val db get() = Backend.supabase

    // --- Favourites (user_favorites) ---

    suspend fun isFavourite(userId: String, tmdbId: Int, type: String): Boolean =
        db.from("user_favorites").select(Columns.list("tmdb_id")) {
            filter { eq("user_id", userId); eq("tmdb_id", tmdbId); eq("media_type", type) }
            limit(1)
        }.decodeList<IdRow>().isNotEmpty()

    suspend fun setFavourite(userId: String, tmdbId: Int, type: String, on: Boolean) {
        if (on) db.from("user_favorites").insert(TitleKey(userId, tmdbId, type))
        else db.from("user_favorites").delete { filter { eq("user_id", userId); eq("tmdb_id", tmdbId); eq("media_type", type) } }
    }

    // --- Rating + review (user_ratings; rating_value is text, 0.5 steps out of 5) ---

    suspend fun myReview(userId: String, tmdbId: Int, type: String): MyReview? =
        db.from("user_ratings").select(Columns.list("id", "rating_value", "review_text")) {
            filter { eq("user_id", userId); eq("tmdb_id", tmdbId); eq("media_type", type) }
            limit(1)
        }.decodeList<RatingRow>().firstOrNull()?.let {
            MyReview(it.ratingValue?.toDoubleOrNull() ?: 0.0, it.reviewText.orEmpty())
        }

    suspend fun saveReview(userId: String, tmdbId: Int, type: String, rating: Double, text: String) {
        val payload = RatingWrite(userId, tmdbId, type, if (rating > 0) ratingText(rating) else null, text.trim().ifBlank { null })
        val existing = db.from("user_ratings").select(Columns.list("id")) {
            filter { eq("user_id", userId); eq("tmdb_id", tmdbId); eq("media_type", type) }
            limit(1)
        }.decodeList<RatingRow>().firstOrNull()
        if (existing?.id != null) {
            db.from("user_ratings").update(payload) { filter { eq("id", existing.id.jsonPrimitive.content) } }
        } else if (payload.ratingValue != null || payload.reviewText != null) {
            db.from("user_ratings").insert(payload)
        }
    }

    /** "4" or "3.5", like String(rating) on the web. */
    private fun ratingText(r: Double) = if (r % 1.0 == 0.0) r.toInt().toString() else r.toString()

    // --- Community comments (user_comments, comment_reactions, comment_reports, profiles) ---

    suspend fun comments(tmdbId: Int, type: String, userId: String): List<Comment> = coroutineScope {
        val rows = db.from("user_comments").select {
            filter {
                eq("tmdb_id", tmdbId); eq("media_type", type)
                filterNot("comment_text", FilterOperator.LIKE, "__TTT_REVIEW__:%")
            }
            order("created_at", Order.DESCENDING)
            limit(30)
        }.decodeList<CommentRow>()
        if (rows.isEmpty()) return@coroutineScope emptyList()
        val ids = rows.map { it.id.jsonPrimitive.content }
        val names = async {
            db.from("profiles").select(Columns.list("id", "display_name")) {
                filter { isIn("id", rows.map { it.userId }.distinct()) }
            }.decodeList<ProfileRow>().mapNotNull { p -> p.displayName?.takeIf { it.isNotBlank() }?.let { p.id to it } }.toMap()
        }
        val reactions = async {
            db.from("comment_reactions").select(Columns.list("comment_id", "user_id", "reaction")) {
                filter { isIn("comment_id", ids) }
            }.decodeList<ReactionRow>()
        }
        val n = names.await()
        val r = reactions.await()
        rows.map { c ->
            val id = c.id.jsonPrimitive.content
            val mine = r.filter { it.commentId == id }
            Comment(
                id = id, userId = c.userId, text = c.commentText, createdAt = c.createdAt, spoiler = c.isSpoiler == true,
                author = n[c.userId] ?: "Anonymous viewer",
                counts = mine.groupingBy { it.reaction }.eachCount(),
                mine = mine.firstOrNull { it.userId == userId }?.reaction,
            )
        }
    }

    suspend fun postComment(userId: String, tmdbId: Int, type: String, text: String, spoiler: Boolean) {
        db.from("user_comments").insert(CommentWrite(userId, tmdbId, type, text.trim().take(MAX_COMMENT), spoiler))
    }

    suspend fun react(userId: String, commentId: String, reaction: String?) {
        if (reaction == null) db.from("comment_reactions").delete { filter { eq("comment_id", commentId); eq("user_id", userId) } }
        else db.from("comment_reactions").upsert(ReactionWrite(commentId, userId, reaction)) { onConflict = "comment_id,user_id" }
    }

    suspend fun deleteComment(userId: String, commentId: String) {
        db.from("user_comments").delete { filter { eq("id", commentId); eq("user_id", userId) } }
    }

    suspend fun report(userId: String, commentId: String, reason: String) {
        db.from("comment_reports").upsert(ReportWrite(commentId, userId, reason.take(500))) { onConflict = "comment_id,user_id" }
    }

    /** The name other viewers see. Empty means the user must pick one before posting (like the web). */
    suspend fun publicName(userId: String): String =
        db.from("profiles").select(Columns.list("id", "display_name")) { filter { eq("id", userId) } }
            .decodeList<ProfileRow>().firstOrNull()?.displayName?.takeIf { it.isNotBlank() }
            ?: db.auth.currentUserOrNull()?.userMetadata?.get("display_name")?.jsonPrimitive?.content.orEmpty()

    suspend fun savePublicName(userId: String, name: String) {
        val clean = name.trim().take(40)
        db.from("profiles").upsert(ProfileWrite(userId, clean, Instant.now().toString()))
        db.auth.updateUser { data = buildJsonObject { put("display_name", clean) } }
    }

    // --- Episode emotion (watch_history.emotion) and the 1-week snooze in user metadata ---

    fun shouldAskEmotion(): Boolean {
        val until = db.auth.currentUserOrNull()?.userMetadata?.get("snooze_feedback_until")?.jsonPrimitive?.content
        return until == null || runCatching { Instant.parse(until).isBefore(Instant.now()) }.getOrDefault(true)
    }

    suspend fun setEmotion(userId: String, tmdbId: Int, season: Int, episode: Int, emotion: String) {
        db.from("watch_history").update(buildJsonObject { put("emotion", emotion) }) {
            filter { eq("user_id", userId); eq("tmdb_id", tmdbId); eq("season_number", season); eq("episode_number", episode) }
        }
    }

    suspend fun snoozeEmotion() {
        val until = Instant.now().plusSeconds(7 * 86400L).toString()
        db.auth.updateUser { data = buildJsonObject { put("snooze_feedback_until", until) } }
    }

    // --- Watch country (user_preferences.watch_country) ---

    suspend fun saveCountry(userId: String, country: String) {
        db.from("user_preferences").upsert(buildJsonObject {
            put("user_id", userId); put("watch_country", country); put("updated_at", Instant.now().toString())
        }) { onConflict = "user_id" }
    }

    // --- Profile tabs ---

    suspend fun favourites(userId: String): List<SavedTitle> {
        val rows = db.from("user_favorites").select(Columns.list("tmdb_id", "media_type")) { filter { eq("user_id", userId) } }
            .decodeList<KeyRow>()
        return enrich(rows.map { it.tmdbId to it.mediaType }) { id, type, name, poster -> SavedTitle(id, type, name, poster) }
    }

    suspend fun reviews(userId: String): List<SavedTitle> {
        val rows = db.from("user_ratings").select(Columns.list("tmdb_id", "media_type", "rating_value", "review_text", "created_at")) {
            filter { eq("user_id", userId) }
            order("created_at", Order.DESCENDING)
            limit(20)
        }.decodeList<RatingRow>()
        val byKey = rows.associateBy { "${it.mediaType}_${it.tmdbId}" }
        return enrich(rows.mapNotNull { r -> r.tmdbId?.let { it to r.mediaType.orEmpty() } }) { id, type, name, poster ->
            val r = byKey["${type}_$id"]
            SavedTitle(id, type, name, poster, r?.ratingValue?.toDoubleOrNull(), r?.reviewText)
        }
    }

    private suspend fun enrich(keys: List<Pair<Int, String>>, make: (Int, String, String, String?) -> SavedTitle): List<SavedTitle> = coroutineScope {
        keys.distinct().map { (id, type) ->
            async {
                runCatching {
                    if (type == "movie") TitleRepo.movieBasic(id).let { make(id, "movie", it.title, it.posterPath) }
                    else TitleRepo.showBasic(id).let { make(id, "tv", it.name, it.posterPath) }
                }.getOrNull()
            }
        }.mapNotNull { it.await() }
    }

    // --- Rows ---

    @Serializable private data class IdRow(@SerialName("tmdb_id") val tmdbId: Int)
    @Serializable private data class KeyRow(@SerialName("tmdb_id") val tmdbId: Int, @SerialName("media_type") val mediaType: String)
    @Serializable private data class TitleKey(
        @SerialName("user_id") val userId: String, @SerialName("tmdb_id") val tmdbId: Int, @SerialName("media_type") val mediaType: String,
    )
    @Serializable private data class RatingRow(
        val id: JsonElement? = null,
        @SerialName("tmdb_id") val tmdbId: Int? = null,
        @SerialName("media_type") val mediaType: String? = null,
        @SerialName("rating_value") val ratingValue: String? = null,
        @SerialName("review_text") val reviewText: String? = null,
    )
    @Serializable private data class RatingWrite(
        @SerialName("user_id") val userId: String, @SerialName("tmdb_id") val tmdbId: Int, @SerialName("media_type") val mediaType: String,
        @SerialName("rating_value") val ratingValue: String?, @SerialName("review_text") val reviewText: String?,
    )
    @Serializable private data class CommentRow(
        val id: JsonElement,
        @SerialName("user_id") val userId: String,
        @SerialName("comment_text") val commentText: String = "",
        @SerialName("created_at") val createdAt: String = "",
        @SerialName("is_spoiler") val isSpoiler: Boolean? = false,
    )
    @Serializable private data class CommentWrite(
        @SerialName("user_id") val userId: String, @SerialName("tmdb_id") val tmdbId: Int, @SerialName("media_type") val mediaType: String,
        @SerialName("comment_text") val commentText: String, @SerialName("is_spoiler") val isSpoiler: Boolean,
    )
    @Serializable private data class ProfileRow(val id: String, @SerialName("display_name") val displayName: String? = null)
    @Serializable private data class ProfileWrite(val id: String, @SerialName("display_name") val displayName: String, @SerialName("updated_at") val updatedAt: String)
    @Serializable private data class ReactionRow(@SerialName("comment_id") val commentId: String, @SerialName("user_id") val userId: String, val reaction: String)
    @Serializable private data class ReactionWrite(@SerialName("comment_id") val commentId: String, @SerialName("user_id") val userId: String, val reaction: String)
    @Serializable private data class ReportWrite(@SerialName("comment_id") val commentId: String, @SerialName("user_id") val userId: String, val reason: String)
}

