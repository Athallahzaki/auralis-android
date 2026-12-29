package me.auralis.client

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import me.auralis.client.ui.CollectionScreen
import me.auralis.client.ui.HomeScreen
import me.auralis.client.ui.LibraryScreen
import me.auralis.client.ui.MiniPlayer
import me.auralis.client.ui.NowPlayingScreen
import me.auralis.client.ui.PairLoginScreen
import me.auralis.client.ui.PasteLoginScreen
import me.auralis.client.ui.QueueScreen
import me.auralis.client.ui.SearchInputScreen
import me.auralis.client.ui.SearchResultsScreen
import me.auralis.client.ui.SettingsScreen
import me.auralis.client.ui.SetupScreen
import me.auralis.client.ui.WebLoginScreen
import me.auralis.client.ui.YtmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: MainViewModel = viewModel()
            val themeMode by vm.themeMode.collectAsStateWithLifecycle()
            val colorScheme by vm.colorScheme.collectAsStateWithLifecycle()
            YtmTheme(themeMode = themeMode, colorSchemeKey = colorScheme) {
                AppRoot(vm)
            }
        }
    }
}

private val tabs = listOf(
    Triple("home", "Home", Icons.Default.Home),
    Triple("library", "Library", Icons.Default.LibraryMusic),
    Triple("settings", "Settings", Icons.Default.Settings)
)

fun collectionRoute(kind: String, id: String, title: String, seedVideoId: String? = null) =
    "collection/$kind/${Uri.encode(id)}?title=${Uri.encode(title)}&seed=${Uri.encode(seedVideoId.orEmpty())}"

fun searchInputRoute(query: String = "") = "search_input?q=${Uri.encode(query)}"
fun searchResultsRoute(query: String) = "search_results?q=${Uri.encode(query)}"

@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as App
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.message.value = null }
    }

    val isTab = route in tabs.map { it.first }
    val isSearchResults = route?.startsWith("search_results") == true
    val showBottomNav = isTab || isSearchResults
    val showMiniPlayer = showBottomNav || route?.startsWith("collection") == true

    fun goHomeAfterLogin() {
        vm.resetLogin()
        vm.loadProfile()
        nav.navigate("home") { popUpTo(nav.graph.id) { inclusive = true } }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showMiniPlayer) Column {
                MiniPlayer(app.player) { nav.navigate("now") }
                if (showBottomNav) NavigationBar {
                    tabs.forEach { (r, label, icon) ->
                        val selected = route == r || (r == "home" && isSearchResults)
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                nav.navigate(r) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(icon, label) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        NavHost(
            nav,
            startDestination = if (app.prefs.loggedIn) "home" else "setup",
            modifier = Modifier.padding(pad)
        ) {
            composable("setup") {
                SetupScreen(vm, onWeb = { nav.navigate("login/web") }, onPaste = { nav.navigate("login/paste") },
                    onPair = { nav.navigate("login/pair") })
            }
            composable("login/web") {
                WebLoginScreen(vm, onBack = { nav.popBackStack() },
                    onPaste = { nav.navigate("login/paste") { popUpTo("login/web") { inclusive = true } } },
                    onDone = { goHomeAfterLogin() })
            }
            composable("login/paste") {
                PasteLoginScreen(vm, onBack = { nav.popBackStack() }, onDone = { goHomeAfterLogin() })
            }
            composable("login/pair") {
                PairLoginScreen(vm, onBack = { nav.popBackStack() }, onDone = { goHomeAfterLogin() })
            }
            composable("queue") { QueueScreen(vm, onBack = { nav.popBackStack() }) }
            composable("home") {
                HomeScreen(
                    vm,
                    onOpen = { nav.navigate(collectionRoute("yt", it.id, it.title, it.seedVideoId)) },
                    onSearch = { nav.navigate(searchInputRoute()) },
                    onRelogin = { nav.navigate("setup") }
                )
            }
            composable(
                "search_input?q={q}",
                arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })
            ) { e ->
                SearchInputScreen(
                    vm,
                    initialQuery = e.arguments?.getString("q").orEmpty(),
                    onBack = { nav.popBackStack() },
                    onSubmit = { q ->
                        nav.navigate(searchResultsRoute(q)) {
                            popUpTo("home") { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(
                "search_results?q={q}",
                arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })
            ) { e ->
                SearchResultsScreen(
                    vm,
                    query = e.arguments?.getString("q").orEmpty(),
                    onBack = { nav.popBackStack("home", inclusive = false) },
                    onEditQuery = { q -> nav.navigate(searchInputRoute(q)) },
                    onOpen = { nav.navigate(collectionRoute("yt", it.id, it.title, it.seedVideoId)) },
                    onRelogin = { nav.navigate("setup") }
                )
            }
            composable("library") {
                LibraryScreen(
                    vm,
                    onOpenYt = { nav.navigate(collectionRoute("yt", it.id, it.title, it.seedVideoId)) },
                    onOpenLocal = { id, name -> nav.navigate(collectionRoute("local", id.toString(), name)) },
                    onRelogin = { nav.navigate("setup") }
                )
            }
            composable("settings") {
                SettingsScreen(
                    vm,
                    onRelogin = { nav.navigate("setup") },
                    onLogout = {
                        vm.logout()
                        nav.navigate("setup") { popUpTo(nav.graph.id) { inclusive = true } }
                    }
                )
            }
            composable(
                "collection/{kind}/{id}?title={title}&seed={seed}",
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType },
                    navArgument("id") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("seed") { type = NavType.StringType; defaultValue = "" }
                )
            ) { e ->
                CollectionScreen(
                    vm,
                    kind = e.arguments?.getString("kind").orEmpty(),
                    id = e.arguments?.getString("id").orEmpty(),
                    title = e.arguments?.getString("title").orEmpty(),
                    seedVideoId = e.arguments?.getString("seed")?.ifBlank { null },
                    onBack = { nav.popBackStack() },
                    onOpen = { nav.navigate(collectionRoute("yt", it.id, it.title, it.seedVideoId)) },
                    onRelogin = { nav.navigate("setup") }
                )
            }
            composable("now") { NowPlayingScreen(vm, onBack = { nav.popBackStack() }, onQueue = { nav.navigate("queue") }) }
        }
    }
}
