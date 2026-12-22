package online.tvtime.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.track
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import online.tvtime.app.data.ApiException
import online.tvtime.app.data.Backend
import online.tvtime.app.data.Trivia
import online.tvtime.app.data.Trivia.HostState
import io.ktor.http.encodeURLParameter

data class HostUi(
    val stage: String = "setup", // setup | loading | game
    val pack: String = "trending",
    val count: Int = 10,
    val idea: String = "",
    val title: String = "",
    val error: String = "",
    val code: String = "",
    val joinUrl: String = "",
    val players: Map<String, Player> = emptyMap(),
    val view: HostState? = null,
    val questionStartedAt: Long = 0,
) {
    data class Player(val name: String, val color: Long)
}

/** TV host, a port of src/app/party/page.tsx: runs the questions, timer and scoring. */
class TriviaHostViewModel(private val userId: String, private val platform: String) : ViewModel() {
    private val _ui = MutableStateFlow(HostUi())
    val ui: StateFlow<HostUi> = _ui.asStateFlow()

    private var channel: RealtimeChannel? = null
    private var questions: List<Trivia.Question> = emptyList()
    private val scores = HashMap<String, Triple<Int, Int, Int?>>() // id -> score, delta, choice
    private val answers = HashMap<String, Pair<Int, Long>>() // id -> choice, remaining ms
    private val presence = HashMap<String, HostUi.Player>()
    private var game: HostState? = null
    private var startedAt = 0L
    private var loop: Job? = null

    fun setPack(id: String) = _ui.update { it.copy(pack = id) }
    fun setCount(n: Int) = _ui.update { it.copy(count = n) }
    fun setIdea(v: String) = _ui.update { it.copy(idea = v.take(Trivia.MAX_PROMPT), pack = "custom") }

    private fun send(s: HostState) {
        game = s
        _ui.update { it.copy(view = s) }
        viewModelScope.launch { runCatching { channel?.let { Trivia.send(it, "state", s) } } }
    }

    private fun standings(): List<Trivia.Standing> =
        (presence.keys + scores.keys).toSet().map { id ->
            val p = presence[id]
            val s = scores[id] ?: Triple(0, 0, null)
            Trivia.Standing(id, p?.name ?: "Player", Trivia.colorHexFor(id), s.first, s.second, s.third)
        }.sortedWith(compareByDescending<Trivia.Standing> { it.score }.thenBy { it.name })

    private fun base(phase: String, index: Int) = HostState(
        phase = phase, pack = _ui.value.pack, title = _ui.value.title, index = index, total = questions.size,
        standings = standings(),
    )

    private fun remaining() = (Trivia.QUESTION_MS - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0)

    private fun ask(index: Int) {
        val q = questions[index]
        answers.clear()
        scores.replaceAll { _, s -> Triple(s.first, 0, null) }
        startedAt = System.currentTimeMillis()
        _ui.update { it.copy(questionStartedAt = startedAt) }
        send(base("question", index).copy(question = Trivia.PublicQuestion(q.kind, q.prompt, q.image, q.blur, q.options)))
        loop?.cancel()
        loop = viewModelScope.launch {
            while (isActive) {
                delay(250)
                val inRoom = presence.size
                if (remaining() <= 0 || (inRoom > 0 && answers.size >= inRoom)) {
                    reveal()
                    break
                }
            }
        }
    }

    private fun reveal() {
        val g = game ?: return
        if (g.phase != "question") return
        val q = questions[g.index]
        val counts = MutableList(4) { 0 }
        for (id in (presence.keys + scores.keys).toSet()) {
            val s = scores[id] ?: Triple(0, 0, null)
            val a = answers[id]
            if (a != null) counts[a.first]++
            val delta = if (a != null && a.first == q.answer) Trivia.points(a.second, Trivia.QUESTION_MS) else 0
            scores[id] = Triple(s.first + delta, delta, a?.first)
        }
        send(base("reveal", g.index).copy(question = g.question, remainingMs = 0, answered = answers.size, reveal = Trivia.Reveal(q.answer, counts)))
        loop?.cancel()
        loop = viewModelScope.launch {
            delay(Trivia.REVEAL_MS)
            next()
        }
    }

    private fun finish() {
        send(base("final", questions.size - 1))
        val n = presence.size
        if (n > 0) viewModelScope.launch {
            runCatching {
                Backend.supabase.postgrest.rpc("log_trivia_game", buildJsonObject {
                    put("p_pack", _ui.value.pack); put("p_players", n); put("p_questions", questions.size); put("p_platform", platform)
                })
            }
        }
    }

    /** The host's Next button (also called by the timers). */
    fun next() {
        val g = game ?: return
        loop?.cancel()
        when (g.phase) {
            "lobby" -> if (questions.isNotEmpty()) ask(0)
            "question" -> reveal()
            "reveal" -> if (g.index + 1 < questions.size) ask(g.index + 1) else finish()
        }
    }

    private suspend fun fetchQuestions(): List<Trivia.Question> {
        val u = _ui.value
        try {
            if (u.pack == "custom") {
                val body = buildJsonObject { put("prompt", u.idea); put("count", u.count) }.toString()
                val res = Backend.json.decodeFromString<Trivia.QuestionsResponse>(Backend.apiPost("/api/trivia/questions", body))
                _ui.update { it.copy(title = res.title ?: u.idea) }
                return res.questions
            }
            _ui.update { it.copy(title = Trivia.PACKS.find { p -> p.id == u.pack }?.name.orEmpty()) }
            var ids = ""
            if (u.pack == "watchlist") {
                ids = Backend.supabase.from("tracked_shows").select(Columns.list("tmdb_id", "media_type")) {
                    filter { eq("user_id", userId) }
                    limit(60)
                }.decodeList<IdRow>().joinToString(",") {
                    "${if (it.mediaType == "movie" || it.mediaType == "completed_movie") "movie" else "tv"}:${it.tmdbId}"
                }
            }
            val path = "/api/trivia/questions?pack=${u.pack}&count=${u.count}" + if (ids.isNotEmpty()) "&ids=${ids.encodeURLParameter()}" else ""
            return Backend.json.decodeFromString<Trivia.QuestionsResponse>(Backend.api(path)).questions
        } catch (e: ApiException) {
            val msg = runCatching { Backend.json.parseToJsonElement(e.body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
            throw IllegalStateException(msg ?: if (u.pack == "custom") "Could not make that quiz" else "Could not load questions")
        }
    }

    fun createRoom() {
        _ui.update { it.copy(error = "", stage = "loading") }
        viewModelScope.launch {
            try {
                questions = fetchQuestions()
                if (questions.isEmpty()) throw IllegalStateException("Could not load questions")
                scores.clear()
                val code = Trivia.newCode()
                val ch = Trivia.joinRoom(code, "host")
                ch.presenceChangeFlow().onEach { action ->
                    action.leaves.keys.forEach { presence.remove(it) }
                    action.joins.forEach { (key, p) ->
                        if (key == "host" || p.state["role"]?.jsonPrimitive?.content == "host") return@forEach
                        presence[key] = HostUi.Player((p.state["name"]?.jsonPrimitive?.content ?: "Player").take(16), Trivia.colorFor(key))
                    }
                    _ui.update { it.copy(players = presence.toMap()) }
                    game?.takeIf { it.phase == "lobby" }?.let { send(it.copy(standings = standings())) }
                }.launchIn(viewModelScope)
                ch.broadcastFlow<Trivia.AnswerMsg>("answer").onEach { a ->
                    val g = game ?: return@onEach
                    if (g.phase != "question" || a.index != g.index || a.choice !in 0..3 || answers.containsKey(a.id)) return@onEach
                    answers[a.id] = a.choice to remaining()
                    val s = g.copy(answered = answers.size, remainingMs = remaining())
                    game = s
                    _ui.update { it.copy(view = s) }
                }.launchIn(viewModelScope)
                ch.broadcastFlow<Trivia.Hello>("hello").onEach {
                    game?.let { g -> runCatching { Trivia.send(ch, "state", g.copy(remainingMs = remaining())) } }
                }.launchIn(viewModelScope)
                ch.subscribe(blockUntilSubscribed = true)
                ch.track(buildJsonObject { put("role", "host") })
                channel = ch
                _ui.update { it.copy(code = code, joinUrl = "${Backend.SITE_URL}/play?code=$code", stage = "game") }
                send(base("lobby", 0))
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.message ?: "Could not open the room. Check your connection.", stage = "setup") }
            }
        }
    }

    fun playAgain() {
        _ui.update { it.copy(stage = "loading") }
        viewModelScope.launch {
            try {
                questions = fetchQuestions()
                scores.clear()
                _ui.update { it.copy(stage = "game") }
                send(base("lobby", 0))
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.message.orEmpty(), stage = "game") }
            }
        }
    }

    /** Back to pack selection; closes the room. */
    fun endGame() {
        loop?.cancel()
        val ch = channel
        channel = null
        game = null
        presence.clear()
        _ui.update { HostUi(pack = it.pack, count = it.count, idea = it.idea) }
        viewModelScope.launch { Trivia.leave(ch) }
    }

    override fun onCleared() {
        val ch = channel
        @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
        kotlinx.coroutines.GlobalScope.launch { Trivia.leave(ch) }
    }

    @Serializable
    private data class IdRow(@SerialName("tmdb_id") val tmdbId: Int, @SerialName("media_type") val mediaType: String)
}
