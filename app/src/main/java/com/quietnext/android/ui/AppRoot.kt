package com.quietnext.android.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.quietnext.android.AppContainer
import com.quietnext.android.core.QuietNextTheme
import com.quietnext.android.data.SyncAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

object AppRoutes {
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val SEARCH = "search"
    const val DAILY = "daily"
    const val CALENDAR = "calendar"
    const val REVIEW = "review"
    const val READING = "reading"
    const val EPUB = "epub/{docId}"
    const val TRASH = "trash"
    const val TEMPLATES = "templates"
    const val SETTINGS = "settings"
    const val DOCUMENT = "document/{docId}?splitId={splitId}"

    fun document(docId: String, splitId: String? = null): String {
        val safeId = android.net.Uri.encode(docId)
        return if (splitId.isNullOrBlank()) {
            "document/$safeId"
        } else {
            "document/$safeId?splitId=${android.net.Uri.encode(splitId)}"
        }
    }

    fun epub(docId: String): String = "epub/${android.net.Uri.encode(docId)}"
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun QuietNextRoot(
    container: AppContainer,
    openCalendarRequest: Boolean,
    onOpenCalendarHandled: () -> Unit,
) {
    val settings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val dark = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    val view = LocalView.current
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    val navController = rememberNavController()
    val startDestination = remember {
        if (container.settingsStore.settings.value.welcomeSeen) AppRoutes.HOME else AppRoutes.WELCOME
    }
    val openDoc: (com.quietnext.android.data.DocumentEntity) -> Unit = { doc ->
        if (doc.kind == com.quietnext.android.data.DocKind.EPUB) {
            navController.navigate(AppRoutes.epub(doc.id))
        } else {
            navController.navigate(AppRoutes.document(doc.id))
        }
    }

    LaunchedEffect(openCalendarRequest) {
        if (openCalendarRequest) {
            navController.navigate(AppRoutes.CALENDAR) { launchSingleTop = true }
            onOpenCalendarHandled()
        }
    }

    QuietNextTheme(settings) {
        Surface(modifier = Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.fillMaxSize(),
            ) {
                composable(AppRoutes.WELCOME) {
                    WelcomeScreen(
                        container = container,
                        onDone = {
                            navController.navigate(AppRoutes.HOME) {
                                popUpTo(AppRoutes.WELCOME) { inclusive = true }
                            }
                        },
                    )
                }
                composable(AppRoutes.HOME) {
                    HomeScreen(
                        container = container,
                        onOpenDocument = { doc -> openDoc(doc) },
                        onNavigate = { route ->
                            navController.navigate(route) { launchSingleTop = true }
                        },
                    )
                }
                composable(AppRoutes.SEARCH) {
                    SearchScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenDocument = { doc -> openDoc(doc) },
                    )
                }
                composable(AppRoutes.DAILY) {
                    DailyScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenDocument = { id ->
                            navController.navigate(AppRoutes.document(id))
                        },
                    )
                }
                composable(AppRoutes.CALENDAR) {
                    CalendarScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenDocument = { id -> navController.navigate(AppRoutes.document(id)) },
                    )
                }
                composable(AppRoutes.REVIEW) {
                    ReviewScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(AppRoutes.READING) {
                    ReadingScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenBook = { id -> navController.navigate(AppRoutes.epub(id)) },
                    )
                }
                composable(
                    route = AppRoutes.EPUB,
                    arguments = listOf(navArgument("docId") { type = NavType.StringType }),
                ) { backStackEntry ->
                    val docId = backStackEntry.arguments?.getString("docId").orEmpty()
                    EpubReaderScreen(
                        container = container,
                        docId = docId,
                        onBack = { navController.popBackStack() },
                        onOpenDocument = { id -> navController.navigate(AppRoutes.document(id)) },
                    )
                }
                composable(AppRoutes.TRASH) {
                    TrashScreen(container = container, onBack = { navController.popBackStack() })
                }
                composable(AppRoutes.TEMPLATES) {
                    TemplatesScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenDocument = { id -> navController.navigate(AppRoutes.document(id)) },
                    )
                }
                composable(AppRoutes.SETTINGS) {
                    SettingsScreen(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } },
                    )
                }
                composable(
                    route = AppRoutes.DOCUMENT,
                    arguments = listOf(
                        navArgument("docId") { type = NavType.StringType },
                        navArgument("splitId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { backStackEntry ->
                    val docId = backStackEntry.arguments?.getString("docId").orEmpty()
                    val splitId = backStackEntry.arguments?.getString("splitId")
                    DocumentScreen(
                        container = container,
                        docId = docId,
                        splitId = splitId,
                        onBack = { navController.popBackStack() },
                        onOpenDocument = { id -> navController.navigate(AppRoutes.document(id)) },
                        onStartSplit = { otherId ->
                            navController.navigate(AppRoutes.document(docId, otherId))
                        },
                        onOpenSettings = {
                            navController.navigate(AppRoutes.SETTINGS) { launchSingleTop = true }
                        },
                    )
                }
            }
        }
    }
}
