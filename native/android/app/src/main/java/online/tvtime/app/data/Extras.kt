package online.tvtime.app.data

import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale

/** TTT Plus wording: keep in step with src/lib/plus.ts. Labels only; nothing is locked. */
object Plus {
    const val NAME = "TTT Plus"
    const val OFFER = "Free for a limited time"
    const val SHEET_TITLE = "TTT Plus is coming"
    const val SHEET_BODY = "These features will be part of TTT Plus. While we launch, they are free for everyone, no payment needed. " +
        "We will tell you well before anything changes."
    val FEATURES = listOf(
        "Trivia Party" to "Host a quiz on your TV; friends join with their phones.",
        "AI picks" to "Ask for a mood or vibe, or tap ✨ Suggest me.",
        "Your year in TV" to "Your yearly recap and share card.",
    )
}

/** Country names and flags for the Where to watch picker (src/lib/countries.ts uses the same ISO codes). */
object Countries {
    fun name(code: String): String = Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH).ifBlank { code }

    fun flag(code: String): String =
        if (code.length == 2 && code.all { it in 'A'..'Z' }) code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") else "🌐"

    /** Sorted by name, with the user's current choice first. */
    fun sorted(codes: Collection<String>, current: String?): List<String> =
        codes.sortedBy { name(it) }.let { list -> current?.takeIf { it in list }?.let { listOf(it) + (list - it) } ?: list }
}

/**
 * First-party screen log for the admin console: same RPC and screen keys as src/lib/page-activity.ts.
 * Fire and forget; analytics must never break the app.
 */
object Analytics {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var last = "" to 0L

    /** Maps a native route to the web's pageKey() so the admin console counts app and web screens together. */
    fun pageKey(route: String): String? = when (route.substringBefore("/").substringBefore("?")) {
        "home" -> "/dashboard/shows"
        "explore" -> "/dashboard/explore"
        "search" -> "/search"
        "upcoming" -> "/calendar"
        "profile" -> "/profile"
        "show" -> "/show"
        "movie" -> "/movie"
        "play" -> "/play"
        "party" -> "/party"
        else -> null
    }

    fun screen(route: String?, tv: Boolean) {
        val key = route?.let { pageKey(it) } ?: return
        val now = System.currentTimeMillis()
        if (last.first == key && now - last.second < 30_000) return
        last = key to now
        scope.launch {
            runCatching {
                Backend.supabase.postgrest.rpc("log_page_view", buildJsonObject {
                    put("p_path", key); put("p_platform", if (tv) "tv" else "android")
                })
            }
        }
    }
}
