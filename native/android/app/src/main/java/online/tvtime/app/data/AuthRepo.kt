package online.tvtime.app.data

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import online.tvtime.app.BuildConfig
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant

/** Sign-in flows, matching src/components/AuthProvider.tsx on the web. */
object AuthRepo {
    private const val TERMS_VERSION = "2026-10-24" // src/lib/site.ts
    private val auth get() = Backend.supabase.auth

    suspend fun signIn(email: String, password: String) {
        auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
    }

    /** Returns true when Supabase wants the user to confirm their email first. */
    suspend fun signUp(email: String, password: String): Boolean {
        auth.signUpWith(Email, redirectUrl = "${Backend.SITE_URL}/welcome") {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject {
                put("terms_accepted_version", TERMS_VERSION)
                put("terms_accepted_at", Instant.now().toString())
                put("age_confirmed", true)
            }
        }
        return auth.currentSessionOrNull() == null
    }

    /**
     * Native Google account picker (Credential Manager), then Supabase verifies the ID token.
     * Without GOOGLE_WEB_CLIENT_ID configured it falls back to the browser flow, which returns via App Links.
     */
    suspend fun signInWithGoogle(context: Context) {
        val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank()) {
            auth.signInWith(Google, redirectUrl = "${Backend.SITE_URL}/dashboard")
            return
        }
        val rawNonce = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val hashedNonce = MessageDigest.getInstance("SHA-256").digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(clientId)
            .setFilterByAuthorizedAccounts(false)
            .setNonce(hashedNonce)
            .build()
        val result = CredentialManager.create(context)
            .getCredential(context, GetCredentialRequest.Builder().addCredentialOption(option).build())
        val idToken = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
        auth.signInWith(IDToken) {
            this.idToken = idToken
            provider = Google
            nonce = rawNonce
        }
    }

    suspend fun resetPassword(email: String) {
        auth.resetPasswordForEmail(email.trim(), redirectUrl = "${Backend.SITE_URL}/update-password")
    }

    suspend fun signOut() = auth.signOut()
}
