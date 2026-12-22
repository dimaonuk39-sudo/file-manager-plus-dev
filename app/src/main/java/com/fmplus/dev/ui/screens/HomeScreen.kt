package com.fmplus.dev.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fmplus.dev.R
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.model.FileCategory
import com.fmplus.dev.data.model.StorageInfo
import com.fmplus.dev.ui.components.FmTopBar
import com.fmplus.dev.ui.theme.Background
import com.fmplus.dev.ui.theme.TextPrimary
import com.fmplus.dev.ui.theme.TileSubtitle

/** Действие плитки главного экрана. */
sealed interface TileAction {
    data class Browse(val path: String, val category: FileCategory? = null) : TileAction
    data object Remotes : TileAction
    data object Trash : TileAction
    data object Settings : TileAction
    data object Terminal : TileAction
    data object HttpClient : TileAction
    data object Saf : TileAction
}

data class HomeTile(
    val id: String,
    val title: String,
    @DrawableRes val icon: Int,
    val subtitle: String? = null,
    val action: TileAction
)

@Composable
fun HomeScreen(
    onMenu: () -> Unit,
    onSettings: () -> Unit,
    onTileClick: (TileAction) -> Unit
) {
    val context = LocalContext.current
    // Данные о хранилищах читаются в фоне (StatFs / getExternalFilesDirs — дисковые операции),
    // чтобы главный экран открывался мгновенно.
    var primaryInfo by remember { mutableStateOf<StorageInfo?>(null) }
    var sdRoot by remember { mutableStateOf<String?>(null) }
    var sdInfo by remember { mutableStateOf<StorageInfo?>(null) }
    var sdChecked by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            primaryInfo = FileRepository.primaryStorageInfo()
            val root = FileRepository.sdCardRoot(context)
            sdRoot = root
            sdInfo = if (root != null) FileRepository.storageInfo(root) else null
        }
        sdChecked = true
    }

    val tiles = remember(primaryInfo, sdRoot, sdInfo, sdChecked) {
        buildHomeTiles(
            primaryPath = com.fmplus.dev.data.model.Storages.primaryRoot,
            primaryInfo = primaryInfo,
            sdPath = sdRoot,
            sdInfo = sdInfo,
            sdChecked = sdChecked,
            downloadsPath = com.fmplus.dev.data.model.Storages.primaryRoot + "/Download"
        )
    }

    Scaffold(
        containerColor = Background,
        topBar = {
            FmTopBar(
                title = "Файловый менеджер +",
                onMenu = onMenu,
                showCrown = true,
                onCrown = onSettings,
                menuItems = listOf(
                    "Настройки" to { onTileClick(TileAction.Settings) },
                    "Терминал" to { onTileClick(TileAction.Terminal) },
                    "HTTP-клиент" to { onTileClick(TileAction.HttpClient) },
                    "SAF-хранилище" to { onTileClick(TileAction.Saf) }
                )
            )
        }
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(tiles, key = { it.id }) { tile ->
                HomeTileView(tile = tile, onClick = { onTileClick(tile.action) })
            }
        }
    }
}

@Composable
private fun HomeTileView(tile: HomeTile, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp)
    ) {
        androidx.compose.foundation.Image(
            painter = painterResource(id = tile.icon),
            contentDescription = tile.title,
            modifier = Modifier.size(50.dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = tile.title,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            color = TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        if (!tile.subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = tile.subtitle,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = TileSubtitle,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun buildHomeTiles(
    primaryPath: String,
    primaryInfo: StorageInfo?,
    sdPath: String?,
    sdInfo: StorageInfo?,
    sdChecked: Boolean,
    downloadsPath: String
): List<HomeTile> = listOf(
    // Иконки плиток — из набора File Manager Plus (file_manager_plus_icons.zip)
    HomeTile("storage", "Основная память", R.drawable.icon_folder_full, primaryInfo?.formatPair() ?: "…", TileAction.Browse(primaryPath)),
    HomeTile("sdcard", "SD-карта", R.drawable.ic_folder_open, sdInfo?.formatPair() ?: if (sdChecked) "не найдена" else "…", TileAction.Browse(sdPath ?: primaryPath)),
    HomeTile("system", "Система", R.drawable.icon_folder_system, null, TileAction.Browse("/")),
    HomeTile("downloads", "Загрузки", R.drawable.icon_folder_download, null, TileAction.Browse(downloadsPath)),
    HomeTile("photos", "Фото", R.drawable.icon_file_image, null, TileAction.Browse(primaryPath, FileCategory.PHOTO)),
    HomeTile("audio", "Аудио", R.drawable.icon_file_music, null, TileAction.Browse(primaryPath, FileCategory.AUDIO)),
    HomeTile("video", "Видео", R.drawable.icon_file_video, null, TileAction.Browse(primaryPath, FileCategory.VIDEO)),
    HomeTile("docs", "Документы", R.drawable.icon_file_document, null, TileAction.Browse(primaryPath, FileCategory.DOCS)),
    HomeTile("apps", "Программы", R.drawable.icon_file_apk, null, TileAction.Browse(primaryPath, FileCategory.APPS)),
    HomeTile("recent", "Новые файлы", R.drawable.ic_ab_file, null, TileAction.Browse(primaryPath, FileCategory.RECENT)),
    HomeTile("cloud", "Облако", R.drawable.icon_folder_webdav, null, TileAction.Remotes),
    HomeTile("traces", "Удалённые следы", R.drawable.icon_file_archive, null, TileAction.Trash),
    HomeTile("network", "Доступ из сети", R.drawable.icon_folder_lan, null, TileAction.Remotes),
    HomeTile("trash", "Корзина", R.drawable.ic_tile_trash, null, TileAction.Trash)
)
