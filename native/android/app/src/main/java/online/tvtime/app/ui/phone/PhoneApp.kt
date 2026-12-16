package online.tvtime.app.ui.phone

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import online.tvtime.app.ui.AppViewModel
import online.tvtime.app.ui.ExploreViewModel
import online.tvtime.app.ui.TitleViewModel
import online.tvtime.app.ui.TttColors

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Shows", Icons.Default.Tv),
    Tab("explore", "Explore", Icons.Default.Explore),
    Tab("search", "Search", Icons.Default.Search),
)

/** Opens a show ("tv") or movie page. */
fun NavHostController.openTitle(type: String, id: Int) = navigate(if (type == "movie") "movie/$id" else "show/$id")

@Composable
fun PhoneApp(vm: AppViewModel, userId: String, email: String?) {
    val nav = rememberNavController()
    val home by vm.home.collectAsStateWithLifecycle()
    val explore: ExploreViewModel = viewModel { ExploreViewModel(userId) }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val onOpen: (String, Int) -> Unit = { type, id -> nav.openTitle(type, id) }

    Scaffold(
        containerColor = TttColors.Bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar(containerColor = TttColors.Card) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.Black,
                                indicatorColor = TttColors.Yellow,
                                selectedTextColor = TttColors.Yellow,
                                unselectedIconColor = TttColors.Muted,
                                unselectedTextColor = TttColors.Muted,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad).fillMaxSize()) {
            composable("home") { PhoneHome(home, email, onRefresh = vm::refresh, onOpen = onOpen) }
            composable("explore") { PhoneExplore(explore, onOpen) }
            composable("search") { PhoneSearch(explore, onOpen) }
            composable("show/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { e ->
                val id = e.arguments!!.getInt("id")
                val title: TitleViewModel = viewModel { TitleViewModel(userId, "tv", id, vm::refresh) }
                PhoneTitle(title, onBack = { nav.popBackStack() })
            }
            composable("movie/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { e ->
                val id = e.arguments!!.getInt("id")
                val title: TitleViewModel = viewModel { TitleViewModel(userId, "movie", id, vm::refresh) }
                PhoneTitle(title, onBack = { nav.popBackStack() })
            }
        }
    }
}
