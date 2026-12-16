package online.tvtime.app.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.tv.material3.MaterialTheme
import online.tvtime.app.ui.AppViewModel
import online.tvtime.app.ui.ExploreViewModel
import online.tvtime.app.ui.TitleViewModel

/** Android TV: same screens as the phone, laid out for the remote. Back = the remote's Back button. */
@Composable
fun TvApp(vm: AppViewModel, userId: String, email: String?) {
    val nav = rememberNavController()
    val home by vm.home.collectAsStateWithLifecycle()
    val explore: ExploreViewModel = viewModel { ExploreViewModel(userId) }
    val onOpen: (String, Int) -> Unit = { type, id -> nav.navigate(if (type == "movie") "movie/$id" else "show/$id") }

    MaterialTheme(colorScheme = tvScheme) {
        NavHost(nav, startDestination = "home") {
            composable("home") {
                TvHome(home, email, onOpen = onOpen, onExplore = { nav.navigate("explore") }, onSearch = { nav.navigate("search") })
            }
            composable("explore") { TvExplore(explore, onOpen) }
            composable("search") { TvSearch(explore, onOpen) }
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
