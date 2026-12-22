package online.tvtime.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import online.tvtime.app.data.AuthRepo
import online.tvtime.app.data.CalendarData
import online.tvtime.app.data.HistoryItem
import online.tvtime.app.data.Insights
import online.tvtime.app.data.InsightsData
import online.tvtime.app.data.SavedTitle
import online.tvtime.app.data.SocialRepo
import online.tvtime.app.data.ProfileRepo
import online.tvtime.app.data.Push
import online.tvtime.app.data.Stats

data class ProfileState(
    val loading: Boolean = true,
    val name: String = "",
    val stats: Stats? = null,
    val history: List<HistoryItem> = emptyList(),
    val insights: InsightsData? = null,
    val favourites: List<SavedTitle> = emptyList(),
    val reviews: List<SavedTitle> = emptyList(),
    val emailAlerts: Boolean = false,
    val pushAlerts: Boolean = false,
    val pushAvailable: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
)

data class CalendarState(val loading: Boolean = true, val data: CalendarData? = null, val error: String? = null)

/** Profile tab and Upcoming tab (one view model: both are per-user and cheap to keep). */
class ProfileViewModel(private val userId: String, private val app: Context) : ViewModel() {
    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    private val _calendar = MutableStateFlow(CalendarState())
    val calendar: StateFlow<CalendarState> = _calendar.asStateFlow()

    init {
        load()
        loadCalendar()
    }

    /** Share text + public /share/recap link (ProfileInsights.shareRecap on the web). */
    fun recapShare(): Pair<String, String>? {
        val i = _state.value.insights ?: return null
        return Insights.recapText(i.recap) to Insights.recapUrl(_state.value.name, i.recap, i.streak.longest)
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, name = ProfileRepo.displayName(), pushAvailable = Push.available(app)) }
            val stats = async { runCatching { ProfileRepo.stats(userId) }.getOrNull() }
            val history = async { runCatching { ProfileRepo.recentHistory(userId) }.getOrDefault(emptyList()) }
            val prefs = async { runCatching { ProfileRepo.notificationPrefs(userId) }.getOrNull() }
            val insights = async { runCatching { Insights.load(userId) }.getOrNull() }
            val favourites = async { runCatching { SocialRepo.favourites(userId) }.getOrDefault(emptyList()) }
            val reviews = async { runCatching { SocialRepo.reviews(userId) }.getOrDefault(emptyList()) }
            val p = prefs.await()
            _state.update {
                it.copy(
                    loading = false,
                    stats = stats.await(),
                    history = history.await(),
                    insights = insights.await(),
                    favourites = favourites.await(),
                    reviews = reviews.await(),
                    emailAlerts = p?.email == true,
                    pushAlerts = p?.push == true && Push.hasPermission(app),
                )
            }
        }
    }

    fun loadCalendar() {
        viewModelScope.launch {
            _calendar.value = _calendar.value.copy(loading = true, error = null)
            _calendar.value = try {
                CalendarState(loading = false, data = ProfileRepo.calendar(userId))
            } catch (e: Exception) {
                CalendarState(loading = false, error = "Couldn't load upcoming episodes. Check your connection.")
            }
        }
    }

    fun setEmailAlerts(on: Boolean) = write {
        ProfileRepo.savePrefs(userId, email = on)
        _state.update { it.copy(emailAlerts = on) }
    }

    /** Call with on=true only after the notification permission was granted. */
    fun setPushAlerts(on: Boolean) = write {
        if (on) Push.enable(app, userId) else Push.disable(app, userId)
        _state.update { it.copy(pushAlerts = on) }
    }

    /** Same as the web's test button: /api/push/test sends to this user's devices. */
    fun sendTestPush() = write {
        val res = runCatching { online.tvtime.app.data.Backend.apiPost("/api/push/test", "{}") }
        _state.update {
            it.copy(message = if (res.isSuccess) "Test notification sent." else "No device received it. Turn push off and on, then retry.")
        }
    }

    fun permissionDenied() {
        _state.update { it.copy(message = "Notifications are blocked. Allow them for TTT in Android settings.") }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    fun signOut() {
        viewModelScope.launch {
            Push.removeToken(app)
            AuthRepo.signOut()
        }
    }

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                block()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Couldn't save. Check your connection and try again.") }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
