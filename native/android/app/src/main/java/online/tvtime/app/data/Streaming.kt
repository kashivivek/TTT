package online.tvtime.app.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder

/**
 * "Where to watch" buttons: open the exact title page (from /api/watch-links) or the service's search,
 * straight in the installed streaming app. Kotlin port of src/lib/streaming-links.ts: keep the lists in step.
 */
object Streaming {
    private class Service(
        val key: String?,
        val match: Regex,
        val search: (String) -> String,
        val phone: List<String>,
        val tv: List<String>,
    )

    private fun enc(q: String) = URLEncoder.encode(q, "UTF-8").replace("+", "%20")

    private val services = listOf(
        Service("netflix", Regex("^netflix", RegexOption.IGNORE_CASE), { "https://www.netflix.com/search?q=${enc(it)}" }, listOf("com.netflix.mediaclient"), listOf("com.netflix.ninja")),
        Service("prime", Regex("prime video|amazon video|amazon prime", RegexOption.IGNORE_CASE), { "https://www.primevideo.com/search?phrase=${enc(it)}" }, listOf("com.amazon.avod.thirdpartyclient"), listOf("com.amazon.amazonvideo.livingroom")),
        Service("disney", Regex("disney", RegexOption.IGNORE_CASE), { "https://www.disneyplus.com/search?q=${enc(it)}" }, listOf("com.disney.disneyplus", "in.startv.hotstar"), listOf("com.disney.disneyplus", "in.startv.hotstar")),
        Service(null, Regex("hotstar", RegexOption.IGNORE_CASE), { "https://www.hotstar.com/in/explore?search_query=${enc(it)}" }, listOf("in.startv.hotstar"), listOf("in.startv.hotstar")),
        Service("hulu", Regex("^hulu", RegexOption.IGNORE_CASE), { "https://www.hulu.com/search?q=${enc(it)}" }, listOf("com.hulu.plus"), listOf("com.hulu.livingroomplus")),
        Service("max", Regex("^(hbo )?max\\b|hbo max", RegexOption.IGNORE_CASE), { "https://play.max.com/search?q=${enc(it)}" }, listOf("com.wbd.stream", "com.hbo.hbonow"), listOf("com.wbd.stream", "com.hbo.hbonow")),
        Service("apple", Regex("apple tv", RegexOption.IGNORE_CASE), { "https://tv.apple.com/search?term=${enc(it)}" }, listOf("com.apple.atve.androidtv.appletv"), listOf("com.apple.atve.androidtv.appletv")),
        Service(null, Regex("paramount", RegexOption.IGNORE_CASE), { "https://www.paramountplus.com/search/?q=${enc(it)}" }, listOf("com.cbs.app"), listOf("com.cbs.ott")),
        Service(null, Regex("peacock", RegexOption.IGNORE_CASE), { "https://www.peacocktv.com/search?q=${enc(it)}" }, listOf("com.peacocktv.peacockandroid"), listOf("com.peacocktv.peacockandroid")),
        Service(null, Regex("youtube", RegexOption.IGNORE_CASE), { "https://www.youtube.com/results?search_query=${enc(it)}" }, listOf("com.google.android.youtube"), listOf("com.google.android.youtube.tv", "com.google.android.youtube.tvunplugged")),
        Service(null, Regex("google play|google tv", RegexOption.IGNORE_CASE), { "https://play.google.com/store/search?q=${enc(it)}&c=movies" }, listOf("com.google.android.videos"), listOf("com.google.android.videos")),
        Service(null, Regex("crunchyroll", RegexOption.IGNORE_CASE), { "https://www.crunchyroll.com/search?q=${enc(it)}" }, listOf("com.crunchyroll.crunchyroid"), listOf("com.crunchyroll.crunchyroid")),
        Service(null, Regex("^tubi", RegexOption.IGNORE_CASE), { "https://tubitv.com/search/${enc(it)}" }, listOf("com.tubitv"), listOf("com.tubitv")),
        Service(null, Regex("pluto", RegexOption.IGNORE_CASE), { "https://pluto.tv/search/details?query=${enc(it)}" }, listOf("tv.pluto.android"), listOf("tv.pluto.android")),
        Service(null, Regex("jio", RegexOption.IGNORE_CASE), { "https://www.jiocinema.com/search/${enc(it)}" }, listOf("com.jio.media.ondemand"), listOf("com.jio.media.stb.ondemand", "com.jio.media.ondemand")),
        Service(null, Regex("sony ?liv", RegexOption.IGNORE_CASE), { "https://www.sonyliv.com/search?searchTerm=${enc(it)}" }, listOf("com.sonyliv"), listOf("com.sonyliv")),
        Service(null, Regex("zee5", RegexOption.IGNORE_CASE), { "https://www.zee5.com/search?q=${enc(it)}" }, listOf("com.graymatrix.did"), listOf("com.graymatrix.did")),
        Service(null, Regex("starz", RegexOption.IGNORE_CASE), { "https://www.starz.com/us/en/search?q=${enc(it)}" }, listOf("com.bydeluxe.d3.android.program.starz"), listOf("com.bydeluxe.d3.android.program.starz")),
        Service(null, Regex("^mubi", RegexOption.IGNORE_CASE), { "https://mubi.com/en/search/films?query=${enc(it)}" }, listOf("com.mubi"), listOf("com.mubi")),
        Service(null, Regex("^plex", RegexOption.IGNORE_CASE), { "https://watch.plex.tv/search?q=${enc(it)}" }, listOf("com.plexapp.android"), listOf("com.plexapp.android")),
        Service(null, Regex("fubo", RegexOption.IGNORE_CASE), { "https://www.fubo.tv/search?q=${enc(it)}" }, listOf("com.fubo.mobile"), listOf("com.fubo.firetv.screen", "com.fubo.mobile")),
    )

    private fun find(name: String) = services.firstOrNull { it.match.containsMatchIn(name) }

    /**
     * Opens the provider: the exact title in its app, else the app itself, else the web page.
     * [fallback] is TMDB's JustWatch page for the region, used for services we don't know.
     */
    fun open(context: Context, providerName: String, title: String, links: Map<String, String>, fallback: String?, tv: Boolean) {
        val service = find(providerName)
        val url = service?.key?.let { links[it] } ?: service?.search?.invoke(title) ?: fallback ?: return
        val packages = service?.let { if (tv) it.tv else it.phone }.orEmpty()
        val pm = context.packageManager

        for (pkg in packages) {
            val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (view.resolveActivity(pm) != null && start(context, view)) return
        }
        for (pkg in packages) {
            val launch = (pm.getLeanbackLaunchIntentForPackage(pkg).takeIf { tv } ?: pm.getLaunchIntentForPackage(pkg))
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launch != null && start(context, launch)) return
        }
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent); true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
