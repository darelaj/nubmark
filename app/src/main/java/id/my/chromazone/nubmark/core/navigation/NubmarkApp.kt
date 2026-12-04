package id.my.chromazone.nubmark.core.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.feature.collection.KitListRoute
import id.my.chromazone.nubmark.feature.kitform.AddKitEffect
import id.my.chromazone.nubmark.feature.kitform.AddKitRoute
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

private sealed interface TabRoute {
    @Serializable data object Home : TabRoute
    @Serializable data object Collection : TabRoute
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

private enum class Tab(
    val route: TabRoute,
    @get:StringRes val label: Int,
    @get:DrawableRes val icon: Int,
    @get:StringRes val title: Int,
    @get:StringRes val description: Int,
) {
    Home(TabRoute.Home, R.string.tab_home, R.drawable.ic_nav_home, R.string.app_name, R.string.empty_home),
    Collection(TabRoute.Collection, R.string.tab_collection, R.drawable.ic_nav_collection, R.string.title_collection, R.string.empty_collection),
    Wishlist(TabRoute.Wishlist, R.string.tab_wishlist, R.drawable.ic_nav_wishlist, R.string.title_wishlist, R.string.empty_wishlist),
    Builds(TabRoute.Builds, R.string.tab_builds, R.drawable.ic_nav_builds, R.string.title_builds, R.string.empty_builds),
    Profile(TabRoute.Profile, R.string.tab_profile, R.drawable.ic_nav_profile, R.string.title_profile, R.string.empty_profile),
}

@Composable
internal fun NubmarkApp(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val currentEntry by navController.currentBackStackEntryAsState()
    val formVisible = currentEntry?.destination?.hasRoute<AddKitDestination>() == true
    val selected = Tab.entries.firstOrNull { tab ->
        currentEntry?.destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true
    } ?: Tab.Home

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (!formVisible) {
                NubmarkNavigationBar(selected = selected, onTabSelected = { tab ->
                    if (tab != selected) {
                        navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                })
            }
        },
    ) { insets ->
        NavHost(
            navController = navController,
            startDestination = TabRoute.Home,
            modifier = Modifier.padding(insets).consumeWindowInsets(insets),
        ) {
            composable<TabRoute.Home> { TabLanding(Tab.Home) }
            composable<TabRoute.Collection> {
                KitListRoute(
                    wishlist = false,
                    onAdd = { navController.navigate(AddKitDestination(false)) { launchSingleTop = true } },
                    onEdit = { navController.navigate(AddKitDestination(false, it.id.toString())) },
                )
            }
            composable<TabRoute.Wishlist> {
                KitListRoute(
                    wishlist = true,
                    onAdd = { navController.navigate(AddKitDestination(true)) { launchSingleTop = true } },
                    onEdit = { navController.navigate(AddKitDestination(true, it.id.toString())) },
                    onMove = {
                        navController.navigate(
                            AddKitDestination(wishlist = true, kitId = it.id.toString(), moveToCollection = true),
                        )
                    },
                )
            }
            composable<TabRoute.Builds> { TabLanding(Tab.Builds) }
            composable<TabRoute.Profile> { TabLanding(Tab.Profile) }
            composable<AddKitDestination> {
                AddKitRoute(
                    onBack = { navController.popBackStack() },
                    onSaved = { effect ->
                        navController.popBackStack()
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
    val colors = MaterialTheme.colorScheme
    NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp) {
        Tab.entries.forEach { tab ->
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
                        text = stringResource(tab.label),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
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
}

@Composable
private fun TabLanding(tab: Tab, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(tab.title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(tab.description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NubmarkHomePreview() {
    NubmarkTheme { NubmarkApp() }
}
