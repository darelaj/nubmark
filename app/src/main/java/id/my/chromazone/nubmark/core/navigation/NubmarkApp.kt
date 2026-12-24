package id.my.chromazone.nubmark.core.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import id.my.chromazone.nubmark.BuildConfig
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.feature.backup.BackupRoute
import id.my.chromazone.nubmark.feature.builds.BuildsRoute
import id.my.chromazone.nubmark.feature.cloud.CloudSettingsRoute
import id.my.chromazone.nubmark.feature.collection.KitListRoute
import id.my.chromazone.nubmark.feature.expenses.ExpenseRoute
import id.my.chromazone.nubmark.feature.home.HomeRoute
import id.my.chromazone.nubmark.feature.home.HomeShortcut
import id.my.chromazone.nubmark.feature.kitdetail.KitDetailRoute
import id.my.chromazone.nubmark.feature.kitform.AddKitEffect
import id.my.chromazone.nubmark.feature.kitform.AddKitRoute
import id.my.chromazone.nubmark.feature.profile.AboutScreen
import id.my.chromazone.nubmark.feature.profile.ProfileScreen
import id.my.chromazone.nubmark.feature.statistics.StatisticsRoute
import id.my.chromazone.nubmark.feature.timer.TimerMiniPlayer
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

private sealed interface TabRoute {
    @Serializable data object Home : TabRoute
    @Serializable data class Collection(val status: String? = null) : TabRoute
    @Serializable data object Wishlist : TabRoute
    @Serializable data object Builds : TabRoute
    @Serializable data object Profile : TabRoute
}

@Serializable
internal data class AddKitDestination(
    val wishlist: Boolean,
    val kitId: String? = null,
    val moveToCollection: Boolean = false,
)

@Serializable
internal data class KitDetailDestination(val kitId: String)

@Serializable
internal data class ExpenseDestination(val kitId: String? = null)

@Serializable
internal data object StatisticsDestination

@Serializable
internal data object LocalBackupDestination

@Serializable
internal data object AboutDestination

@Serializable
internal data object CloudSettingsDestination

private enum class Tab(
    val route: TabRoute,
    @get:StringRes val label: Int,
    @get:DrawableRes val icon: Int,
) {
    Home(TabRoute.Home, R.string.tab_home, R.drawable.ic_nav_home),
    Collection(TabRoute.Collection(), R.string.tab_collection, R.drawable.ic_nav_collection),
    Wishlist(TabRoute.Wishlist, R.string.tab_wishlist, R.drawable.ic_nav_wishlist),
    Builds(TabRoute.Builds, R.string.tab_builds, R.drawable.ic_nav_builds),
    Profile(TabRoute.Profile, R.string.tab_profile, R.drawable.ic_nav_profile),
}

private const val SCREEN_ENTER_MS = 220
private const val SCREEN_EXIT_MS = 150

private fun NavBackStackEntry.isTab() = Tab.entries.any { destination.hasRoute(it.route::class) }

@Composable
internal fun NubmarkApp(modifier: Modifier = Modifier, onKitDeleted: () -> Unit = {}) {
    val navController = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val currentEntry by navController.currentBackStackEntryAsState()
    val hideNavigationBar = currentEntry?.destination?.let {
        it.hasRoute<AddKitDestination>() || it.hasRoute<KitDetailDestination>() ||
            it.hasRoute<ExpenseDestination>() || it.hasRoute<StatisticsDestination>() ||
            it.hasRoute<LocalBackupDestination>() || it.hasRoute<AboutDestination>() ||
            it.hasRoute<CloudSettingsDestination>()
    } == true
    val selected = Tab.entries.firstOrNull { tab ->
        currentEntry?.destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true
    } ?: Tab.Home
    val navigateToTab: (TabRoute, Boolean) -> Unit = { route, restore ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = restore
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (!hideNavigationBar) {
                Column {
                    TimerMiniPlayer(onOpen = {
                        navController.navigate(KitDetailDestination(it.toString())) { launchSingleTop = true }
                    })
                    HorizontalDivider()
                    NubmarkNavigationBar(selected = selected, onTabSelected = { tab ->
                        if (tab != selected) navigateToTab(tab.route, true)
                    })
                }
            }
        },
    ) { insets ->
        NavHost(
            navController = navController,
            startDestination = TabRoute.Home,
            modifier = Modifier.padding(insets).consumeWindowInsets(insets),
            enterTransition = {
                val fade = fadeIn(tween(SCREEN_ENTER_MS))
                if (targetState.isTab()) fade else fade + slideInHorizontally(tween(SCREEN_ENTER_MS)) { it / 10 }
            },
            exitTransition = { fadeOut(tween(SCREEN_EXIT_MS)) },
            popEnterTransition = { fadeIn(tween(SCREEN_ENTER_MS)) },
            popExitTransition = {
                val fade = fadeOut(tween(SCREEN_EXIT_MS))
                if (initialState.isTab()) fade else fade + slideOutHorizontally(tween(SCREEN_EXIT_MS)) { it / 10 }
            },
        ) {
            composable<TabRoute.Home> {
                HomeRoute(
                    onAdd = { navController.navigate(AddKitDestination(false)) { launchSingleTop = true } },
                    onOpenCollection = { status ->
                        navigateToTab(TabRoute.Collection(status?.name), false)
                    },
                    onOpenKit = {
                        navController.navigate(KitDetailDestination(it.id.toString())) { launchSingleTop = true }
                    },
                    onShortcut = { shortcut ->
                        when (shortcut) {
                            HomeShortcut.COLLECTION -> navigateToTab(TabRoute.Collection(), false)
                            HomeShortcut.WISHLIST -> navigateToTab(TabRoute.Wishlist, true)
                            HomeShortcut.BUILDS -> navigateToTab(TabRoute.Builds, true)
                            HomeShortcut.STATISTICS -> navController.navigate(StatisticsDestination) { launchSingleTop = true }
                        }
                    },
                )
            }
            composable<TabRoute.Collection> {
                KitListRoute(
                    wishlist = false,
                    onAdd = { navController.navigate(AddKitDestination(false)) { launchSingleTop = true } },
                    onKitClick = {
                        navController.navigate(KitDetailDestination(it.id.toString())) { launchSingleTop = true }
                    },
                )
            }
            composable<TabRoute.Wishlist> {
                KitListRoute(
                    wishlist = true,
                    onAdd = { navController.navigate(AddKitDestination(true)) { launchSingleTop = true } },
                    onKitClick = { navController.navigate(AddKitDestination(true, it.id.toString())) },
                    onMove = {
                        navController.navigate(
                            AddKitDestination(wishlist = true, kitId = it.id.toString(), moveToCollection = true),
                        )
                    },
                )
            }
            composable<TabRoute.Builds> {
                BuildsRoute(
                    onOpenCollection = {
                        navigateToTab(TabRoute.Collection(), false)
                    },
                    onOpenKit = {
                        navController.navigate(KitDetailDestination(it.toString())) { launchSingleTop = true }
                    },
                )
            }
            composable<TabRoute.Profile> {
                ProfileScreen(
                    onExpenses = { navController.navigate(ExpenseDestination()) { launchSingleTop = true } },
                    onStatistics = { navController.navigate(StatisticsDestination) { launchSingleTop = true } },
                    onBackup = { navController.navigate(LocalBackupDestination) { launchSingleTop = true } },
                    onAbout = { navController.navigate(AboutDestination) { launchSingleTop = true } },
                    onCloud = if (BuildConfig.CLOUD_URL.isBlank()) null else {
                        { navController.navigate(CloudSettingsDestination) { launchSingleTop = true } }
                    },
                )
            }
            composable<StatisticsDestination> {
                StatisticsRoute(onBack = { navController.popBackStack() })
            }
            composable<LocalBackupDestination> {
                BackupRoute(onBack = { navController.popBackStack() })
            }
            composable<AboutDestination> {
                AboutScreen(onBack = { navController.popBackStack() })
            }
            composable<CloudSettingsDestination> {
                CloudSettingsRoute(onBack = { navController.popBackStack() })
            }
            composable<KitDetailDestination> {
                KitDetailRoute(
                    onBack = { navController.popBackStack() },
                    onEdit = { navController.navigate(AddKitDestination(false, it.toString())) },
                    onOpenExpenses = { navController.navigate(ExpenseDestination(it.toString())) { launchSingleTop = true } },
                )
            }
            composable<ExpenseDestination> {
                ExpenseRoute(
                    onBack = { navController.popBackStack() },
                    onEditKit = { navController.navigate(AddKitDestination(false, it.toString())) },
                )
            }
            composable<AddKitDestination> {
                AddKitRoute(
                    onBack = { navController.popBackStack() },
                    onSaved = { effect ->
                        val deletedFromDetail = effect == AddKitEffect.DELETED &&
                            navController.previousBackStackEntry?.destination?.hasRoute<KitDetailDestination>() == true
                        navController.popBackStack()
                        if (deletedFromDetail) navController.popBackStack()
                        if (effect == AddKitEffect.DELETED) onKitDeleted()
                        val message = when (effect) {
                            AddKitEffect.SAVED -> R.string.kit_saved
                            AddKitEffect.DELETED -> R.string.kit_deleted
                            AddKitEffect.MOVED -> R.string.kit_moved
                        }
                        scope.launch { snackbar.showSnackbar(resources.getString(message)) }
                    },
                )
            }
        }
    }
}

@Composable
private fun NubmarkNavigationBar(selected: Tab, onTabSelected: (Tab) -> Unit) {
    val tabs = Tab.entries.map { it to stringResource(it.label) }
    val style = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val insets = NavigationBarDefaults.windowInsets
    val horizontalInsets = insets.getLeft(density, layoutDirection) + insets.getRight(density, layoutDirection)
    val itemSpacing = 8.dp
    val colors = MaterialTheme.colorScheme

    BoxWithConstraints {
        val spacing = itemSpacing * (tabs.size - 1)
        val availableWidth = with(density) { (maxWidth - spacing).toPx() } - horizontalInsets
        val widthPerTab = availableWidth / tabs.size
        val canUseOneRow = tabs.all { (_, label) -> measurer.measure(label, style).size.width <= widthPerTab }
        NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp, windowInsets = insets) {
            if (canUseOneRow) {
                NubmarkNavigationItems(tabs, selected, onTabSelected)
            } else {
                Column(Modifier.fillMaxWidth()) {
                    listOf(tabs.take(3), tabs.drop(3)).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp),
                            horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                        ) {
                            NubmarkNavigationItems(row, selected, onTabSelected)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.NubmarkNavigationItems(
    tabs: List<Pair<Tab, String>>,
    selected: Tab,
    onTabSelected: (Tab) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    tabs.forEach { (tab, label) ->
        NavigationBarItem(
            selected = tab == selected,
            onClick = { onTabSelected(tab) },
            icon = {
                Icon(
                    painter = painterResource(tab.icon),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            },
            label = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = colors.primary,
                selectedTextColor = colors.primary,
                indicatorColor = colors.primaryContainer,
                unselectedIconColor = colors.onSurfaceVariant,
                unselectedTextColor = colors.onSurfaceVariant,
            ),
        )
    }
}
