package com.androtask.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.androtask.app.ai.AiSettings
import com.androtask.app.ai.CareerLevel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import com.androtask.app.ai.GeminiClient
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.Role
import com.androtask.app.ai.AiMode
import com.androtask.app.billing.CreditStore

/** File types the importer accepts. */
val ImportMimeTypes = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "text/plain",
    "image/*",
)

/**
 * Two ways to use AI: the user's own free Gemini key, or "AI Pro" credits bought in the app
 * (Gemini runs through the app's Firebase project, so no key is needed).
 */
@Composable
fun AiSettingsDialog(settings: AiSettings, store: CreditStore, onDismiss: () -> Unit, onSaved: () -> Unit = {}) {
    var mode by remember { mutableStateOf(settings.mode) }
    var key by remember { mutableStateOf(settings.apiKey) }
    var model by remember { mutableStateOf(settings.model) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val proAvailable = remember { settings.proAvailable }
    LaunchedEffect(mode) { if (mode == AiMode.PRO && proAvailable) store.connect() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AutoAwesome, null) },
        title = { Text("AI settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose how to use the AI features:", style = MaterialTheme.typography.bodyMedium)

                ModeOption(
                    selected = mode == AiMode.OWN_KEY,
                    title = "Use my own Gemini key",
                    subtitle = "Free. Get a key from Google AI Studio in a minute.",
                    onClick = { mode = AiMode.OWN_KEY },
                )
                if (mode == AiMode.OWN_KEY) Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
                    }) { Text("Open Google AI Studio") }
                    OutlinedTextField(
                        key, { key = it }, label = { Text("Gemini API key") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        model, { model = it }, label = { Text("Model") }, singleLine = true,
                        supportingText = { Text("Default: ${GeminiClient.DEFAULT_MODEL}") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            enabled = !testing && key.isNotBlank(),
                            onClick = {
                                testing = true; testResult = null
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) {
                                        runCatching { GeminiClient(key, model.ifBlank { GeminiClient.DEFAULT_MODEL }).checkConnection() }
                                    }
                                    testing = false
                                    testResult = r.fold({ true to "Connected. Gemini is ready." }, { false to (it.message ?: it.toString()) })
                                }
                            },
                        ) { Text("Test connection") }
                        if (testing) {
                            Spacer(Modifier.width(12.dp)); CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                    testResult?.let { (ok, msg) ->
                        Text(msg, style = MaterialTheme.typography.bodySmall,
                            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                }

                ModeOption(
                    selected = mode == AiMode.PRO,
                    title = "AI Pro: no key needed",
                    subtitle = "Buy a credit pack. Each AI action uses 1 credit; failed ones are free.",
                    onClick = { mode = AiMode.PRO },
                )
                if (mode == AiMode.PRO) Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!proAvailable) {
                        Text("AI Pro isn't available in this version of the app yet. Use your own key for now.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    } else {
                        CreditShop(settings, store)
                    }
                }

                Text("When you use AI, the resume text (or file) is sent to Google's Gemini API. Your photo is never sent.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                settings.mode = mode
                settings.apiKey = key
                settings.model = model.ifBlank { GeminiClient.DEFAULT_MODEL }
                onSaved(); onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ModeOption(selected: Boolean, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Credit balance plus one button per credit pack, with prices from Google Play. */
@Composable
private fun CreditShop(settings: AiSettings, store: CreditStore) {
    val balance by settings.credits.flow.collectAsState()
    val state by store.state.collectAsState()
    val message by store.message.collectAsState()
    val activity = LocalContext.current.findActivity()
    Text("Your credits: $balance", style = MaterialTheme.typography.titleMedium)
    when (val s = state) {
        CreditStore.State.Connecting -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp)); Text("Loading prices…", style = MaterialTheme.typography.bodySmall)
        }
        is CreditStore.State.Unavailable -> Text(s.reason, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
        is CreditStore.State.Ready -> s.offers.forEach { offer ->
            OutlinedButton(
                onClick = { store.clearMessage(); activity?.let { store.buy(it, offer) } },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Buy ${offer.pack.credits} credits · ${offer.price}") }
        }
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AiBusyDialog(message: String) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        confirmButton = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(message, style = MaterialTheme.typography.bodyLarge)
                    Text("Usually 5–30 seconds", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    )
}

@Composable
fun AiErrorDialog(message: String, onDismiss: () -> Unit, onOpenSettings: (() -> Unit)?) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI couldn't finish") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        dismissButton = onOpenSettings?.let { open -> { TextButton(onClick = { onDismiss(); open() }) { Text("AI settings") } } },
    )
}

@Composable
fun CareerLevelDialog(onDismiss: () -> Unit, onPick: (CareerLevel) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AutoAwesome, null) },
        title = { Text("Reformat for career level") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Gemini re-pitches your wording for the level, and the layout, section order and colours change to suit. " +
                    "Saved as a new copy.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                CareerLevel.entries.forEach { level ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onPick(level) }.padding(vertical = 10.dp),
                    ) {
                        Text(level.label, style = MaterialTheme.typography.titleSmall)
                        Text(level.description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Paste a job description or a link to the posting; [initial] pre-fills shared text. */
@Composable
fun JobTailorDialog(initial: String = "", onDismiss: () -> Unit, onStart: (String) -> Unit) {
    var job by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AutoAwesome, null) },
        title = { Text("Tailor to a job") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paste the job description or a link to the posting. Gemini makes light changes: summary, the order " +
                    "of your bullets and skills, and matching keywords. Your facts stay the same. Saved as a new copy.",
                    style = MaterialTheme.typography.bodyMedium)
                Text("Tip: in LinkedIn, Indeed or Chrome, tap Share → Resume Builder.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    job, { job = it }, label = { Text("Job description or link") }, minLines = 4,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                )
            }
        },
        confirmButton = { TextButton(enabled = job.isNotBlank(), onClick = { onStart(job) }) { Text("Tailor") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ChangesDialog(changes: List<String>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AutoAwesome, null) },
        title = { Text("New copy created") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Your original resume wasn't changed.", style = MaterialTheme.typography.bodyMedium)
                if (changes.isNotEmpty()) {
                    Text("What Gemini changed:", style = MaterialTheme.typography.titleSmall)
                    changes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                }
                Text("Please review it, and fill in any [placeholders].", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Review") } },
    )
}
