// Mises à jour depuis les releases GitHub : section des réglages et fenêtre de proposition.
package fr.devsecopsforce.ongaku.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.AppRelease
import fr.devsecopsforce.ongaku.data.AppUpdater
import fr.devsecopsforce.ongaku.data.AppUpdater.State
import fr.devsecopsforce.ongaku.data.UpdateRules

/** Réglages : version installée, recherche à la demande et vérification quotidienne. */
@Composable
internal fun UpdatesSection() {
    val context = LocalContext.current
    val updater = remember { AppUpdater.get(context) }
    val state by updater.state.collectAsState()
    var autoCheck by remember { mutableStateOf(updater.autoCheck) }

    SectionTitle(stringResource(R.string.update_section))
    Text(stringResource(R.string.update_installed, updater.installedVersion))
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = { updater.check() }, enabled = state != State.Checking) {
        Text(stringResource(R.string.update_check))
    }
    when (val current = state) {
        State.Checking -> Hint(stringResource(R.string.update_checking))
        State.UpToDate -> Hint(stringResource(R.string.update_up_to_date))
        is State.Failed -> if (current.release == null) Hint(stringResource(current.message))
        else -> Unit
    }
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.update_auto), Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = autoCheck,
            onCheckedChange = {
                autoCheck = it
                updater.autoCheck = it
            },
        )
    }
    Hint(stringResource(R.string.update_auto_note))
}

/** Proposition d'une nouvelle version, téléchargement et erreurs ; rien tant qu'aucune version n'est trouvée. */
@Composable
internal fun UpdateDialog() {
    val context = LocalContext.current
    val updater = remember { AppUpdater.get(context) }
    val state by updater.state.collectAsState()
    // L'autorisation d'installer se donne dans les paramètres d'Android : relue au retour dans Ongaku.
    var canInstall by remember { mutableStateOf(updater.canInstall()) }
    LifecycleResumeEffect(Unit) {
        canInstall = updater.canInstall()
        onPauseOrDispose { }
    }
    val openPage = { release: AppRelease ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, UpdateRules.pageToOpen(release.pageUrl).toUri())) }
        updater.dismiss()
    }

    when (val current = state) {
        is State.Available -> AlertDialog(
            onDismissRequest = updater::dismiss,
            title = { Text(stringResource(R.string.update_available_title, current.release.version)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.update_installed, updater.installedVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (current.release.notes.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            current.release.notes,
                            Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (!canInstall) {
                        Spacer(Modifier.height(8.dp))
                        Hint(stringResource(R.string.update_permission_note))
                    }
                    TextButton(onClick = { openPage(current.release) }) { Text(stringResource(R.string.update_open_page)) }
                }
            },
            confirmButton = {
                if (canInstall) {
                    TextButton(onClick = { updater.downloadAndInstall(current.release) }) {
                        Text(stringResource(R.string.update_install))
                    }
                } else {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        "package:${context.packageName}".toUri(),
                                    ),
                                )
                            }
                        },
                    ) { Text(stringResource(R.string.update_allow)) }
                }
            },
            dismissButton = { TextButton(onClick = updater::dismiss) { Text(stringResource(R.string.update_later)) } },
        )
        is State.Downloading -> AlertDialog(
            onDismissRequest = { },
            title = { Text(stringResource(R.string.update_available_title, current.release.version)) },
            text = {
                Column {
                    Text(stringResource(R.string.update_downloading, current.percent))
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { current.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { },
        )
        is State.Installing -> AlertDialog(
            onDismissRequest = updater::dismiss,
            title = { Text(stringResource(R.string.update_available_title, current.release.version)) },
            text = { Text(stringResource(R.string.update_installing)) },
            confirmButton = { TextButton(onClick = updater::dismiss) { Text(stringResource(R.string.common_ok)) } },
        )
        is State.Failed -> current.release?.let { release ->
            AlertDialog(
                onDismissRequest = updater::dismiss,
                title = { Text(stringResource(R.string.update_failed_title)) },
                text = {
                    Column {
                        Text(stringResource(current.message))
                        TextButton(onClick = { openPage(release) }) { Text(stringResource(R.string.update_open_page)) }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { updater.downloadAndInstall(release) }) { Text(stringResource(R.string.update_retry)) }
                },
                dismissButton = { TextButton(onClick = updater::dismiss) { Text(stringResource(R.string.common_cancel)) } },
            )
        }
        else -> Unit
    }
}
