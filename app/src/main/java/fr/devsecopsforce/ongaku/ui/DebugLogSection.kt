package fr.devsecopsforce.ongaku.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.DebugLog
import java.time.LocalDate

/**
 * Journal de débogage de la lecture (ONG-98) : éteint par défaut. Allumé, il note ce que fait le
 * lecteur ; l'utilisateur l'enregistre alors dans le fichier de son choix pour le faire analyser.
 */
@Composable
fun DebugLogSection() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(DebugLog.isEnabled(context)) }
    var count by remember { mutableIntStateOf(DebugLog.lines(context).size) }
    LifecycleResumeEffect(Unit) {
        count = DebugLog.lines(context).size
        onPauseOrDispose { }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val saved = DebugLog.exportTo(context, uri)
            Toast.makeText(
                context,
                if (saved) R.string.debug_log_saved else R.string.debug_log_save_failed,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    SectionTitle(stringResource(R.string.debug_log_title))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.debug_log_switch), Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = enabled,
            onCheckedChange = {
                enabled = it
                DebugLog.setEnabled(context, it)
                count = DebugLog.lines(context).size
            },
        )
    }
    Hint(stringResource(R.string.debug_log_note))
    if (count > 0) {
        Hint(stringResource(R.string.debug_log_count, count))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { exporter.launch("ongaku-journal-${LocalDate.now()}.txt") }) {
                Text(stringResource(R.string.debug_log_save))
            }
            OutlinedButton(
                onClick = {
                    DebugLog.clear(context)
                    count = 0
                },
            ) { Text(stringResource(R.string.debug_log_clear)) }
        }
    }
}
