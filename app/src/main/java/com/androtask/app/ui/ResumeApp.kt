package com.androtask.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

/**
 * Screen size from which the editor shows a live preview beside it: tablets and unfolded
 * foldables. Phones in landscape are wide enough but too short; the page would be a thin strip.
 */
private const val SIDE_BY_SIDE_MIN_WIDTH_DP = 840
private const val SIDE_BY_SIDE_MIN_HEIGHT_DP = 480

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ResumeApp(vm: ResumeViewModel = viewModel()) {
    val nav = rememberNavController()
    val shared by vm.sharedJob.collectAsState()
    val config = LocalConfiguration.current
    val wide = config.screenWidthDp >= SIDE_BY_SIDE_MIN_WIDTH_DP && config.screenHeightDp >= SIDE_BY_SIDE_MIN_HEIGHT_DP
    LaunchedEffect(shared) { if (shared != null) nav.navigate("share") { launchSingleTop = true } }
    // Test tags double as resource ids so UI Automator (Baseline Profile, benchmarks) can find them.
    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        NavHost(navController = nav, startDestination = "home") {
            composable("home") {
                HomeScreen(vm, onOpen = { nav.navigate("edit/$it") }, onPreview = { nav.navigate("preview/$it") })
            }
            composable("edit/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                val editor = @Composable {
                    EditorScreen(
                        vm, id,
                        onBack = { nav.popBackStack() },
                        onPreview = { nav.navigate("preview/$id") },
                        // Open the AI-improved copy in place of the original's editor.
                        onOpenResume = { newId -> nav.navigate("edit/$newId") { popUpTo("home") } },
                        inlinePreview = wide,
                    )
                }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) { editor() }
                        VerticalDivider()
                        Box(Modifier.weight(1f)) { PreviewScreen(vm, id, onBack = {}, embedded = true) }
                    }
                } else editor()
            }
            composable("share") {
                ShareJobScreen(
                    vm,
                    onDone = { newId ->
                        vm.clearSharedJob()
                        nav.navigate("edit/$newId") { popUpTo("home") }
                    },
                    onCancel = { vm.clearSharedJob(); if (!nav.popBackStack()) nav.navigate("home") },
                )
            }
            composable("preview/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                PreviewScreen(vm, id, onBack = { nav.popBackStack() })
            }
        }
    }
}
