package online.tvtime.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.track
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import online.tvtime.app.data.Trivia
import java.util.UUID

data class PlayState(
    val code: String = "",
    val name: String = "",
    val status: String = "form", // form | joining | in | notfound | error
    val host: Trivia.HostState? = null,
    val picked: Pair<Int, Int>? = null, // question index to choice
    val deadline: Long = 0,
)

/** Phone controller, same flow as src/app/play/page.tsx. */
class TriviaPlayViewModel(app: Context, startCode: String?, accountName: String) : ViewModel() {
    private val prefs = app.getSharedPreferences("trivia", Context.MODE_PRIVATE)
    val me: String = prefs.getString("player", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("player", it).apply() }

    private val _state = MutableStateFlow(
        PlayState(
            code = Trivia.cleanCode(startCode.orEmpty()),
            name = (prefs.getString("name", null) ?: accountName).take(16),
        )
    )
    val state: StateFlow<PlayState> = _state.asStateFlow()

    private var channel: RealtimeChannel? = null
    private var listen: Job? = null

    fun setCode(v: String) = _state.update { it.copy(code = Trivia.cleanCode(v)) }
    fun setName(v: String) = _state.update { it.copy(name = v.take(16)) }

    fun join() {
        val s = _state.value
        val code = Trivia.cleanCode(s.code)
        val name = s.name.trim().take(16)
        if (code.length != 4 || name.isEmpty()) return
        prefs.edit().putString("name", name).apply()
        _state.update { it.copy(status = "joining") }
        viewModelScope.launch {
            Trivia.leave(channel)
            listen?.cancel()
            val ch = Trivia.joinRoom(code, me)
            var gotState = false
            listen = ch.broadcastFlow<Trivia.HostState>("state").onEach { h ->
                gotState = true
                _state.update {
                    it.copy(
                        status = "in", host = h,
                        deadline = if (h.phase == "question") System.currentTimeMillis() + h.remainingMs else it.deadline,
                    )
                }
            }.launchIn(viewModelScope)
            try {
                ch.subscribe(blockUntilSubscribed = true)
                ch.track(buildJsonObject { put("name", name) })
                Trivia.send(ch, "hello", Trivia.Hello(me))
                channel = ch
            } catch (e: Exception) {
                _state.update { it.copy(status = "error") }
                return@launch
            }
            delay(6000)
            if (!gotState) {
                _state.update { it.copy(status = "notfound") }
                Trivia.leave(ch)
            }
        }
    }

    fun answer(choice: Int) {
        val s = _state.value
        val h = s.host ?: return
        if (h.phase != "question" || s.picked?.first == h.index) return
        _state.update { it.copy(picked = h.index to choice) }
        viewModelScope.launch { runCatching { channel?.let { Trivia.send(it, "answer", Trivia.AnswerMsg(me, h.index, choice)) } } }
    }

    override fun onCleared() {
        val ch = channel
        kotlinx.coroutines.GlobalScope.launch { withContext(NonCancellable) { Trivia.leave(ch) } }
    }
}
