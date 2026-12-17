package io.github.amandhakar.keystorerunner.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.amandhakar.keystorerunner.data.GitHub
import io.github.amandhakar.keystorerunner.data.Inputs
import io.github.amandhakar.keystorerunner.data.Settings
import io.github.amandhakar.keystorerunner.data.TokenStore
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(canGoBack: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var repo by remember { mutableStateOf(Settings.generatorRepo(context)) }
    var workflow by remember { mutableStateOf(Settings.workflow(context)) }
    var checking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var hasToken by remember { mutableStateOf(TokenStore.hasToken(context)) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    if (canGoBack) IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("GitHub token", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Make a fine-grained token that can only start this one workflow:\n" +
                            "1. Repository access: Only select repositories, then pick the generator repo (${repo.substringAfter('/')}).\n" +
                            "2. Repository permissions: Actions, Read and write. Metadata read-only is added for you.\n" +
                            "3. Nothing else. It can't read your code or change secrets.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new")))
                    }) { Text("Open GitHub's token page") }
                    Text(
                        "The token is encrypted with a key kept in this phone's Android Keystore and is only sent to api.github.com.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            OutlinedTextField(
                value = token,
                onValueChange = { token = it.trim() },
                label = { Text(if (hasToken) "Replace token (one is saved)" else "Paste token") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = repo,
                onValueChange = { repo = it.trim() },
                label = { Text("Generator repo") },
                singleLine = true,
                isError = !Inputs.REPO.matches(repo),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = workflow,
                onValueChange = { workflow = it.trim() },
                label = { Text("Workflow file") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !checking && (token.isNotEmpty() || hasToken) && Inputs.REPO.matches(repo) && workflow.isNotBlank(),
                    onClick = {
                        checking = true
                        message = "Checking with GitHub…"
                        scope.launch {
                            val candidate = token.ifEmpty { TokenStore.load(context).orEmpty() }
                            message = try {
                                val name = GitHub(candidate).checkWorkflow(repo, workflow)
                                Settings.setGenerator(context, repo, workflow)
                                if (token.isNotEmpty()) TokenStore.save(context, token)
                                token = ""
                                hasToken = true
                                checking = false
                                onDone()
                                "Saved. The token can see \"$name\"."
                            } catch (e: Exception) {
                                checking = false
                                "Not saved: ${e.message}"
                            }
                        }
                    },
                ) { Text("Check and save") }
                if (hasToken) {
                    OutlinedButton(onClick = {
                        TokenStore.clear(context)
                        hasToken = false
                        message = "Token removed from this phone. Delete it on GitHub too if you don't need it."
                    }) { Text("Remove token") }
                }
            }
            Text(
                "GitHub can't tell whether a token may start runs until it tries, so the first run is the real check of Read and write.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
