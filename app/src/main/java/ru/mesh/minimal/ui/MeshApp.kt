package ru.mesh.minimal.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.Grade
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ru.mesh.minimal.data.Session
import ru.mesh.minimal.data.ThemeMode
import ru.mesh.minimal.ui.components.AttachmentViewer
import ru.mesh.minimal.ui.components.CdzScreen
import ru.mesh.minimal.ui.screens.DiaryScreen
import ru.mesh.minimal.ui.screens.HomeworkScreen
import ru.mesh.minimal.ui.screens.MarksScreen
import ru.mesh.minimal.ui.screens.PortfolioScreen
import ru.mesh.minimal.ui.screens.ProfileScreen
import ru.mesh.minimal.ui.screens.ScheduleScreen
import ru.mesh.minimal.ui.theme.MeshTheme

@Composable
fun MeshApp(vm: MainViewModel) {
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    val view = LocalView.current
    val activity = LocalContext.current as? Activity
    SideEffect {
        if (activity != null) {
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MeshTheme(darkTheme = darkTheme) {
        val appState by vm.appState.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }

        LaunchedEffect(vm) {
            vm.messages.collect { message ->
                snackbarHostState.showSnackbar(message)
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            when (val state = appState) {
                AppState.Booting -> BootPane()
                is AppState.Login -> LoginScreen(vm = vm, error = state.error)
                is AppState.Ready -> MainScaffold(
                    vm = vm,
                    session = state.session,
                    snackbarHostState = snackbarHostState,
                )
            }
        }
    }
}

@Composable
private fun BootPane() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(22.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.School,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp),
                )
            }
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
        }
    }
}

private data class Tab(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val tabs = listOf(
    Tab("diary", "Дневник", Icons.Outlined.EventNote),
    Tab("schedule", "Расписание", Icons.Outlined.CalendarMonth),
    Tab("homework", "Задания", Icons.Outlined.Assignment),
    Tab("marks", "Оценки", Icons.Outlined.Grade),
    Tab("portfolio", "Портфолио", Icons.Outlined.WorkspacePremium),
)

@Composable
private fun MainScaffold(
    vm: MainViewModel,
    session: Session,
    snackbarHostState: SnackbarHostState,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val child = session.child
    val attachmentView by vm.attachmentView.collectAsStateWithLifecycle()
    val cdzView by vm.cdzView.collectAsStateWithLifecycle()
    val webLoginRequest by vm.webLoginRequest.collectAsStateWithLifecycle()
    val cdzSessionFull by vm.cdzSessionFull.collectAsStateWithLifecycle()

    // После входа через сайт cookie-сессия стала полной: закрываем WebView
    // и автоматически перезапускаем последнее ЦДЗ.
    LaunchedEffect(webLoginRequest, cdzSessionFull) {
        if (webLoginRequest && cdzSessionFull) {
            vm.dismissWebLogin()
            vm.retryCdz()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (currentRoute != "profile") {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "diary",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable("diary") {
                DiaryScreen(vm = vm, child = child, onProfile = { navController.navigate("profile") })
            }
            composable("schedule") {
                ScheduleScreen(vm = vm, child = child, onProfile = { navController.navigate("profile") })
            }
            composable("homework") {
                HomeworkScreen(vm = vm, child = child, onProfile = { navController.navigate("profile") })
            }
            composable("marks") {
                MarksScreen(vm = vm, child = child, onProfile = { navController.navigate("profile") })
            }
            composable("portfolio") {
                PortfolioScreen(vm = vm, child = child, onProfile = { navController.navigate("profile") })
            }
            composable("profile") {
                ProfileScreen(vm = vm, onBack = { navController.popBackStack() })
            }
        }
    }

        AttachmentViewer(
            state = attachmentView,
            onDismiss = { vm.dismissAttachment() },
        )
        if (cdzView !is CdzViewState.Idle) {
            CdzScreen(
                vm = vm,
                state = cdzView,
                onClose = { vm.dismissCdz() },
                onRetry = { vm.retryCdz() },
                onWebLogin = { vm.requestWebLogin() },
            )
        }

        if (webLoginRequest) {
            WebLoginScreen(
                vm = vm,
                onClose = { vm.dismissWebLogin() },
                autoCloseOnLogin = false,
            )
        }
    }
}
