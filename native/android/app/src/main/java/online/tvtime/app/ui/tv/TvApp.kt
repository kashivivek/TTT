package online.tvtime.app.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.tv.material3.MaterialTheme
import online.tvtime.app.data.WatchNext
import online.tvtime.app.ui.AppViewModel
import online.tvtime.app.ui.ExploreViewModel
import online.tvtime.app.ui.ProfileViewModel
import online.tvtime.app.ui.TriviaHostViewModel
import online.tvtime.app.ui.WhatsNewDialog
import online.tvtime.app.ui.TitleViewModel

/** Android TV: same screens as the phone, laid out for the remote. Back = the remote's Back button. */
@Composable
fun TvApp(vm: AppViewModel, userId: String, email: String?) {
    val nav = rememberNavController()
    val home by vm.home.collectAsStateWithLifecycle()
    val explore: ExploreViewModel = viewModel { ExploreViewModel(userId) }
    val onOpen: (String, Int) -> Unit = { type, id -> nav.navigate(if (type == "movie") "movie/$id" else "show/$id") }
    val app = LocalContext.current.applicationContext
    val profile: ProfileViewModel = viewModel { ProfileViewModel(userId, app) }
    val pending by vm.pendingRoute.collectAsStateWithLifecycle()
    val whatsNew by vm.whatsNew.collectAsStateWithLifecycle()

    // Screen log for the admin console (same keys as the website).
    LaunchedEffect(nav) {
        nav.currentBackStackEntryFlow.collect { online.tvtime.app.data.Analytics.screen(it.destination.route, tv = true) }
    }
    LaunchedEffect(pending) {
        val r = pending ?: return@LaunchedEffect
        // Phone-only routes (play) have no TV screen; runCatching skips them.
        if (r != "home") runCatching { nav.navigate(r) { launchSingleTop = true } }
        vm.routeHandled()
    }
    if (whatsNew) WhatsNewDialog(onClose = vm::markWhatsNewSeen)
    // Keep the TV home screen's "Continue watching" row in step with Up next.
    LaunchedEffect(home.loading, home.tracked) {
        if (!home.loading) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { WatchNext.sync(app, home.upNext) }
    }

    MaterialTheme(colorScheme = tvScheme) {
        NavHost(nav, startDestination = "home") {
            composable("home") {
                TvHome(home, onOpen = onOpen, onNavigate = { nav.navigate(it) { launchSingleTop = true } })
            }
            composable("explore") { TvExplore(explore, onOpen) }
            composable("search") { TvSearch(explore, onOpen) }
            composable("upcoming") { TvUpcoming(profile, onOpen) }
            composable("profile") { TvProfile(profile, email, onOpen) }
            composable("party") { TvTrivia(viewModel { TriviaHostViewModel(userId, "tv") }) }
            composable("show/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { e ->
                val id = e.arguments!!.getInt("id")
                TvTitle(viewModel { TitleViewModel(userId, "tv", id, vm::refresh) })
            }
            composable("movie/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { e ->
                val id = e.arguments!!.getInt("id")
                TvTitle(viewModel { TitleViewModel(userId, "movie", id, vm::refresh) })
            }
        }
    }
}
