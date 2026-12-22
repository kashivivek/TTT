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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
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

    /** Route to open from a tvtime.online link or a tapped notification (see Links). */
    private val _pendingRoute = MutableStateFlow<String?>(null)
    val pendingRoute: StateFlow<String?> = _pendingRoute.asStateFlow()

    /** Show the "What's new" dialog for this app version. */
    private val _whatsNew = MutableStateFlow(false)
    val whatsNew: StateFlow<Boolean> = _whatsNew.asStateFlow()

    fun openLink(link: String?) {
        Links.route(link)?.let { _pendingRoute.value = it }
    }

    fun routeHandled() {
        _pendingRoute.value = null
    }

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
                    if (_session.value is Session.SignedIn) {
                        refresh()
                        checkWhatsNew()
                    }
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

    // Same rules as WhatsNewWidget.tsx, with its own key so the web changelog still shows on the web.
    private fun checkWhatsNew() {
        val user = Backend.supabase.auth.currentUserOrNull() ?: return
        if (user.userMetadata?.get(WHATS_NEW_KEY)?.jsonPrimitive?.content == WHATS_NEW_VERSION) return
        val created = user.createdAt?.toEpochMilliseconds() ?: 0L
        if (System.currentTimeMillis() - created < NEW_ACCOUNT_MS) markWhatsNewSeen() else _whatsNew.value = true
    }

    fun markWhatsNewSeen() {
        _whatsNew.value = false
        viewModelScope.launch {
            runCatching {
                Backend.supabase.auth.updateUser { data = buildJsonObject { put(WHATS_NEW_KEY, WHATS_NEW_VERSION) } }
            }
        }
    }

    companion object {
        const val WHATS_NEW_KEY = "last_seen_native_whats_new"
        const val WHATS_NEW_VERSION = "android-2.0"
        private const val NEW_ACCOUNT_MS = 3L * 24 * 60 * 60 * 1000
    }
}
