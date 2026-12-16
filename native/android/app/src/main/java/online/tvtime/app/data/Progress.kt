package online.tvtime.app.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** What tracked_shows.current_* should say. Kotlin port of src/lib/progress.ts: keep the two in step. */
data class TrackState(val mediaType: String, val season: Int, val episode: Int, val title: String)

/** Season and episode numbers of one episode. */
data class EpKey(val season: Int, val episode: Int) : Comparable<EpKey> {
    override fun compareTo(other: EpKey) = compareValuesBy(this, other, { it.season }, { it.episode })
}

object Progress {
    const val WAITING_TITLE = "Waiting for new episodes"

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date())

    fun isAired(ep: Episode, today: String = today()) = ep.airDate != null && ep.airDate <= today

    private fun isEnded(status: String?) = status == "Ended" || status == "Canceled"

    /** The episode after season/episode, or why there is none (same rules as resolveNextAfter on the web). */
    suspend fun resolveNextAfter(tmdbId: Int, season: Int, episode: Int): TrackState {
        val today = today()
        var next: Pair<Int, Episode>? = runCatching { TitleRepo.season(tmdbId, season) }.getOrNull()
            ?.episodes?.find { it.number == episode + 1 }?.let { season to it }

        var details: ShowDetails? = null
        if (next == null) {
            details = TitleRepo.showBasic(tmdbId)
            val nextSeason = details.seasons.filter { it.number > season }.minByOrNull { it.number }
            if (nextSeason != null) {
                // A season can be announced before its episodes are published.
                runCatching { TitleRepo.season(tmdbId, nextSeason.number).episodes.firstOrNull() }.getOrNull()
                    ?.let { next = nextSeason.number to it }
            }
        }

        next?.let { (s, ep) ->
            val name = ep.name.ifBlank { "Episode ${ep.number}" }
            return when {
                ep.airDate != null && ep.airDate <= today -> TrackState("tv", s, ep.number, name)
                ep.airDate != null -> TrackState("awaiting", s, ep.number, "Airs: ${ep.airDate} - $name")
                else -> TrackState("awaiting", season, episode, WAITING_TITLE)
            }
        }

        val d = details ?: TitleRepo.showBasic(tmdbId)
        return if (isEnded(d.status)) TrackState("completed", season, episode, "Completed")
        else TrackState("awaiting", season, episode, WAITING_TITLE)
    }
}
