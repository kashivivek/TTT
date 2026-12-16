package online.tvtime.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import online.tvtime.app.data.Backend
import online.tvtime.app.data.LibraryRepo
import online.tvtime.app.data.TmdbItem
import online.tvtime.app.data.TrackedShow

sealed interface Session {
    data object Loading : Session
    data object SignedOut : Session
    data class SignedIn(val userId: String, val email: String?) : Session
}

data class HomeState(
    val loading: Boolean = true,
    val tracked: List<TrackedShow> = emptyList(),
    val trending: List<TmdbItem> = emptyList(),
    val error: String? = null,
) {
    val upNext get() = tracked.filter { it.mediaType == "tv" }
    val waiting get() = tracked.filter { it.mediaType == "awaiting" }
    val movies get() = tracked.filter { it.mediaType == "movie" }
}

class AppViewModel : ViewModel() {
    private val _session = MutableStateFlow<Session>(Session.Loading)
    val session: StateFlow<Session> = _session.asStateFlow()

    private val _home = MutableStateFlow(HomeState())
    val home: StateFlow<HomeState> = _home.asStateFlow()

    init {
        viewModelScope.launch {
            Backend.supabase.auth.sessionStatus
                .distinctUntilChangedBy { (it as? SessionStatus.Authenticated)?.session?.user?.id ?: it::class }
                .collect { status ->
                    _session.value = when (status) {
                        is SessionStatus.Authenticated -> status.session.user
                            ?.let { Session.SignedIn(it.id, it.email) } ?: Session.SignedOut
                        is SessionStatus.Initializing -> Session.Loading
                        else -> Session.SignedOut
                    }
                    if (_session.value is Session.SignedIn) refresh()
                }
        }
    }

    fun refresh() {
        val s = _session.value as? Session.SignedIn ?: return
        viewModelScope.launch {
            _home.value = _home.value.copy(loading = true, error = null)
            _home.value = try {
                HomeState(loading = false, tracked = LibraryRepo.tracked(s.userId), trending = LibraryRepo.trending())
            } catch (e: Exception) {
                _home.value.copy(loading = false, error = "Couldn't load your shows. Check your connection.")
            }
        }
    }
}
