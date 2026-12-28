package me.weishu.kernelsu.ui.screen.filemanager

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.weishu.kernelsu.R
import me.weishu.kernelsu.ui.navigation3.LocalNavigator

private data class ClipboardItem(
    val entry: FileEntry,
    val isCut: Boolean,
)

private sealed interface FmDialog {
    data object None : FmDialog
    data object NewFile : FmDialog
    data object NewFolder : FmDialog
    data class Rename(val entry: FileEntry) : FmDialog
    data class Delete(val entry: FileEntry) : FmDialog
    data class Chmod(val entry: FileEntry) : FmDialog
    data class Overwrite(val clip: ClipboardItem, val dstPath: String) : FmDialog
    data class Edit(val entry: FileEntry, val text: String) : FmDialog
    data class Output(val title: String, val text: String) : FmDialog
}

private val QuickPaths = listOf(
    "/" to "/",
    "/data/adb" to "/data/adb",
    "modules" to "/data/adb/modules",
    "/sdcard" to "/sdcard",
    "/system" to "/system",
)

@Composable
fun FileManagerScreen() {
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var currentPath by remember { mutableStateOf("/data/adb") }
    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var clipboard by remember { mutableStateOf<ClipboardItem?>(null) }
    var dialog by remember { mutableStateOf<FmDialog>(FmDialog.None) }
    var showCreateMenu by remember { mutableStateOf(false) }

    fun reload(path: String = currentPath) {
        scope.launch {
            loading = true
            errorMessage = null
            val res = FileManagerOps.listDirectory(path)
            res.onSuccess {
                currentPath = path
                entries = it
            }.onFailure {
                errorMessage = it.message ?: "Failed to list $path"
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        reload("/data/adb")
    }

    fun paste(clip: ClipboardItem, overwriteConfirmed: Boolean = false) {
        scope.launch {
            val dst = FileManagerOps.childOf(currentPath, clip.entry.name)
            if (dst == clip.entry.fullPath) {
                snackbar.showSnackbar("Source and destination are the same")
                return@launch
            }
            if (!overwriteConfirmed && FileManagerOps.exists(dst)) {
                dialog = FmDialog.Overwrite(clip, dst)
                return@launch
            }
            val result = if (clip.isCut) {
                FileManagerOps.move(clip.entry.fullPath, dst, overwriteConfirmed)
            } else {
                FileManagerOps.copy(clip.entry.fullPath, dst, overwriteConfirmed)
            }
            if (result.success && clip.isCut) clipboard = null
            snackbar.showSnackbar(if (result.success) "Done" else result.output)
            reload()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.tycoon_file_manager),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = currentPath,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { navigator.pop() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (currentPath != "/") {
                        IconButton(onClick = { reload(FileManagerOps.parentOf(currentPath)) }) {
                            Icon(Icons.Filled.Folder, contentDescription = "Parent folder")
                        }
                    }
                    clipboard?.let { clip ->
                        IconButton(onClick = { paste(clip) }) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = stringResource(R.string.fm_paste))
                        }
                    }
                    IconButton(onClick = { reload() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.tycoon_refresh))
                    }
                }
            )
        },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { showCreateMenu = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "Create")
                }
                DropdownMenu(
                    expanded = showCreateMenu,
                    onDismissRequest = { showCreateMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.fm_new_file)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null) },
                        onClick = {
                            showCreateMenu = false
                            dialog = FmDialog.NewFile
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.fm_new_folder)) },
                        leadingIcon = { Icon(Icons.Filled.CreateNewFolder, null) },
                        onClick = {
                            showCreateMenu = false
                            dialog = FmDialog.NewFolder
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickPaths.forEach { (label, path) ->
                    FilterChip(
                        selected = currentPath == path,
                        onClick = { reload(path) },
                        label = { Text(label) }
                    )
                }
            }
            clipboard?.let { clip ->
                Text(
                    text = "${if (clip.isCut) "Move" else "Copy"}: ${clip.entry.name} (tap Paste icon)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            HorizontalDivider()

            when {
                loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                errorMessage != null -> {
                    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(errorMessage ?: "", color = MaterialTheme.colorScheme.error)
                    }
                }
                entries.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.fm_empty))
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(entries, key = { it.fullPath }) { entry ->
                            FileEntryRow(
                                entry = entry,
                                onOpen = {
                                    if (entry.isDirectory) {
                                        reload(entry.fullPath)
                                    } else {
                                        scope.launch {
                                            val r = FileManagerOps.readText(entry.fullPath)
                                            if (r.success) {
                                                dialog = FmDialog.Edit(entry, r.output)
                                            } else {
                                                snackbar.showSnackbar(r.output)
                                            }
                                        }
                                    }
                                },
                                onCopy = { clipboard = ClipboardItem(entry, isCut = false) },
                                onCut = { clipboard = ClipboardItem(entry, isCut = true) },
                                onRename = { dialog = FmDialog.Rename(entry) },
                                onChmod = { dialog = FmDialog.Chmod(entry) },
                                onDelete = { dialog = FmDialog.Delete(entry) },
                                onEdit = {
                                    scope.launch {
                                        val r = FileManagerOps.readText(entry.fullPath)
                                        if (r.success) dialog = FmDialog.Edit(entry, r.output)
                                        else snackbar.showSnackbar(r.output)
                                    }
                                },
                                onExecute = {
                                    scope.launch {
                                        val r = FileManagerOps.execute(entry)
                                        dialog = FmDialog.Output(entry.name, r.output)
                                    }
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        FmDialog.None -> Unit
        FmDialog.NewFile -> InputDialog(
            title = stringResource(R.string.fm_new_file),
            initial = "",
            onDismiss = { dialog = FmDialog.None },
            onConfirm = { name ->
                dialog = FmDialog.None
                if (name.isNotBlank()) scope.launch {
                    val r = FileManagerOps.createFile(FileManagerOps.childOf(currentPath, name.trim()))
                    snackbar.showSnackbar(if (r.success) "Created" else r.output)
                    reload()
                }
            }
        )
        FmDialog.NewFolder -> InputDialog(
            title = stringResource(R.string.fm_new_folder),
            initial = "",
            onDismiss = { dialog = FmDialog.None },
            onConfirm = { name ->
                dialog = FmDialog.None
                if (name.isNotBlank()) scope.launch {
                    val r = FileManagerOps.createFolder(FileManagerOps.childOf(currentPath, name.trim()))
                    snackbar.showSnackbar(if (r.success) "Created" else r.output)
                    reload()
                }
            }
        )
        is FmDialog.Rename -> InputDialog(
            title = stringResource(R.string.fm_rename),
            initial = d.entry.name,
            onDismiss = { dialog = FmDialog.None },
            onConfirm = { newName ->
                dialog = FmDialog.None
                if (newName.isNotBlank()) scope.launch {
                    val dst = FileManagerOps.childOf(currentPath, newName.trim())
                    val r = FileManagerOps.rename(d.entry.fullPath, dst)
                    snackbar.showSnackbar(if (r.success) "Renamed" else r.output)
                    reload()
                }
            }
        )
        is FmDialog.Chmod -> InputDialog(
            title = "${stringResource(R.string.fm_chmod)} (${d.entry.name})",
            initial = if (d.entry.isDirectory) "0755" else "0644",
            onDismiss = { dialog = FmDialog.None },
            onConfirm = { mode ->
                dialog = FmDialog.None
                scope.launch {
                    val r = FileManagerOps.chmod(d.entry.fullPath, mode)
                    snackbar.showSnackbar(if (r.success) "Updated" else r.output)
                    reload()
                }
            }
        )
        is FmDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = FmDialog.None },
            title = { Text(stringResource(R.string.fm_delete)) },
            text = { Text("Delete \"${d.entry.name}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    dialog = FmDialog.None
                    scope.launch {
                        val r = FileManagerOps.delete(d.entry.fullPath)
                        snackbar.showSnackbar(if (r.success) "Deleted" else r.output)
                        reload()
                    }
                }) { Text(stringResource(R.string.fm_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = FmDialog.None }) { Text(stringResource(R.string.fm_cancel)) }
            }
        )
        is FmDialog.Overwrite -> AlertDialog(
            onDismissRequest = { dialog = FmDialog.None },
            title = { Text(stringResource(R.string.fm_overwrite_title)) },
            text = { Text(stringResource(R.string.fm_overwrite_body, d.clip.entry.name)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = FmDialog.None
                    paste(d.clip, overwriteConfirmed = true)
                }) { Text(stringResource(R.string.fm_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = FmDialog.None }) { Text(stringResource(R.string.fm_cancel)) }
            }
        )
        is FmDialog.Edit -> {
            var text by remember(d.entry.fullPath) { mutableStateOf(d.text) }
            AlertDialog(
                onDismissRequest = { dialog = FmDialog.None },
                title = { Text(d.entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        dialog = FmDialog.None
                        scope.launch {
                            val r = FileManagerOps.writeText(d.entry.fullPath, text)
                            snackbar.showSnackbar(if (r.success) "Saved" else r.output)
                            reload()
                        }
                    }) { Text(stringResource(R.string.fm_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { dialog = FmDialog.None }) { Text(stringResource(R.string.fm_cancel)) }
                }
            )
        }
        is FmDialog.Output -> AlertDialog(
            onDismissRequest = { dialog = FmDialog.None },
            title = { Text(d.title) },
            text = {
                Column(modifier = Modifier.height(260.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        text = d.text,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { dialog = FmDialog.None }) { Text("OK") }
            }
        )
    }
}

@Composable
private fun FileEntryRow(
    entry: FileEntry,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onRename: () -> Unit,
    onChmod: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onExecute: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val icon = when {
        entry.isDirectory -> Icons.Filled.Folder
        entry.isSymlink -> Icons.Filled.Link
        entry.isExecutable || entry.name.endsWith(".sh", ignoreCase = true) -> Icons.Filled.Terminal
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
    val meta = buildString {
        append(entry.permissions)
        append("  ")
        append("${entry.owner}:${entry.group}")
        if (!entry.isDirectory) {
            append("  ")
            append(FileManagerOps.formatSize(entry.sizeBytes))
        }
    }

    ListItem(
        modifier = Modifier.clickable(onClick = onOpen),
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        headlineContent = {
            Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                meta,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Actions")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (!entry.isDirectory) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.fm_edit)) },
                            onClick = { menuExpanded = false; onEdit() }
                        )
                    }
                    if (!entry.isDirectory && (entry.isExecutable || entry.name.endsWith(".sh", ignoreCase = true))) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.fm_execute)) },
                            onClick = { menuExpanded = false; onExecute() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.fm_copy)) },
                        onClick = { menuExpanded = false; onCopy() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.fm_cut)) },
                        onClick = { menuExpanded = false; onCut() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.fm_rename)) },
                        onClick = { menuExpanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.fm_chmod)) },
                        onClick = { menuExpanded = false; onChmod() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.fm_delete), color = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    )
}

@Composable
private fun InputDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }) { Text(stringResource(R.string.fm_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.fm_cancel)) }
        }
    )
}
