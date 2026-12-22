package online.tvtime.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.exceptions.GetCredentialCancellationException
import kotlinx.coroutines.launch
import online.tvtime.app.data.AuthRepo
import online.tvtime.app.data.Backend

/** Sign in / sign up. Works with touch and with a TV remote (all controls are focusable). */
@Composable
fun AuthScreen() {
    var signUp by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var terms by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; message = null
        scope.launch {
            try { block() } catch (e: GetCredentialCancellationException) {
                // User closed the account picker
            } catch (e: Exception) {
                error = friendly(e)
            } finally { busy = false }
        }
    }

    val canSubmit = !busy && email.isNotBlank() && password.length >= 6 && (!signUp || terms)
    fun submit() {
        if (!canSubmit) return
        keyboard?.hide() // so the result message is visible
        run {
            if (!signUp) AuthRepo.signIn(email, password)
            else if (AuthRepo.signUp(email, password)) message = "Check your email to confirm your account, then sign in."
        }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("TTT", color = MaterialTheme.colorScheme.primary, fontSize = 40.sp, fontWeight = FontWeight.Black)
            Text(
                if (signUp) "Create your account" else "Welcome back",
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            )
            Text("Track every show and movie, never miss an episode.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))

            OutlinedButton(
                onClick = { run { AuthRepo.signInWithGoogle(context) } },
                enabled = !busy && (!signUp || terms),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Continue with Google", fontWeight = FontWeight.SemiBold) }

            Text("or", Modifier.align(Alignment.CenterHorizontally), color = MaterialTheme.colorScheme.onSurfaceVariant)

            OutlinedTextField(
                value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it }, label = { Text("Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )

            if (signUp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = terms, onCheckedChange = { terms = it })
                    Text(
                        "I'm 13 or older and agree to the Terms and Privacy Policy",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row {
                    TextButton(onClick = { uri.openUri("${Backend.SITE_URL}/terms") }) { Text("Terms") }
                    TextButton(onClick = { uri.openUri("${Backend.SITE_URL}/privacy") }) { Text("Privacy") }
                }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

            Button(
                onClick = ::submit,
                enabled = canSubmit,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.height(20.dp), strokeWidth = 2.dp)
                else Text(if (signUp) "Create account" else "Sign in", fontWeight = FontWeight.Bold)
            }

            if (!signUp) {
                TextButton(
                    onClick = { run { AuthRepo.resetPassword(email); message = "If that email has an account, a reset link is on its way." } },
                    enabled = !busy && email.contains("@"),
                ) { Text("Forgot password?") }
            }
            TextButton(onClick = { signUp = !signUp; error = null; message = null }) {
                Text(if (signUp) "Already have an account? Sign in" else "New to TTT? Create an account")
            }
        }
    }
}

private fun friendly(e: Exception): String {
    val m = e.message.orEmpty()
    return when {
        m.contains("Invalid login", true) -> "Wrong email or password."
        m.contains("already registered", true) -> "That email already has an account. Sign in instead."
        m.contains("Email not confirmed", true) -> "Confirm your email first (check your inbox)."
        m.contains("Unable to resolve host", true) || m.contains("timeout", true) -> "No connection. Try again."
        else -> m.lineSequence().firstOrNull()?.take(160)?.ifBlank { null } ?: "Something went wrong. Try again."
    }
}
