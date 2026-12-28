package me.weishu.kernelsu.ui.screen.tycoontools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.weishu.kernelsu.R
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.ui.navigation3.Route
import me.weishu.kernelsu.ui.screen.flash.FlashIt

@Composable
fun TycoOnToolsScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var diag by remember { mutableStateOf<SoftRebootDiagnostics?>(null) }
    var busy by remember { mutableStateOf(false) }
    var logOutput by remember { mutableStateOf<String?>(null) }
    var showCleanerConfirm by remember { mutableStateOf(false) }
    var showSoftRebootConfirm by remember { mutableStateOf(false) }
    var showFullRebootConfirm by remember { mutableStateOf(false) }

    fun refreshDiag() {
        scope.launch {
            diag = SoftRebootHelper.collectDiagnostics()
        }
    }

    LaunchedEffect(Unit) {
        refreshDiag()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tycoon_cleaner)) },
                navigationIcon = {
                    IconButton(onClick = { navigator.pop() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { refreshDiag() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.tycoon_refresh))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card 1: Soft-Reboot Diagnostics
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = null)
                        Text(
                            stringResource(R.string.tycoon_soft_reboot_diag),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    val d = diag
                    if (d == null) {
                        CircularProgressIndicator()
                    } else {
                        DiagLine("ksud available", d.ksudAvailable.toString())
                        DiagLine("sys.boot_completed", d.bootCompleted)
                        DiagLine("init.svc.zygote", d.zygoteState)
                        DiagLine("zygote PID", d.zygotePid)
                        DiagLine("system_server PID", d.systemServerPid)
                        DiagLine("kernel uptime", d.kernelUptime)
                        DiagLine("sys.boot.reason", d.bootReason)
                        DiagLine("ro.boot.bootreason", d.roBootReason)
                        DiagLine("ro.boottime.zygote", d.zygoteBootTime)
                        DiagLine("ro.boottime.system", d.systemBootTime)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { showSoftRebootConfirm = true },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.tycoon_soft_reboot_run))
                        }
                        OutlinedButton(
                            onClick = { showFullRebootConfirm = true },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.tycoon_full_reboot_run))
                        }
                    }
                }
            }

            // Card 2: TycoOn Cleaner (bundled module + safe explicit runner)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.CleaningServices, contentDescription = null)
                        Text(
                            "TycoOn Cleaner v8.0",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        "Bundled inside assets/tycoon_cleaner.zip. Install it as a KernelSU module or run the cleanup script manually with explicit confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                scope.launch {
                                    busy = true
                                    SoftRebootHelper.extractBundledCleanerZip(context)
                                        .onSuccess { uri ->
                                            navigator.push(Route.Flash(FlashIt.FlashModules(listOf(uri))))
                                        }
                                        .onFailure { err ->
                                            snackbar.showSnackbar("Failed to extract module: ${err.message}")
                                        }
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.tycoon_cleaner_install))
                        }
                        OutlinedButton(
                            onClick = { showCleanerConfirm = true },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.tycoon_cleaner_run))
                        }
                    }
                }
            }

            // Card 3: NP Manager launcher
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        Text(
                            stringResource(R.string.tycoon_np_manager),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        stringResource(R.string.tycoon_np_manager_summary),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(
                        onClick = {
                            if (!SoftRebootHelper.launchNpManager(context)) {
                                scope.launch {
                                    snackbar.showSnackbar(context.getString(R.string.tycoon_np_not_installed))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Open NP Manager")
                    }
                }
            }

            logOutput?.let { out ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Output Log", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = out,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }

    if (showCleanerConfirm) {
        AlertDialog(
            onDismissRequest = { showCleanerConfirm = false },
            title = { Text(stringResource(R.string.tycoon_cleaner_confirm_title)) },
            text = { Text(stringResource(R.string.tycoon_cleaner_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showCleanerConfirm = false
                    scope.launch {
                        busy = true
                        val res = SoftRebootHelper.runCleanerScript()
                        logOutput = res.log
                        snackbar.showSnackbar(if (res.success) "Cleanup finished" else "Cleanup finished with errors")
                        refreshDiag()
                        busy = false
                    }
                }) { Text(stringResource(R.string.fm_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showCleanerConfirm = false }) { Text(stringResource(R.string.fm_cancel)) }
            }
        )
    }

    if (showSoftRebootConfirm) {
        AlertDialog(
            onDismissRequest = { showSoftRebootConfirm = false },
            title = { Text(stringResource(R.string.tycoon_soft_reboot_run)) },
            text = { Text("Restart userspace via ksud soft-reboot? Unsaved app state will be closed.") },
            confirmButton = {
                TextButton(onClick = {
                    showSoftRebootConfirm = false
                    scope.launch {
                        busy = true
                        val res = SoftRebootHelper.triggerSoftReboot()
                        logOutput = res.log
                        if (!res.success) snackbar.showSnackbar("Soft reboot failed")
                        busy = false
                    }
                }) { Text(stringResource(R.string.fm_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showSoftRebootConfirm = false }) { Text(stringResource(R.string.fm_cancel)) }
            }
        )
    }

    if (showFullRebootConfirm) {
        AlertDialog(
            onDismissRequest = { showFullRebootConfirm = false },
            title = { Text(stringResource(R.string.tycoon_full_reboot_run)) },
            text = { Text("Perform a full device reboot for a clean kernel and userspace restart?") },
            confirmButton = {
                TextButton(onClick = {
                    showFullRebootConfirm = false
                    SoftRebootHelper.triggerFullReboot()
                }) { Text(stringResource(R.string.fm_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showFullRebootConfirm = false }) { Text(stringResource(R.string.fm_cancel)) }
            }
        )
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}
