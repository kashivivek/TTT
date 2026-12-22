package online.tvtime.app.data

import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import kotlinx.serialization.Serializable

/**
 * Trivia Party, wire-compatible with the website (src/lib/trivia/types.ts + room.ts):
 * one Supabase Realtime channel "trivia:<CODE>", the host broadcasts "state", phones send "hello" and
 * "answer", presence = who is in the room. A native phone can join a web host and the other way round.
 */
object Trivia {
    const val QUESTION_MS = 20_000L
    const val REVEAL_MS = 8_000L
    const val CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ" // no I, L, O: easy to read out loud

    /** Six clearly different colours, same order as the web. */
    private val PLAYER_COLORS = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF9887EF)
    private val PLAYER_HEX = listOf("#338ced", "#e76624", "#00a888", "#d28e05", "#e24d8b", "#9887ef")

    /** Answer colours + shapes, so colour is never the only cue. */
    val OPTION_COLORS = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05)
    val OPTION_SHAPES = listOf("▲", "◆", "●", "■")

    val CUSTOM_EXAMPLES = listOf("90s sitcoms", "Shah Rukh Khan movies", "Christopher Nolan", "Anime everyone knows", "Pixar", "Crime shows on Netflix")
    const val MAX_PROMPT = 120

    data class Pack(val id: String, val name: String, val description: String, val emoji: String, val needsAccount: Boolean = false)

    val PACKS = listOf(
        Pack("trending", "Trending now", "This week's biggest movies and shows", "🔥"),
        Pack("doomsday", "Avengers: Doomsday", "Doomsday and the Avengers films before it", "🛡️"),
        Pack("dune", "Dune", "Arrakis on film and TV, 1984 to Part Three", "🏜️"),
        Pack("bollywood", "Bollywood", "Popular Hindi movies", "🎬"),
        Pack("sitcoms", "Sitcoms", "The comedies everyone has seen", "😂"),
        Pack("marvel", "Marvel", "The Marvel movies", "🦸"),
        Pack("watchlist", "Our watchlist", "Built from the shows you track", "⭐", needsAccount = true),
    )

    fun newCode(): String = (1..4).map { CODE_CHARS.random() }.joinToString("")

    fun cleanCode(value: String): String = value.uppercase().filter { it in CODE_CHARS }.take(4)

    /** Same hash as colorFor() on the web, so a player has the same colour on every screen. */
    private fun colorIndex(id: String): Int {
        var h = 0L
        for (ch in id) h = (h * 31 + ch.code) and 0xFFFFFFFFL
        return (h % PLAYER_COLORS.size).toInt()
    }

    fun colorFor(id: String): Long = PLAYER_COLORS[colorIndex(id)]
    fun colorHexFor(id: String): String = PLAYER_HEX[colorIndex(id)]

    fun points(remainingMs: Long, durationMs: Long): Int {
        val speed = (remainingMs.toDouble() / durationMs).coerceIn(0.0, 1.0)
        return (Math.round((500 + 500 * speed) / 10) * 10).toInt()
    }

    fun joinRoom(code: String, presenceKey: String): RealtimeChannel =
        Backend.supabase.channel("trivia:$code") {
            broadcast {
                receiveOwnBroadcasts = false
                acknowledgeBroadcasts = false
            }
            presence { key = presenceKey }
        }

    /**
     * Broadcasts with every field present, defaults and nulls included: the website's /play reads
     * state.standings etc. without checks, so an omitted empty list would break web players.
     */
    private val wire = kotlinx.serialization.json.Json { encodeDefaults = true; explicitNulls = true }

    suspend inline fun <reified T> send(channel: RealtimeChannel, event: String, message: T) {
        channel.broadcast(event, wireObject(message))
    }

    inline fun <reified T> wireObject(message: T): kotlinx.serialization.json.JsonObject =
        wireJson().encodeToJsonElement(kotlinx.serialization.serializer<T>(), message) as kotlinx.serialization.json.JsonObject

    fun wireJson() = wire

    suspend fun leave(channel: RealtimeChannel?) {
        channel ?: return
        runCatching { channel.unsubscribe() }
        runCatching { Backend.supabase.realtime.removeChannel(channel) }
    }

    // --- Messages (field names match the web's HostState / AnswerMsg) ---

    @Serializable
    data class Question(
        val kind: String = "",
        val prompt: String,
        val image: String? = null,
        val blur: Boolean = false,
        val options: List<String>,
        val answer: Int = -1, // only on the host; never broadcast before the reveal
    )

    @Serializable
    data class PublicQuestion(
        val kind: String = "",
        val prompt: String,
        val image: String? = null,
        val blur: Boolean = false,
        val options: List<String>,
    )

    @Serializable
    data class Standing(val id: String, val name: String, val color: String, val score: Int, val delta: Int, val choice: Int? = null)

    @Serializable
    data class Reveal(val answer: Int, val counts: List<Int>)

    @Serializable
    data class HostState(
        val phase: String, // lobby | question | reveal | final
        val pack: String,
        val title: String,
        val index: Int,
        val total: Int,
        val question: PublicQuestion? = null,
        val durationMs: Long = QUESTION_MS,
        val remainingMs: Long = QUESTION_MS,
        val answered: Int = 0,
        val reveal: Reveal? = null,
        val standings: List<Standing> = emptyList(),
    )

    @Serializable
    data class AnswerMsg(val id: String, val index: Int, val choice: Int)

    @Serializable
    data class Hello(val id: String)

    @Serializable
    data class QuestionsResponse(val questions: List<Question> = emptyList(), val title: String? = null, val error: String? = null)
}
