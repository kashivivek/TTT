package online.tvtime.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Push notifications through Firebase Cloud Messaging, stored exactly like the Capacitor app
 * (src/lib/push-client.ts): push_subscriptions.endpoint = "native:android:<token>", platform "android".
 * The server (src/lib/push-server.ts) sends new-episode alerts to every row of the user.
 */
object Push {
    const val CHANNEL_ID = "new_episodes"
    private const val PREFS = "push"
    private const val KEY_ENDPOINT = "endpoint"

    /** False when the build has no google-services.json (Firebase not set up). */
    fun available(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "New episodes", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When shows you track have new episodes"
            }
        )
    }

    /** Call after the user granted the permission. Saves the token and turns push on in their preferences. */
    suspend fun enable(context: Context, userId: String) {
        saveToken(context, userId, token())
        ProfileRepo.savePrefs(userId, push = true)
    }

    suspend fun disable(context: Context, userId: String) {
        removeToken(context)
        ProfileRepo.savePrefs(userId, push = false)
    }

    /** Tokens rotate: re-save on app start when the user already opted in (like refreshNativePushToken). */
    suspend fun refresh(context: Context, userId: String) {
        if (!available(context) || !hasPermission(context)) return
        if (ProfileRepo.notificationPrefs(userId)?.push != true) return
        runCatching { saveToken(context, userId, token()) }
    }

    /** Called from TttMessagingService.onNewToken. */
    suspend fun onNewToken(context: Context, token: String) {
        val userId = Backend.supabase.auth.currentUserOrNull()?.id ?: return
        if (stored(context) == null) return // never opted in on this device
        runCatching { saveToken(context, userId, token) }
    }

    /** On sign-out, stop this device getting the previous user's alerts. */
    suspend fun removeToken(context: Context) {
        val endpoint = stored(context) ?: return
        runCatching { Backend.supabase.from("push_subscriptions").delete { filter { eq("endpoint", endpoint) } } }
        prefs(context).edit().remove(KEY_ENDPOINT).apply()
        if (available(context)) runCatching { FirebaseMessaging.getInstance().deleteToken() }
    }

    private suspend fun saveToken(context: Context, userId: String, token: String) {
        val endpoint = "native:android:$token"
        val previous = stored(context)
        if (previous != null && previous != endpoint) {
            Backend.supabase.from("push_subscriptions").delete { filter { eq("endpoint", previous) } }
        }
        Backend.supabase.from("push_subscriptions")
            .upsert(SubscriptionRow(endpoint, userId, "android")) { onConflict = "endpoint" }
        prefs(context).edit().putString(KEY_ENDPOINT, endpoint).apply()
    }

    private suspend fun token(): String = suspendCancellableCoroutine { cont ->
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }

    private fun stored(context: Context) = prefs(context).getString(KEY_ENDPOINT, null)
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Serializable
    private data class SubscriptionRow(val endpoint: String, val user_id: String, val platform: String)
}
