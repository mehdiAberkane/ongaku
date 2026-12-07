// Vitesse de lecture et sauts d'avance et de recul, sous la barre de progression du lecteur.
@file:OptIn(ExperimentalLayoutApi::class)

package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.PlaybackRules
import fr.devsecopsforce.ongaku.data.PlaybackSettings

/**
 * Recul, vitesse, avance. La vitesse est enregistrée dans les réglages : le service de lecture la
 * donne à ses lecteurs, et elle se retrouve au prochain lancement.
 */
@Composable
internal fun SpeedAndSkipRow(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val settings = remember(context) { PlaybackSettings(context) }
    var speed by remember { mutableStateOf(settings.playbackSpeed) }
    var keepPitch by remember { mutableStateOf(settings.keepPitch) }
    var choosing by remember { mutableStateOf(false) }
    val seconds = settings.skipSeconds
    val seek = { forward: Boolean ->
        val progress = viewModel.progress.value
        viewModel.seekTo(PlaybackRules.skipTarget(progress.positionMs, progress.durationMs, seconds * 1000L, forward))
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        IconButton(onClick = { seek(false) }) {
            Icon(
                if (seconds == 30) Icons.Rounded.Replay30 else Icons.Rounded.Replay10,
                stringResource(R.string.player_skip_back, seconds),
            )
        }
        TextButton(onClick = { choosing = true }) { Text(PlaybackRules.speedLabel(speed)) }
        AbRepeatButton(viewModel)
        IconButton(onClick = { seek(true) }) {
            Icon(
                if (seconds == 30) Icons.Rounded.Forward30 else Icons.Rounded.Forward10,
                stringResource(R.string.player_skip_forward, seconds),
            )
        }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.player_speed)) },
            text = {
                Column {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaybackRules.SPEEDS.forEach { option ->
                            FilterChip(
                                selected = option == speed,
                                onClick = {
                                    speed = option
                                    settings.playbackSpeed = option
                                },
                                label = { Text(PlaybackRules.speedLabel(option)) },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.player_keep_pitch), Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = keepPitch,
                            onCheckedChange = {
                                keepPitch = it
                                settings.keepPitch = it
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.common_ok)) } },
        )
    }
}

/** Répétition d'un passage : un appui marque le début, le suivant la fin, le troisième arrête. */
@Composable
private fun AbRepeatButton(viewModel: PlayerViewModel) {
    val state by viewModel.abRepeat.collectAsStateWithLifecycle()
    val description = stringResource(
        when {
            state == null -> R.string.player_ab_set_start
            state?.endMs == null -> R.string.player_ab_set_end
            else -> R.string.player_ab_stop
        },
    )
    TextButton(onClick = viewModel::nextAbRepeatStep, modifier = Modifier.semantics { contentDescription = description }) {
        Text(
            if (state != null && state?.endMs == null) "A…" else "A-B",
            color = if (state == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        )
    }
}
