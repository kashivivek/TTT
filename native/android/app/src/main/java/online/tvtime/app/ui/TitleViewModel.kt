package online.tvtime.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import online.tvtime.app.data.EpKey
import online.tvtime.app.data.Episode
import online.tvtime.app.data.MovieDetails
import online.tvtime.app.data.Progress
import online.tvtime.app.data.Provider
import online.tvtime.app.data.RegionProviders
import online.tvtime.app.data.ShowDetails
import online.tvtime.app.data.TitleRepo

/** Asks "also mark the N earlier episodes?" before marking a later episode. */
data class EarlierPrompt(val season: Int, val episode: Int, val earlier: List<Int>)

data class TitleState(
    val loading: Boolean = true,
    val error: String? = null,
    val show: ShowDetails? = null,
    val movie: MovieDetails? = null,
    val tracked: Boolean = false,
    /** Next episode to watch, when the show is tracked and one has aired. */
    val nextUp: EpKey? = null,
    val nextUpTitle: String? = null,
    val watched: Set<EpKey> = emptySet(),
    val movieWatched: Boolean = false,
    val episodes: Map<Int, List<Episode>> = emptyMap(),
    val expandedSeason: Int? = null,
    val providers: RegionProviders? = null,
    val country: String? = null,
    val links: Map<String, String> = emptyMap(),
    val busy: Boolean = false,
    val earlierPrompt: EarlierPrompt? = null,
    val message: String? = null,
) {
    val title: String get() = show?.name ?: movie?.title ?: ""
    val backdrop: String? get() = show?.backdropPath ?: movie?.backdropPath
    val poster: String? get() = show?.posterPath ?: movie?.posterPath
    val overview: String get() = show?.overview ?: movie?.overview ?: ""
    val genres: String get() = (show?.genres ?: movie?.genres).orEmpty().joinToString(", ") { it.name }
    val year: String get() = (show?.firstAirDate ?: movie?.releaseDate).orEmpty().take(4)
    val cast get() = (show?.credits ?: movie?.credits)?.cast.orEmpty().take(20)

    fun watchedIn(season: Int) = watched.count { it.season == season }

    /** Same rule as the web: a season is done when its watched count reaches its episode count. */
    fun seasonDone(season: Int, episodeCount: Int) = episodeCount > 0 && watchedIn(season) >= episodeCount

    /** Streaming first, then rent, then buy, without repeats. */
    val providerList: List<Pair<String, Provider>>
        get() {
            val p = providers ?: return emptyList()
            val seen = mutableSetOf<Int>()
            return listOf("Stream" to p.flatrate, "Rent" to p.rent, "Buy" to p.buy)
                .flatMap { (tier, list) -> list.filter { seen.add(it.id) }.map { tier to it } }
        }
}

/**
 * One show or movie page. Writes go to the same tables, in the same way, as the website.
 * [onChanged] lets the home screen refresh after the user tracks or watches something.
 */
class TitleViewModel(
    private val userId: String,
    val type: String,
    val tmdbId: Int,
    private val onChanged: () -> Unit,
) : ViewModel() {
    private val _state = MutableStateFlow(TitleState())
    val state: StateFlow<TitleState> = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        _state.update { it.copy(loading = true, error = null) }
        try {
            val providers = async { runCatching { TitleRepo.providers(type, tmdbId) }.getOrNull() }
            val links = async { TitleRepo.watchLinks(type, tmdbId) }
            val country = async { TitleRepo.preferredCountry(userId) }
            val row = async { TitleRepo.trackedRow(userId, tmdbId) }

            if (type == "tv") {
                val show = async { TitleRepo.show(tmdbId) }
                val watched = async { TitleRepo.watchedEpisodes(userId, tmdbId) }
                val r = row.await()
                _state.update {
                    it.copy(
                        show = show.await(), watched = watched.await(), tracked = r != null,
                        nextUp = r?.takeIf { t -> t.mediaType == "tv" && t.season != null && t.episode != null }?.let { t -> EpKey(t.season!!, t.episode!!) },
                        nextUpTitle = r?.episodeTitle,
                    )
                }
            } else {
                val movie = async { TitleRepo.movie(tmdbId) }
                val watched = async { TitleRepo.movieWatched(userId, tmdbId) }
                _state.update { it.copy(movie = movie.await(), movieWatched = watched.await(), tracked = row.await() != null) }
            }

            val all = providers.await()?.results.orEmpty()
            val pick = country.await()?.takeIf { it in all } ?: "US".takeIf { it in all } ?: all.keys.firstOrNull()
            _state.update { it.copy(loading = false, providers = pick?.let { c -> all[c] }, country = pick, links = links.await()) }

            // Open the season the user is in, like a TV guide.
            val s = _state.value
            if (type == "tv" && s.expandedSeason == null) {
                val season = s.nextUp?.season ?: s.watched.maxOrNull()?.season ?: s.show?.mainSeasons?.firstOrNull()?.number
                season?.let { toggleSeason(it) }
            }
        } catch (e: Exception) {
            _state.update { it.copy(loading = false, error = "Couldn't load this title. Check your connection.") }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun toggleSeason(season: Int) {
        if (_state.value.expandedSeason == season) {
            _state.update { it.copy(expandedSeason = null) }
            return
        }
        _state.update { it.copy(expandedSeason = season) }
        if (_state.value.episodes[season] == null) viewModelScope.launch {
            runCatching { TitleRepo.season(tmdbId, season).episodes }
                .onSuccess { eps -> _state.update { it.copy(episodes = it.episodes + (season to eps)) } }
                .onFailure { _state.update { it.copy(message = "Couldn't load episodes.") } }
        }
    }

    private suspend fun episodesOf(season: Int): List<Episode> =
        _state.value.episodes[season] ?: TitleRepo.season(tmdbId, season).episodes.also { eps ->
            _state.update { it.copy(episodes = it.episodes + (season to eps)) }
        }

    /** Tap on an episode's check: unmark, mark, or ask about earlier unwatched episodes first. */
    fun tapEpisode(season: Int, ep: Episode) {
        val s = _state.value
        val key = EpKey(season, ep.number)
        if (key in s.watched) return write { setEpisodes(season, listOf(ep.number), watched = false) }
        if (!Progress.isAired(ep)) return
        val earlier = s.episodes[season].orEmpty()
            .filter { it.number < ep.number && Progress.isAired(it) && EpKey(season, it.number) !in s.watched }
            .map { it.number }
        if (earlier.isNotEmpty()) _state.update { it.copy(earlierPrompt = EarlierPrompt(season, ep.number, earlier)) }
        else write { setEpisodes(season, listOf(ep.number), watched = true) }
    }

    fun answerEarlier(includeEarlier: Boolean?) {
        val p = _state.value.earlierPrompt ?: return
        _state.update { it.copy(earlierPrompt = null) }
        if (includeEarlier == null) return // dismissed
        write { setEpisodes(p.season, if (includeEarlier) p.earlier + p.episode else listOf(p.episode), watched = true) }
    }

    /** "Watched" on the Up next banner: marks exactly that episode. */
    fun markNextUp() {
        val next = _state.value.nextUp ?: return
        write { setEpisodes(next.season, listOf(next.episode), watched = true) }
    }

    /** Season check: marks every aired episode, or clears them all when all are watched. */
    fun toggleSeasonWatched(season: Int) = write {
        val aired = episodesOf(season).filter { Progress.isAired(it) }.map { it.number }
        if (aired.isEmpty()) return@write
        val all = aired.all { EpKey(season, it) in _state.value.watched }
        setEpisodes(season, if (all) aired else aired.filter { EpKey(season, it) !in _state.value.watched }, watched = !all)
    }

    private suspend fun setEpisodes(season: Int, numbers: List<Int>, watched: Boolean) {
        val show = _state.value.show ?: return
        if (watched) TitleRepo.markEpisodes(userId, tmdbId, season, numbers)
        else TitleRepo.unmarkEpisodes(userId, tmdbId, season, numbers)
        val keys = numbers.map { EpKey(season, it) }
        val next = if (watched) _state.value.watched + keys else _state.value.watched - keys.toSet()
        _state.update { it.copy(watched = next) }
        // Like the web: unmarking only moves the pointer of a show that is still tracked.
        if (watched || _state.value.tracked) {
            val ts = TitleRepo.syncShowPointer(userId, show, next)
            _state.update {
                it.copy(
                    tracked = true,
                    nextUp = if (ts.mediaType == "tv") EpKey(ts.season, ts.episode) else null,
                    nextUpTitle = ts.title,
                )
            }
        }
    }

    /** Track / stop tracking (the UI confirms before stopping). Watch history is always kept. */
    fun toggleTracked() = write {
        val s = _state.value
        if (s.tracked) {
            TitleRepo.untrack(userId, tmdbId)
            _state.update { it.copy(tracked = false, nextUp = null) }
        } else if (s.show != null) {
            val ts = TitleRepo.syncShowPointer(userId, s.show, s.watched)
            _state.update { it.copy(tracked = true, nextUp = if (ts.mediaType == "tv") EpKey(ts.season, ts.episode) else null, nextUpTitle = ts.title) }
        } else if (s.movie != null) {
            TitleRepo.trackMovie(userId, s.movie, s.movieWatched)
            _state.update { it.copy(tracked = true) }
        }
    }

    fun toggleMovieWatched() = write {
        val s = _state.value
        val movie = s.movie ?: return@write
        val now = !s.movieWatched
        TitleRepo.setMovieWatched(userId, movie, now, s.tracked)
        _state.update { it.copy(movieWatched = now, tracked = now || it.tracked) }
    }

    private fun write(block: suspend () -> Unit) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                block()
                onChanged()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Couldn't save. Check your connection and try again.") }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
