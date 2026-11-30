package com.androtask.app.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.androtask.app.data.RestoreMode
import com.androtask.app.data.RestorePlan
import com.androtask.app.model.Resume
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: ResumeViewModel, onOpen: (String) -> Unit, onPreview: (String) -> Unit) {
    val resumes by vm.resumes.collectAsState()
    val scope = rememberCoroutineScope()
    var showNew by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Resume?>(null) }
    var menu by remember { mutableStateOf(false) }
    var showAiSettings by remember { mutableStateOf(false) }
    var pickAfterSettings by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<com.androtask.app.ai.AiException?>(null) }

    val importAiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = "Reading your resume with Gemini…"
            val r = vm.importWithAi(uri)
            busy = null
            r.onSuccess { onOpen(it) }.onFailure { aiError = it as? com.androtask.app.ai.AiException }
        }
    }
    val startImport = {
        if (vm.aiSettings.configured) importAiLauncher.launch(ImportMimeTypes)
        else { pickAfterSettings = true; showAiSettings = true }
    }

    val loaded by vm.loaded.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var restorePlan by remember { mutableStateOf<RestorePlan?>(null) }
    fun notify(message: String) {
        scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(message) }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val r = vm.exportBackup(uri)
            notify(r.fold({ "Backed up ${plural(it, "resume")}, photos included" }, { "Backup failed: ${it.message}" }))
        }
    }
    fun runRestore(plan: RestorePlan, mode: RestoreMode) {
        scope.launch {
            val r = vm.restore(plan, mode)
            notify(r.fold({ "Restored ${plural(it, "resume")}" }, { "Restore failed: ${it.message}" }))
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            vm.planRestore(uri)
                .onSuccess { plan ->
                    // Nothing on this phone would be touched: restore straight away.
                    if (plan.conflicts.isEmpty()) runRestore(plan, RestoreMode.KEEP_BOTH) else restorePlan = plan
                }
                .onFailure { notify("That file isn't a Resume Builder backup") }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Resume Builder") },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Import existing resume (AI)") }, onClick = {
                            menu = false; startImport()
                        })
                        DropdownMenuItem(text = { Text("AI settings") }, onClick = {
                            menu = false; showAiSettings = true
                        })
                        DropdownMenuItem(text = { Text("Back up all resumes") }, onClick = {
                            menu = false; exportLauncher.launch("resume-backup.json")
                        })
                        DropdownMenuItem(text = { Text("Restore from backup") }, onClick = {
                            menu = false; importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                        })
                        HorizontalDivider()
                        // Android's own backup (see res/xml/data_extraction_rules.xml) copies resumes and photos daily.
                        DropdownMenuItem(
                            text = {
                                Text("Resumes and photos are also backed up automatically to your Google account when " +
                                    "Android backup is on. Your Gemini key isn't.",
                                    style = MaterialTheme.typography.bodySmall)
                            },
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.width(280.dp),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNew = true },
                modifier = Modifier.testTag("new_resume"),
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("New resume") },
            )
        },
        bottomBar = { Box(Modifier.navigationBarsPadding()) { BannerAd() } },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (!loaded) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (resumes.isEmpty()) {
            EmptyState(Modifier.padding(padding), onImport = startImport)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(resumes, key = { it.id }) { r ->
                    ResumeCard(
                        r,
                        onClick = { onOpen(r.id) },
                        onPreview = { onPreview(r.id) },
                        onRename = { renaming = r },
                        onDuplicate = { vm.duplicate(r.id) },
                        onDelete = {
                            val removed = vm.delete(r.id) ?: return@ResumeCard
                            scope.launch {
                                snackbar.currentSnackbarData?.dismiss()
                                val res = snackbar.showSnackbar("Deleted \"${removed.title}\"", "Undo", duration = SnackbarDuration.Long)
                                if (res == SnackbarResult.ActionPerformed) vm.undoDelete(removed)
                            }
                        },
                    )
                }
            }
        }
    }

    if (showNew) TitleDialog("New resume", "", "Create", onDismiss = { showNew = false }) {
        showNew = false
        onOpen(vm.create(it))
    }
    renaming?.let { r ->
        TitleDialog("Rename", r.title, "Save", allowBlank = false, onDismiss = { renaming = null }) {
            vm.update(r.copy(title = it)); renaming = null
        }
    }
    if (showAiSettings) AiSettingsDialog(
        vm.aiSettings,
        onDismiss = { showAiSettings = false; pickAfterSettings = false },
        onSaved = { if (pickAfterSettings && vm.aiSettings.configured) importAiLauncher.launch(ImportMimeTypes) },
    )
    busy?.let { AiBusyDialog(it) }
    aiError?.let { e ->
        AiErrorDialog(e.message ?: "Unknown error", onDismiss = { aiError = null },
            onOpenSettings = if (e.kind in setOf(com.androtask.app.ai.AiException.Kind.NO_KEY,
                    com.androtask.app.ai.AiException.Kind.BAD_KEY, com.androtask.app.ai.AiException.Kind.BAD_MODEL)) ({ showAiSettings = true }) else null)
    }
    restorePlan?.let { plan ->
        val names = plan.conflicts.take(3).joinToString(", ") { "\"${it.title}\"" } +
            if (plan.conflicts.size > 3) " and ${plan.conflicts.size - 3} more" else ""
        val also = if (plan.newCount > 0) "\n\n${plural(plan.newCount, "other resume")} will be added either way." else ""
        AlertDialog(
            onDismissRequest = { restorePlan = null },
            title = { Text("Restore ${plural(plan.backup.resumes.size, "resume")}?") },
            text = {
                Text(
                    "$names already on this phone may have newer changes than the backup.\n\n" +
                        "Keep both: adds the backup versions as copies marked \"(restored)\".\n" +
                        "Replace: overwrites the versions on this phone.$also",
                )
            },
            confirmButton = {
                TextButton(onClick = { restorePlan = null; runRestore(plan, RestoreMode.KEEP_BOTH) }) { Text("Keep both") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { restorePlan = null }) { Text("Cancel") }
                    TextButton(
                        onClick = { restorePlan = null; runRestore(plan, RestoreMode.REPLACE) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Replace") }
                }
            },
        )
    }
}

@Composable
private fun EmptyState(modifier: Modifier, onImport: () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Description, null, Modifier.padding(8.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Build a professional resume in minutes", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            "Free PDF download. No watermark. Works offline.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        androidx.compose.material3.OutlinedButton(onClick = onImport) {
            Icon(androidx.compose.material.icons.Icons.Default.AutoAwesome, null)
            Spacer(Modifier.width(8.dp))
            Text("Import existing resume")
        }
        Text("PDF, Word, text or photo — filled in by Gemini AI",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun ResumeCard(
    r: Resume,
    onClick: () -> Unit,
    onPreview: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val score = r.completeness()
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = MaterialTheme.typography.titleMedium)
                    val sub = listOf(r.personal.fullName, r.personal.jobTitle).filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium)
                    val age = System.currentTimeMillis() - r.updatedAt
                    Text(
                        "Edited " + if (age < DateUtils.MINUTE_IN_MILLIS) "just now" else DateUtils.getRelativeTimeSpanString(r.updatedAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Preview & download") }, onClick = { menu = false; onPreview() })
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; onDuplicate() })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { score / 100f }, modifier = Modifier.fillMaxWidth())
            Text("$score% complete", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun TitleDialog(
    title: String,
    initial: String,
    confirm: String,
    allowBlank: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val valid = allowBlank || text.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it.take(60) },
                label = { Text("Name, e.g. \"Marketing – 2026\"") },
                singleLine = true,
                isError = !valid,
                supportingText = {
                    when {
                        !valid -> Text("Enter a name")
                        text.isBlank() -> Text("Leave empty to use \"My Resume\"")
                    }
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(text.trim()) }),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }, enabled = valid) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** "1 resume", "3 resumes". */
fun plural(n: Int, noun: String) = if (n == 1) "1 $noun" else "$n ${noun}s"