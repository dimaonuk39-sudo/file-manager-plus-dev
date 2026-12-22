package com.fmplus.dev.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fmplus.dev.data.model.FileCategory
import com.fmplus.dev.data.model.Storages
import com.fmplus.dev.ui.screens.EditorScreen
import com.fmplus.dev.ui.screens.ExplorerScreen
import com.fmplus.dev.ui.screens.HomeScreen
import com.fmplus.dev.ui.screens.HttpClientScreen
import com.fmplus.dev.ui.screens.RemoteBrowseScreen
import com.fmplus.dev.ui.screens.RemoteScreen
import com.fmplus.dev.ui.screens.SafScreen
import com.fmplus.dev.ui.screens.SettingsScreen
import com.fmplus.dev.ui.screens.TerminalScreen
import com.fmplus.dev.ui.screens.TileAction
import com.fmplus.dev.ui.screens.TrashScreen
import com.fmplus.dev.ui.theme.Graphite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val EXPLORER = "explorer?path={path}&category={category}"
    fun explorer(path: String, category: FileCategory? = null): String =
        "explorer?path=${Uri.encode(path)}&category=${category?.name ?: ""}"

    const val EDITOR = "editor?path={path}"
    fun editor(path: String): String = "editor?path=${Uri.encode(path)}"

    const val TRASH = "trash"
    const val TERMINAL = "terminal"
    const val HTTP = "http"
    const val REMOTES = "remotes"
    const val REMOTE_BROWSE = "remote_browse/{profileId}"
    fun remoteBrowse(profileId: String): String = "remote_browse/${Uri.encode(profileId)}"
    const val SETTINGS = "settings"
    const val SAF = "saf"
}

@Composable
fun AppRoot() {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    val goBack: () -> Unit = {
        if (!navController.popBackStack()) {
            navController.navigate(Routes.HOME) { launchSingleTop = true }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = { DrawerContent(navController, drawerState, scope) }
    ) {
        NavHost(navController = navController, startDestination = Routes.HOME) {
            composable(Routes.HOME) {
                HomeScreen(
                    onMenu = openDrawer,
                    onSettings = { navController.navigate(Routes.SETTINGS) },
                    onTileClick = { action ->
                        when (action) {
                            is TileAction.Browse -> navController.navigate(Routes.explorer(action.path, action.category))
                            TileAction.Remotes -> navController.navigate(Routes.REMOTES)
                            TileAction.Trash -> navController.navigate(Routes.TRASH)
                            TileAction.Settings -> navController.navigate(Routes.SETTINGS)
                            TileAction.Terminal -> navController.navigate(Routes.TERMINAL)
                            TileAction.HttpClient -> navController.navigate(Routes.HTTP)
                            TileAction.Saf -> navController.navigate(Routes.SAF)
                        }
                    }
                )
            }
            composable(
                route = Routes.EXPLORER,
                arguments = listOf(
                    navArgument("path") { type = NavType.StringType; defaultValue = "" },
                    navArgument("category") { type = NavType.StringType; defaultValue = "" }
                )
            ) { entry ->
                val path = entry.arguments?.getString("path")?.takeIf { it.isNotBlank() } ?: Storages.primaryRoot
                val category = FileCategory.fromName(entry.arguments?.getString("category")?.takeIf { it.isNotBlank() })
                ExplorerScreen(
                    initialPath = path,
                    initialCategory = category,
                    onMenu = openDrawer,
                    onBack = goBack,
                    onOpenFolder = { p -> navController.navigate(Routes.explorer(p)) },
                    onOpenEditor = { p -> navController.navigate(Routes.editor(p)) }
                )
            }
            composable(
                route = Routes.EDITOR,
                arguments = listOf(navArgument("path") { type = NavType.StringType })
            ) { entry ->
                EditorScreen(
                    path = entry.arguments?.getString("path").orEmpty(),
                    onBack = goBack
                )
            }
            composable(Routes.TRASH) { TrashScreen(onMenu = openDrawer, onBack = goBack) }
            composable(Routes.TERMINAL) { TerminalScreen(onMenu = openDrawer, onBack = goBack) }
            composable(Routes.HTTP) { HttpClientScreen(onMenu = openDrawer, onBack = goBack) }
            composable(Routes.REMOTES) {
                RemoteScreen(
                    onMenu = openDrawer,
                    onBack = goBack,
                    onOpenProfile = { id -> navController.navigate(Routes.remoteBrowse(id)) }
                )
            }
            composable(
                route = Routes.REMOTE_BROWSE,
                arguments = listOf(navArgument("profileId") { type = NavType.StringType })
            ) { entry ->
                RemoteBrowseScreen(
                    profileId = entry.arguments?.getString("profileId").orEmpty(),
                    onBack = goBack
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onMenu = openDrawer,
                    onBack = goBack,
                    onOpenPath = { p -> navController.navigate(Routes.explorer(p)) },
                    onOpenSaf = { navController.navigate(Routes.SAF) }
                )
            }
            composable(Routes.SAF) { SafScreen(onMenu = openDrawer, onBack = goBack) }
        }
    }
}

private data class DrawerItem(val title: String, val icon: ImageVector, val route: String)

private val DRAWER_ITEMS = listOf(
    DrawerItem("Главная", Icons.Default.Home, Routes.HOME),
    DrawerItem("Проводник", Icons.Default.FolderOpen, Routes.explorer(Storages.primaryRoot)),
    DrawerItem("Терминал", Icons.Default.Terminal, Routes.TERMINAL),
    DrawerItem("HTTP-клиент", Icons.Default.Http, Routes.HTTP),
    DrawerItem("Доступ из сети", Icons.Default.Cloud, Routes.REMOTES),
    DrawerItem("SAF-хранилище", Icons.Default.Folder, Routes.SAF),
    DrawerItem("Корзина", Icons.Default.Delete, Routes.TRASH),
    DrawerItem("Настройки", Icons.Default.Settings, Routes.SETTINGS)
)

@Composable
private fun DrawerContent(navController: NavHostController, drawerState: androidx.compose.material3.DrawerState, scope: CoroutineScope) {
    ModalDrawerSheet(modifier = Modifier.fillMaxWidth(0.82f)) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Graphite)
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            Text("Файловый менеджер +", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text("Dev Edition • PuskSoft • версия 1.0.0", color = Color(0xFFBDBDBD), fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        DRAWER_ITEMS.forEach { item ->
            NavigationDrawerItem(
                label = { Text(item.title, fontSize = 15.sp) },
                icon = { Icon(item.icon, contentDescription = null) },
                selected = false,
                onClick = {
                    scope.launch { drawerState.close() }
                    if (item.route == Routes.HOME) {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.HOME) { inclusive = true }
                            launchSingleTop = true
                        }
                    } else {
                        navController.navigate(item.route) { launchSingleTop = true }
                    }
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }
    }
}
