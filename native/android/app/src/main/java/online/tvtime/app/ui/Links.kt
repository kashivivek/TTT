package online.tvtime.app.ui

import android.net.Uri

/**
 * Maps a tvtime.online link or notification path to an in-app route.
 * Website paths: /shows/{id}, /movies/{id}, /show?id=, /movie?id= (old app links), /calendar,
 * /profile, /dashboard[?tab=explore|movies]. Keep in step with appPath() in src/lib/app-routes.ts.
 */
object Links {
    fun route(link: String?): String? {
        if (link.isNullOrBlank()) return null
        val uri = runCatching { Uri.parse(if (link.startsWith("/")) "https://tvtime.online$link" else link) }.getOrNull() ?: return null
        if (uri.host != null && uri.host != "tvtime.online") return null
        val parts = uri.pathSegments
        val id = parts.getOrNull(1)?.toIntOrNull() ?: uri.getQueryParameter("id")?.toIntOrNull()
        return when (parts.firstOrNull()) {
            "shows", "show" -> id?.let { "show/$it" }
            "movies", "movie" -> id?.let { "movie/$it" }
            "calendar" -> "upcoming"
            "play" -> uri.getQueryParameter("code")?.let { "play?code=${it.filter(Char::isLetter).take(4)}" } ?: "play"
            "profile" -> "profile"
            "dashboard" -> when (uri.getQueryParameter("tab")) {
                "explore" -> "explore"
                else -> "home"
            }
            else -> null
        }
    }
}
