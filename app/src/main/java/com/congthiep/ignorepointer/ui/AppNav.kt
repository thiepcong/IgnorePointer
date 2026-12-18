package com.congthiep.ignorepointer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.congthiep.ignorepointer.di.AppGraph

object Routes {
    const val HOME = "home"
    const val ONBOARDING = "onboarding"
    const val SETTINGS = "settings"
    const val PROFILE = "profile/{id}"
    const val EDITOR = "editor/{id}"
    const val APPS = "apps/{id}"

    fun profile(id: String) = "profile/$id"
    fun editor(id: String) = "editor/$id"
    fun apps(id: String) = "apps/$id"
}

@Composable
fun AppNav(graph: AppGraph) {
    val connected by graph.guardState.serviceConnected.collectAsState()
    if (!connected) {
        OnboardingScreen()
        return
    }
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                graph = graph,
                onOpenProfile = { nav.navigate(Routes.profile(it)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onEditZones = { nav.navigate(Routes.editor(it)) },
            )
        }
        composable(Routes.SETTINGS) { SettingsScreen(graph, onBack = back) }
        composable(Routes.PROFILE, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            ProfileScreen(
                graph = graph,
                profileId = id,
                onBack = back,
                onChooseApps = { nav.navigate(Routes.apps(id)) },
                onEditZones = { nav.navigate(Routes.editor(id)) },
            )
        }
        composable(Routes.APPS, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            AppsScreen(graph, entry.arguments?.getString("id").orEmpty(), onBack = back)
        }
        composable(Routes.EDITOR, listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            EditorScreen(graph, entry.arguments?.getString("id").orEmpty(), onDone = back)
        }
    }
}
