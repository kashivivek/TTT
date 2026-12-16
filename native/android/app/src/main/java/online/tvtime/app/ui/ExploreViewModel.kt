package online.tvtime.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import online.tvtime.app.data.ApiException
import online.tvtime.app.data.ExploreRepo
import online.tvtime.app.data.LibraryRepo
import online.tvtime.app.data.TmdbItem

data class SearchState(val query: String = "", val loading: Boolean = false, val results: List<TmdbItem> = emptyList(), val error: String? = null)

data class ExploreState(
    val prompt: String = "",
    val loading: Boolean = false,
    /** Heading over the results: "Trending this week", "For you" or the prompt. */
    val heading: String = "Trending this week",
    val results: List<TmdbItem> = emptyList(),
    val trending: List<TmdbItem> = emptyList(),
    val error: String? = null,
)

/** Title search (TMDB) and Explore (AI suggestions from /api/groq-suggestions, same as the website). */
class ExploreViewModel(private val userId: String) : ViewModel() {
    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private val _explore = MutableStateFlow(ExploreState())
    val explore: StateFlow<ExploreState> = _explore.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            runCatching { LibraryRepo.trending() }.onSuccess { t -> _explore.update { it.copy(trending = t) } }
        }
    }

    fun setQuery(q: String) {
        _search.update { it.copy(query = q) }
        searchJob?.cancel()
        if (q.isBlank()) {
            _search.update { it.copy(loading = false, results = emptyList(), error = null) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(350) // wait for the user to stop typing
            _search.update { it.copy(loading = true, error = null) }
            try {
                val r = ExploreRepo.search(q.trim())
                _search.update { it.copy(loading = false, results = r) }
            } catch (e: Exception) {
                _search.update { it.copy(loading = false, error = "Search failed. Check your connection.") }
            }
        }
    }

    fun setPrompt(p: String) = _explore.update { it.copy(prompt = p) }

    fun askAi() {
        val q = _explore.value.prompt.trim()
        if (q.isEmpty()) return
        run(heading = "Suggestions for “$q”") { ExploreRepo.suggest(q) }
    }

    fun suggestForMe() = run(heading = "Suggestions based on your watch history") { ExploreRepo.suggestForMe(userId) }

    fun showTrending() = _explore.update { it.copy(results = emptyList(), heading = "Trending this week", error = null) }

    private fun run(heading: String, block: suspend () -> List<TmdbItem>) {
        if (_explore.value.loading) return
        viewModelScope.launch {
            _explore.update { it.copy(loading = true, error = null) }
            try {
                val r = block()
                _explore.update {
                    if (r.isEmpty()) it.copy(loading = false, results = emptyList(), heading = "Trending this week", error = "No suggestions matched. Showing trending picks.")
                    else it.copy(loading = false, results = r, heading = heading)
                }
            } catch (e: ApiException) {
                val msg = if (e.status == 429) "You've hit the suggestion limit. Try again in a bit." else "Suggestions are unavailable right now."
                _explore.update { it.copy(loading = false, error = msg) }
            } catch (e: Exception) {
                _explore.update { it.copy(loading = false, error = "Suggestions are unavailable right now.") }
            }
        }
    }
}
