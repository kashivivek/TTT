package online.tvtime.app

import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jan.supabase.auth.handleDeeplinks
import online.tvtime.app.data.Backend
import online.tvtime.app.ui.AppViewModel
import online.tvtime.app.ui.AuthScreen
import online.tvtime.app.ui.Session
import online.tvtime.app.ui.TttColors
import online.tvtime.app.ui.TttTheme
import online.tvtime.app.ui.phone.PhoneHome
import online.tvtime.app.ui.tv.TvHome

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { vm.session.value is Session.Loading }
        // TTT is always dark: light status/navigation bar icons.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        Backend.supabase.handleDeeplinks(intent)

        val tv = isTv()
        setContent {
            TttTheme {
                val session by vm.session.collectAsStateWithLifecycle()
                val home by vm.home.collectAsStateWithLifecycle()
                Surface(Modifier.fillMaxSize(), color = TttColors.Bg, contentColor = TttColors.Text) { Box(Modifier.fillMaxSize()) {
                    when (val s = session) {
                        Session.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        Session.SignedOut -> AuthScreen()
                        is Session.SignedIn ->
                            if (tv) TvHome(home, s.email) else PhoneHome(home, s.email, onRefresh = vm::refresh)
                    }
                } }
            }
        }
    }

    // Google sign-in in the browser returns here through an https://tvtime.online App Link.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Backend.supabase.handleDeeplinks(intent)
    }

    private fun isTv(): Boolean =
        (getSystemService(UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
