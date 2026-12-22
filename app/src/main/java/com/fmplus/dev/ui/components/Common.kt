package com.fmplus.dev.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fmplus.dev.R
import com.fmplus.dev.data.model.FileKind
import com.fmplus.dev.ui.theme.Graphite

/** Тёмно-графитовый TopAppBar в стиле референса. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FmTopBar(
    title: String,
    onMenu: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    showCrown: Boolean = false,
    onCrown: () -> Unit = {},
    subtitle: String? = null,
    menuItems: List<Pair<String, () -> Unit>> = emptyList(),
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    text = title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        color = Color(0xFFBDBDBD),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            when {
                onMenu != null -> IconButton(onClick = onMenu) {
                    Icon(Icons.Default.Menu, contentDescription = "Меню", tint = Color.White)
                }
                onBack != null -> IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Назад", tint = Color.White)
                }
            }
        },
        actions = {
            actions()
            if (showCrown) {
                IconButton(onClick = onCrown) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_crown),
                        contentDescription = "Dev Edition",
                        tint = Color.Unspecified
                    )
                }
            }
            if (menuItems.isNotEmpty()) {
                var expanded by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { expanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Ещё", tint = Color.White)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        menuItems.forEach { (label, action) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    expanded = false
                                    action()
                                }
                            )
                        }
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Graphite,
            titleContentColor = Color.White,
            navigationIconContentColor = Color.White,
            actionIconContentColor = Color.White
        )
    )
}

/**
 * Иконка из набора File Manager Plus (file_manager_plus_icons.zip):
 * PNG из drawable-xhdpi-v4 + векторные иконки, восстановленные из бинарного XML.
 */
@androidx.annotation.DrawableRes
fun fileIconRes(name: String, isDirectory: Boolean, kind: FileKind): Int {
    if (isDirectory) {
        return when (name.lowercase()) {
            "download", "downloads", "загрузки" -> R.drawable.icon_folder_download
            "dcim", "camera", "камера" -> R.drawable.icon_folder_camera
            "system", "vendor", "etc", "proc", "data" -> R.drawable.icon_folder_system
            else -> R.drawable.icon_folder_full
        }
    }
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        // Изображения
        "jpg", "jpeg", "png", "webp", "bmp", "gif", "tiff", "tif", "ico" -> R.drawable.icon_file_image
        "heic", "heif", "raw", "dng", "svg", "psd", "ai" -> R.drawable.icon_file_image_extra
        // Аудио
        "mp3", "wav", "ogg", "aac", "m4a", "wma", "mid", "midi", "amr" -> R.drawable.icon_file_music
        "flac", "opus", "ape", "alac", "dsf" -> R.drawable.icon_file_music_extra
        // Видео
        "mp4", "mkv", "avi", "mov", "3gp", "webm", "flv", "ts", "m4v", "wmv", "mpg", "mpeg", "rmvb" -> R.drawable.icon_file_video
        // Документы
        "pdf", "djvu" -> R.drawable.ic_v_pdf
        "doc", "docx", "odt", "rtf", "wps" -> R.drawable.icon_file_word
        "xls", "xlsx", "ods", "csv", "numbers" -> R.drawable.icon_file_excel
        "ppt", "pptx", "odp", "key" -> R.drawable.icon_file_powerpoint
        "fb2", "epub", "mobi", "azw", "azw3", "cbr", "cbz", "txt.eb" -> R.drawable.icon_file_ebook
        "gdoc" -> R.drawable.icon_file_gdoc
        "gsheet" -> R.drawable.icon_file_gsheet
        "gslides" -> R.drawable.icon_file_gslides
        "gdraw" -> R.drawable.icon_file_gdraw
        "gform" -> R.drawable.icon_file_gform
        // Архивы
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "jar", "apks", "apkm", "iso", "zst", "lz4" -> R.drawable.icon_file_archive
        // Программы
        "apk", "xapk", "apkx" -> R.drawable.icon_file_apk
        // Код и текст
        "json", "xml", "yaml", "yml", "html", "htm", "css", "js", "ts", "jsx", "tsx", "kt", "kts", "java",
        "py", "c", "cpp", "h", "hpp", "cs", "go", "rs", "php", "rb", "sql", "sh", "bash", "zsh", "bat",
        "cmd", "ps1", "gradle", "toml", "properties", "ini", "conf", "cfg", "env", "log", "srt", "nfo", "lst",
        "txt", "text", "md", "markdown" -> R.drawable.icon_file_plaintext
        // Ярлыки
        "lnk", "url", "desktop", "webloc" -> R.drawable.icon_file_link
        else -> if (kind == FileKind.OTHER) R.drawable.ic_ab_file else R.drawable.icon_file_document
    }
}

/** Иконка файла/папки из поставленного набора иконок File Manager Plus. */
@Composable
fun ItemIcon(kind: FileKind, name: String = "", isDirectory: Boolean = kind == FileKind.FOLDER, modifier: Modifier = Modifier, size: Int = 26) {
    androidx.compose.foundation.Image(
        painter = painterResource(id = fileIconRes(name, isDirectory, kind)),
        contentDescription = null,
        modifier = modifier.size(size.dp),
        contentScale = androidx.compose.ui.layout.ContentScale.Fit
    )
}

fun kindIcon(kind: FileKind): ImageVector = when (kind) {
    FileKind.FOLDER -> Icons.Filled.Folder
    FileKind.IMAGE -> Icons.Filled.Image
    FileKind.AUDIO -> Icons.Filled.AudioFile
    FileKind.VIDEO -> Icons.Filled.VideoFile
    FileKind.DOCUMENT -> Icons.Filled.Description
    FileKind.APK -> Icons.Filled.Android
    FileKind.ARCHIVE -> Icons.Filled.FolderZip
    FileKind.CODE -> Icons.Filled.Code
    FileKind.TEXT -> Icons.Filled.Article
    FileKind.OTHER -> Icons.Filled.InsertDriveFile
}

fun kindTint(kind: FileKind): Color = when (kind) {
    FileKind.FOLDER -> Color(0xFFFB8C00)
    FileKind.IMAGE -> Color(0xFF7E57C2)
    FileKind.AUDIO -> Color(0xFF26A69A)
    FileKind.VIDEO -> Color(0xFFE53935)
    FileKind.DOCUMENT -> Color(0xFF1E88E5)
    FileKind.APK -> Color(0xFF8BC34A)
    FileKind.ARCHIVE -> Color(0xFF8D6E63)
    FileKind.CODE -> Color(0xFF00897B)
    FileKind.TEXT -> Color(0xFF607D8B)
    FileKind.OTHER -> Color(0xFF78909C)
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String = "",
    hint: String = "",
    confirmLabel: String = "ОК",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (hint.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim()) },
                enabled = value.isNotBlank()
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "Удалить",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
fun EmptyState(title: String, subtitle: String = "", modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}


