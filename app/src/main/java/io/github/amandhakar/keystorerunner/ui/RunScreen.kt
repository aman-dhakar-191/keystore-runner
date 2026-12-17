package io.github.amandhakar.keystorerunner.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.glance.appwidget.updateAll
import io.github.amandhakar.keystorerunner.data.GitHub
import io.github.amandhakar.keystorerunner.data.Inputs
import io.github.amandhakar.keystorerunner.data.KeyForm
import io.github.amandhakar.keystorerunner.data.RunRecord
import io.github.amandhakar.keystorerunner.data.RunStore
import io.github.amandhakar.keystorerunner.data.RunWatcher
import io.github.amandhakar.keystorerunner.data.Settings
import io.github.amandhakar.keystorerunner.data.TokenStore
import io.github.amandhakar.keystorerunner.widget.KeystoreWidget
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunScreen(tokenVersion: Int, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val generatorRepo = Settings.generatorRepo(context)
    val workflow = Settings.workflow(context)
    val record by remember { RunStore.flow(context) }.collectAsState(initial = RunStore.load(context))

    var form by remember { mutableStateOf(Settings.lastForm(context)) }
    var aliasEdited by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var showSuggestions by remember { mutableStateOf(false) }
    var confirmOverwrite by remember { mutableStateOf(false) }
    var confirmRun by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val errors = Inputs.errors(form)

    LaunchedEffect(tokenVersion) {
        val token = TokenStore.load(context) ?: return@LaunchedEffect
        suggestions = runCatching { GitHub(token).repoSuggestions(generatorRepo.substringBefore('/')) }
            .getOrDefault(emptyList())
            .filter { it != generatorRepo }
    }
    // Keep the widget in step with what this screen shows, and pick up a run that is still going.
    LaunchedEffect(Unit) {
        KeystoreWidget().updateAll(context)
        if (record?.finished == false) RunWatcher.start(context)
    }

    fun start() {
        val token = TokenStore.load(context)
        if (token == null) { onOpenSettings(); return }
        sending = true
        problem = null
        scope.launch {
            try {
                val github = GitHub(token)
                val previous = github.latestRunId(generatorRepo, workflow)
                val ref = github.defaultBranch(generatorRepo)
                github.dispatch(generatorRepo, workflow, ref, Inputs.workflowInputs(form))
                Settings.rememberForm(context, form)
                RunStore.save(
                    context,
                    RunRecord(
                        repo = generatorRepo,
                        workflow = workflow,
                        alias = form.alias.trim(),
                        targetRepo = form.targetRepo.trim(),
                        startedAt = System.currentTimeMillis(),
                        previousRunId = previous,
                    ),
                )
                RunWatcher.start(context)
                KeystoreWidget().updateAll(context)
                form = form.copy(targetRepo = "", alias = "", overwrite = false)
                aliasEdited = false
            } catch (e: Exception) {
                problem = e.message ?: "Couldn't reach GitHub."
            } finally {
                sending = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Keystore Runner") },
                actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, "Settings") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            record?.let { LastRunCard(it) }

            Text("New signing key", style = MaterialTheme.typography.titleMedium)
            Text(
                "Starts \"Generate signing key\" in $generatorRepo. With a target repo, the four signing secrets go straight into it.",
                style = MaterialTheme.typography.bodySmall,
            )

            Box {
                OutlinedTextField(
                    value = form.targetRepo,
                    onValueChange = { value ->
                        val repo = value.trim()
                        form = form.copy(
                            targetRepo = repo,
                            alias = if (aliasEdited) form.alias else Inputs.aliasFor(repo),
                        )
                        showSuggestions = true
                    },
                    label = { Text("Target repo (owner/repo)") },
                    supportingText = { errors["targetRepo"]?.let { Text(it) } ?: Text("Optional. Leave empty to only get the backup file.") },
                    isError = "targetRepo" in errors,
                    singleLine = true,
                    trailingIcon = {
                        if (suggestions.isNotEmpty()) {
                            IconButton(onClick = { showSuggestions = !showSuggestions }) { Icon(Icons.Filled.ArrowDropDown, "Pick a repo") }
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                val matches = suggestions.filter { it.contains(form.targetRepo, ignoreCase = true) }.take(8)
                DropdownMenu(
                    expanded = showSuggestions && matches.isNotEmpty(),
                    onDismissRequest = { showSuggestions = false },
                    properties = PopupProperties(focusable = false),
                ) {
                    matches.forEach { repo ->
                        DropdownMenuItem(
                            text = { Text(repo) },
                            onClick = {
                                form = form.copy(targetRepo = repo, alias = if (aliasEdited) form.alias else Inputs.aliasFor(repo))
                                showSuggestions = false
                            },
                        )
                    }
                }
            }

            Field("Key alias", form.alias, errors["alias"]) { aliasEdited = true; form = form.copy(alias = it.trim()) }
            Field("Your name or the app's name", form.commonName, errors["commonName"], KeyboardCapitalization.Words) {
                form = form.copy(commonName = it)
            }
            Field("Organization (optional)", form.organization, errors["organization"], KeyboardCapitalization.Words) {
                form = form.copy(organization = it)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    Field("Country", form.country, errors["country"], KeyboardCapitalization.Characters) {
                        form = form.copy(country = it.uppercase().take(2))
                    }
                }
                Box(Modifier.weight(1f)) {
                    Field("Valid for (years)", form.validityYears, errors["validityYears"], keyboardType = KeyboardType.Number) {
                        form = form.copy(validityYears = it.filter(Char::isDigit).take(3))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Replace existing signing secrets")
                    Text(
                        errors["overwrite"] ?: "Off: the run stops if the target repo already has a key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if ("overwrite" in errors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = form.overwrite,
                    onCheckedChange = { on -> if (on) confirmOverwrite = true else form = form.copy(overwrite = false) },
                )
            }

            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Button(
                enabled = errors.isEmpty() && !sending,
                onClick = { if (form.overwrite) confirmRun = true else start() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (sending) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                Text(if (sending) "Starting…" else "Run")
            }
        }
    }

    if (confirmOverwrite) {
        AlertDialog(
            onDismissRequest = { confirmOverwrite = false },
            title = { Text("Replace the app's signing key?") },
            text = {
                Text(
                    "If this app is already installed anywhere, those installs can never be updated again with a new key. " +
                        "Only turn this on for an app nobody has installed yet.",
                )
            },
            confirmButton = {
                TextButton(onClick = { form = form.copy(overwrite = true); confirmOverwrite = false }) { Text("Turn on") }
            },
            dismissButton = { TextButton(onClick = { confirmOverwrite = false }) { Text("Cancel") } },
        )
    }
    if (confirmRun) {
        AlertDialog(
            onDismissRequest = { confirmRun = false },
            title = { Text("Replace the key in ${form.targetRepo}?") },
            text = { Text("This run overwrites the signing secrets already in ${form.targetRepo}.") },
            confirmButton = { TextButton(onClick = { confirmRun = false; start() }) { Text("Replace and run") } },
            dismissButton = { TextButton(onClick = { confirmRun = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    error: String?,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    keyboardType: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = error != null && value.isNotEmpty(),
        supportingText = error?.takeIf { value.isNotEmpty() }?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun LastRunCard(record: RunRecord) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val token = TokenStore.load(context) ?: return@rememberLauncherForActivityResult
        saving = true
        scope.launch {
            val result = runCatching {
                val github = GitHub(token)
                val artifact = github.artifacts(record.repo, record.runId).firstOrNull { !it.expired }
                    ?: error("GitHub has no backup for this run any more.")
                context.contentResolver.openOutputStream(uri)?.use { out -> github.download(artifact.downloadUrl, out) }
                    ?: error("Couldn't write the file.")
            }
            saving = false
            Toast.makeText(
                context,
                result.fold({ "Backup saved. Open it with your ARCHIVE_PASSWORD." }, { "Not saved: ${it.message}" }),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Last run", style = MaterialTheme.typography.labelLarge)
            Text(
                record.alias + if (record.targetRepo.isNotEmpty()) " → ${record.targetRepo}" else " (no target repo)",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!record.finished) {
                    CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                }
                Text(record.statusText())
            }
            if (record.succeeded) {
                Text(
                    "GitHub deletes the signing-key-${record.alias} backup a day after the run. " +
                        "Without it, apps signed with this key can't be updated if the secrets are lost.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                record.url?.let { url ->
                    OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }) { Text("Open run") }
                }
                if (record.succeeded && System.currentTimeMillis() < record.backupExpiresAt) {
                    Button(enabled = !saving, onClick = { saveBackup.launch("signing-key-${record.alias}.zip") }) {
                        Text(if (saving) "Saving…" else "Save backup")
                    }
                }
                if (!record.succeeded) {
                    TextButton(onClick = { RunWatcher.start(context) }) { Text("Refresh") }
                }
            }
        }
    }
}
