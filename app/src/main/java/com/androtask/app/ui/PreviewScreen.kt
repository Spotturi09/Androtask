package com.androtask.app.ui

import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.androtask.app.model.problems
import com.androtask.app.model.FontChoice
import com.androtask.app.model.TemplateId
import com.androtask.app.pdf.PdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Accent colours that keep white text readable (used by the header band and sidebar). */
val AccentPalette = listOf(
    0xFF1F5FA8, 0xFF0F766E, 0xFF2E6B4F, 0xFF7C3AED, 0xFFB42318, 0xFFC2410C, 0xFF334155, 0xFF111827,
)

/** Spoken names for [AccentPalette], for screen readers. */
val AccentNames = listOf("Blue", "Teal", "Green", "Purple", "Red", "Orange", "Slate", "Black")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewScreen(
    vm: ResumeViewModel,
    id: String,
    onBack: () -> Unit,
    /** Shown beside the editor on wide screens: no back button. */
    embedded: Boolean = false,
) {
    val all by vm.resumes.collectAsState()
    val resume = all.firstOrNull { it.id == id } ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdf by remember { mutableStateOf<File?>(null) }
    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    val snackbar = remember { SnackbarHostState() }
    /** The export action waiting for the user to confirm past the "fix these first" warning. */
    var pendingExport by remember { mutableStateOf<(() -> Unit)?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val f = pdf
        if (uri != null && f != null) scope.launch {
            val r = vm.copyTo(f, uri)
            snackbar.currentSnackbarData?.dismiss()
            if (r.isFailure) { snackbar.showSnackbar("Couldn't save the PDF"); return@launch }
            val res = snackbar.showSnackbar("PDF saved as ${f.name}", actionLabel = "Open", duration = SnackbarDuration.Long)
            if (res == SnackbarResult.ActionPerformed) {
                val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    context.startActivity(view)
                } catch (e: android.content.ActivityNotFoundException) {
                    snackbar.showSnackbar("No app on this phone can open PDFs")
                }
            }
        }
    }
    val share = {
        pdf?.let { f ->
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share resume"))
        }
        Unit
    }
    val download = { pdf?.let { saveLauncher.launch(it.name) }; Unit }
    /** Warns once about placeholders, bad contact details or dates before the PDF leaves the app. */
    val checked: (() -> Unit) -> Unit = { action ->
        if (resume.problems().isEmpty() && resume.personal.fullName.isNotBlank()) action() else pendingExport = action
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Preview") },
                navigationIcon = {
                    if (!embedded) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = { checked(share) },
                        enabled = pdf != null && !busy,
                        modifier = Modifier.weight(1f),
                    ) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Share") }
                    Button(
                        onClick = { checked(download) },
                        enabled = pdf != null && !busy,
                        modifier = Modifier.weight(1f),
                    ) { Icon(Icons.Default.Download, null); Spacer(Modifier.width(6.dp)); Text("Download PDF") }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Style controls. Each row starts scrolled so the current choice is visible.
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                val templateRow = rememberLazyListState(initialFirstVisibleItemIndex = resume.style.template.ordinal)
                LazyRow(state = templateRow, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TemplateId.entries) { t ->
                        FilterChip(
                            selected = resume.style.template == t,
                            onClick = { vm.update(resume.copy(style = resume.style.copy(template = t))) },
                            label = { Text(if (t.atsFriendly) "${t.label} · ATS" else t.label) },
                        )
                    }
                }
                val accentIndex = AccentPalette.indexOf(resume.style.accent).coerceAtLeast(0)
                val colourRow = rememberLazyListState(initialFirstVisibleItemIndex = (accentIndex - 3).coerceAtLeast(0))
                LazyRow(
                    state = colourRow,
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(AccentPalette) { i, c ->
                        val selected = resume.style.accent == c
                        val name = AccentNames.getOrElse(i) { "Colour ${i + 1}" }
                        Box(
                            Modifier.size(36.dp)
                                // A thin outline keeps dark swatches visible on a dark background.
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .padding(2.dp)
                                .clip(CircleShape).background(Color(c))
                                .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .selectable(selected = selected, role = Role.RadioButton) {
                                    vm.update(resume.copy(style = resume.style.copy(accent = c)))
                                }
                                .semantics { contentDescription = "$name accent colour" },
                            contentAlignment = Alignment.Center,
                        ) { if (selected) Icon(Icons.Default.Check, null, tint = Color.White) }
                    }
                }
                Row(
                    Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Font", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FontChoice.entries.forEach { f ->
                        FilterChip(
                            selected = resume.style.font == f,
                            onClick = { vm.update(resume.copy(style = resume.style.copy(font = f))) },
                            label = { Text(f.label) },
                        )
                    }
                }
            }

            BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
                val widthPx = with(LocalDensity.current) { (maxWidth - 32.dp).roundToPx() }.coerceAtLeast(300)
                LaunchedEffect(resume.style, resume.updatedAt, widthPx) {
                    busy = true
                    delay(150) // let rapid taps settle
                    vm.flush(id)
                    val file = vm.buildPdf(resume)
                    pages = withContext(Dispatchers.IO) { PdfExporter.renderPages(file, widthPx) }
                    pdf = file
                    busy = false
                }
                val pageList = rememberLazyListState()
                val zoom = rememberZoomState()
                LazyColumn(
                    state = pageList,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize().pinchToZoom(zoom, pageList),
                ) {
                    itemsIndexed(pages) { i, bmp ->
                        Image(
                            bmp.asImageBitmap(),
                            contentDescription = "Page ${i + 1} of ${pages.size}",
                            modifier = Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height).shadow(4.dp),
                        )
                    }
                }
                if (busy && pages.isEmpty()) CircularProgressIndicator(Modifier.align(Alignment.Center))
                if (pages.size > 1) {
                    val current by remember { derivedStateOf { mostVisiblePage(pageList) } }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                    ) {
                        Text("Page ${current + 1} of ${pages.size}", color = MaterialTheme.colorScheme.inverseOnSurface,
                            style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                    }
                }
                if (zoom.scale > 1.01f) {
                    TextButton(onClick = { zoom.reset() }, modifier = Modifier.align(Alignment.TopEnd)) { Text("Reset zoom") }
                }
            }
        }
    }

    // In the side-by-side layout the editor is already on screen, so "Edit resume" just closes the warning.
    pendingExport?.let { action ->
        val issues = buildList {
            if (resume.personal.fullName.isBlank()) add("Add your name: the PDF says \"Your Name\"")
            addAll(resume.problems())
        }
        AlertDialog(
            onDismissRequest = { pendingExport = null },
            title = { Text("Fix before sending?") },
            text = { Text(issues.joinToString("\n") { "• $it" }) },
            confirmButton = { TextButton(onClick = { pendingExport = null; onBack() }) { Text("Edit resume") } },
            dismissButton = { TextButton(onClick = { pendingExport = null; action() }) { Text("Continue anyway") } },
        )
    }
}
