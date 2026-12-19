package online.tvtime.app.data

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.Json
import online.tvtime.app.BuildConfig

/**
 * One place for everything the app talks to. Same backend as the website:
 * Supabase (auth + tables, guarded by RLS) and the tvtime.online API routes (TMDB proxy, AI, trivia).
 * Keep business rules on the server so web, Android, TV and iOS can't drift apart.
 */
object Backend {
    const val SITE_URL = BuildConfig.SITE_URL

    val supabase = createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
        install(Auth) {
            // Browser sign-in returns to https://tvtime.online/..., which opens this app (App Links).
            scheme = "https"
            host = "tvtime.online"
            flowType = FlowType.IMPLICIT
        }
        install(Postgrest)
        install(Realtime) // Trivia Party rooms (same channels as the website)
    }

    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private val http = HttpClient(OkHttp)

    /** GET a tvtime.online API route, with the user's token when signed in (like authFetch on the web). */
    suspend fun api(path: String): String {
        val token = supabase.auth.currentSessionOrNull()?.accessToken
        val res = http.get("$SITE_URL$path") {
            if (token != null) header("Authorization", "Bearer $token")
        }
        val body = res.bodyAsText()
        if (!res.status.isSuccess()) throw ApiException(res.status.value, body)
        return body
    }

    /** POST JSON to a tvtime.online API route, with the user's token. */
    suspend fun apiPost(path: String, jsonBody: String): String {
        val token = supabase.auth.currentSessionOrNull()?.accessToken
        val res = http.post("$SITE_URL$path") {
            if (token != null) header("Authorization", "Bearer $token")
            setBody(TextContent(jsonBody, ContentType.Application.Json))
        }
        val body = res.bodyAsText()
        if (!res.status.isSuccess()) throw ApiException(res.status.value, body)
        return body
    }

    /** TMDB through the site's proxy (the API key stays on the server). */
    suspend fun tmdb(endpoint: String): String = api("/api/tmdb?endpoint=${endpoint.encodeURLParameter()}")

    fun image(path: String?, size: String = "w780"): String? =
        path?.let { "https://image.tmdb.org/t/p/$size$it" }
}

class ApiException(val status: Int, val body: String) : Exception("HTTP $status: ${body.take(200)}")
