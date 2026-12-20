package fr.devsecopsforce.ongaku.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.BackupSelection
import fr.devsecopsforce.ongaku.data.PlaybackRules
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import fr.devsecopsforce.ongaku.data.ReplayGain
import fr.devsecopsforce.ongaku.data.ReplayGainMode
import fr.devsecopsforce.ongaku.data.SmartLists
import fr.devsecopsforce.ongaku.data.Track
import fr.devsecopsforce.ongaku.data.TrackDetails
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: PlaybackSettings,
    allTracks: List<Track>,
    visibleCount: Int,
    mergeFeaturing: Boolean,
    onMergeFeaturingChange: (Boolean) -> Unit,
    onExport: (Uri) -> Unit,
    /** Fichier choisi : lit la sauvegarde sans rien écrire et rend son aperçu. */
    onPreviewImport: (Uri, (ImportPreview) -> Unit) -> Unit,
    /** Aperçu validé, avec les parties cochées. */
    onImport: (ImportPreview, Set<BackupSelection.Part>) -> Unit,
    /** Aperçu en attente de validation, gardé hors de l'écran : une rotation ne le perd pas. */
    preview: ImportPreview?,
    onPreviewChange: (ImportPreview?) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenHealth: () -> Unit,
    onAutoBackupNow: () -> Unit,
    smartSize: Int,
    onSmartSizeChange: (Int) -> Unit,
) {
    var crossfade by remember { mutableFloatStateOf(settings.crossfadeSeconds.toFloat()) }
    var endlessQueue by remember { mutableStateOf(settings.endlessQueue) }
    var replayGainMode by remember { mutableStateOf(settings.replayGainMode) }
    var replayGainPreamp by remember { mutableFloatStateOf(settings.replayGainPreampDb.toFloat()) }
    var pauseOnNoisy by remember { mutableStateOf(settings.pauseOnNoisy) }
    var previousAlwaysSkips by remember { mutableStateOf(settings.previousAlwaysSkips) }
    var sleepFade by remember { mutableStateOf(settings.sleepFade) }
    var skipSilence by remember { mutableStateOf(settings.skipSilence) }
    var playerGestures by remember { mutableStateOf(settings.playerGestures) }
    var resumeMinutes by remember { mutableStateOf(settings.resumeThresholdMinutes) }
    var skipSeconds by remember { mutableStateOf(settings.skipSeconds) }
    var lockScreenPlayer by remember { mutableStateOf(settings.lockScreenPlayer) }
    var onlineCovers by remember { mutableStateOf(settings.onlineCovers) }
    val context = LocalContext.current
    var overlayAllowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    // L'autorisation se donne dans les paramètres d'Android : on la relit au retour dans Ongaku.
    LifecycleResumeEffect(Unit) {
        overlayAllowed = Settings.canDrawOverlays(context)
        onPauseOrDispose { }
    }
    val requestOverlay = {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                "package:${context.packageName}".toUri(),
            ),
        )
    }
    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> uri?.let(onExport) }
    var confirmImport by rememberSaveable { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { onPreviewImport(it) { read -> onPreviewChange(read) } } }
    preview?.let { read ->
        ImportPreviewDialog(
            preview = read,
            onConfirm = { parts ->
                onPreviewChange(null)
                onImport(read, parts)
            },
            onDismiss = { onPreviewChange(null) },
        )
    }
    if (confirmImport) {
        ImportBackupDialog(
            onConfirm = {
                confirmImport = false
                importer.launch(
                    // Archive complète, ou ancienne sauvegarde JSON.
                    arrayOf("application/zip", "application/json", "application/octet-stream", "text/plain"),
                )
            },
            onDismiss = { confirmImport = false },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        SectionTitle(stringResource(R.string.settings_playback))
        val seconds = crossfade.roundToInt()
        Text(
            if (seconds == 0) {
                stringResource(R.string.settings_crossfade_off)
            } else {
                stringResource(R.string.settings_crossfade, seconds)
            },
        )
        Slider(
            value = crossfade,
            valueRange = 0f..PlaybackSettings.MAX_CROSSFADE_SECONDS.toFloat(),
            steps = PlaybackSettings.MAX_CROSSFADE_SECONDS - 1,
            onValueChange = {
                crossfade = it
                settings.crossfadeSeconds = it.roundToInt()
            },
        )
        Hint(stringResource(R.string.settings_crossfade_note))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.settings_replaygain))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReplayGainMode.entries.forEach { mode ->
                FilterChip(
                    selected = mode == replayGainMode,
                    onClick = {
                        replayGainMode = mode
                        settings.replayGainMode = mode
                    },
                    label = {
                        Text(
                            stringResource(
                                when (mode) {
                                    ReplayGainMode.OFF -> R.string.settings_replaygain_off
                                    ReplayGainMode.TRACK -> R.string.settings_replaygain_track
                                    ReplayGainMode.ALBUM -> R.string.settings_replaygain_album
                                },
                            ),
                        )
                    },
                )
            }
        }
        if (replayGainMode != ReplayGainMode.OFF) {
            Text(stringResource(R.string.settings_replaygain_preamp, replayGainPreamp.roundToInt()))
            Slider(
                value = replayGainPreamp,
                valueRange = ReplayGain.MIN_PREAMP_DB.toFloat()..ReplayGain.MAX_PREAMP_DB.toFloat(),
                steps = ReplayGain.MAX_PREAMP_DB - ReplayGain.MIN_PREAMP_DB - 1,
                onValueChange = {
                    replayGainPreamp = it
                    settings.replayGainPreampDb = it.roundToInt()
                },
            )
        }
        Hint(stringResource(R.string.settings_replaygain_note))
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_pause_on_noisy), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = pauseOnNoisy,
                onCheckedChange = {
                    pauseOnNoisy = it
                    settings.pauseOnNoisy = it
                },
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_previous_always_skips), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = previousAlwaysSkips,
                onCheckedChange = {
                    previousAlwaysSkips = it
                    settings.previousAlwaysSkips = it
                },
            )
        }
        Hint(stringResource(R.string.settings_previous_always_skips_note))

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_skip_silence), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = skipSilence,
                onCheckedChange = {
                    skipSilence = it
                    settings.skipSilence = it
                },
            )
        }
        Hint(stringResource(R.string.settings_skip_silence_note))

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_endless_queue), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = endlessQueue,
                onCheckedChange = {
                    endlessQueue = it
                    settings.endlessQueue = it
                },
            )
        }
        Hint(stringResource(R.string.settings_endless_queue_note))

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_sleep_fade), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = sleepFade,
                onCheckedChange = {
                    sleepFade = it
                    settings.sleepFade = it
                },
            )
        }
        Hint(stringResource(R.string.settings_sleep_fade_note))

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_player_gestures), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = playerGestures,
                onCheckedChange = {
                    playerGestures = it
                    settings.playerGestures = it
                },
            )
        }
        Hint(stringResource(R.string.settings_player_gestures_note))

        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.settings_resume))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaybackRules.RESUME_THRESHOLDS_MIN.forEach { minutes ->
                FilterChip(
                    selected = minutes == resumeMinutes,
                    onClick = {
                        resumeMinutes = minutes
                        settings.resumeThresholdMinutes = minutes
                    },
                    label = {
                        Text(
                            if (minutes == 0) {
                                stringResource(R.string.settings_resume_off)
                            } else {
                                stringResource(R.string.settings_resume_minutes, minutes)
                            },
                        )
                    },
                )
            }
        }
        Hint(stringResource(R.string.settings_resume_note))

        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.settings_skip))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaybackRules.SKIP_SECONDS.forEach { seconds ->
                FilterChip(
                    selected = seconds == skipSeconds,
                    onClick = {
                        skipSeconds = seconds
                        settings.skipSeconds = seconds
                    },
                    label = { Text(stringResource(R.string.settings_skip_seconds, seconds)) },
                )
            }
        }
        Hint(stringResource(R.string.settings_skip_note))

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onOpenEqualizer) { Text(stringResource(R.string.eq_title)) }
        Hint(stringResource(R.string.settings_equalizer_note))

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onOpenHealth) { Text(stringResource(R.string.health_title)) }
        Hint(stringResource(R.string.settings_health_note))

        Spacer(Modifier.height(16.dp))
        LyricsSection()

        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.settings_smart_size))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmartLists.SIZES.forEach { size ->
                FilterChip(
                    selected = size == smartSize,
                    onClick = { onSmartSizeChange(size) },
                    label = { Text(size.toString()) },
                )
            }
        }
        Hint(stringResource(R.string.settings_smart_size_note))

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_lock_screen_player), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = lockScreenPlayer,
                onCheckedChange = {
                    lockScreenPlayer = it
                    settings.lockScreenPlayer = it
                    if (it && !Settings.canDrawOverlays(context)) requestOverlay()
                },
            )
        }
        if (lockScreenPlayer && !overlayAllowed) {
            Hint(stringResource(R.string.settings_overlay_missing))
            OutlinedButton(onClick = requestOverlay) { Text(stringResource(R.string.common_allow)) }
        }

        Spacer(Modifier.height(16.dp))
        BluetoothAutoplaySection(settings)

        Spacer(Modifier.height(24.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        SectionTitle(stringResource(R.string.settings_artists))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_merge_featuring), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(checked = mergeFeaturing, onCheckedChange = onMergeFeaturingChange)
        }
        Hint(stringResource(R.string.settings_merge_featuring_note))

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        SectionTitle(stringResource(R.string.settings_covers))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_online_covers), Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = onlineCovers,
                onCheckedChange = {
                    onlineCovers = it
                    settings.onlineCovers = it
                },
            )
        }
        Hint(stringResource(R.string.settings_online_covers_note))

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        LibraryFilterSection(allTracks, visibleCount)

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        SectionTitle(stringResource(R.string.settings_backup))
        Hint(stringResource(R.string.settings_backup_note))
        Hint(stringResource(R.string.settings_backup_drive_note))
        Spacer(Modifier.height(16.dp))
        AutoBackupSection(onAutoBackupNow)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { exporter.launch("ongaku-sauvegarde-${LocalDate.now()}.zip") }) {
                Text(stringResource(R.string.settings_export))
            }
            OutlinedButton(onClick = { confirmImport = true }) { Text(stringResource(R.string.settings_import)) }
        }
        Spacer(Modifier.height(8.dp))
        Hint(stringResource(R.string.settings_import_note))

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))
        UpdatesSection()

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))
        DebugLogSection()
    }
}

/** Avant le choix du fichier : ce que fait l'import ; le choix des parties vient après, sur l'aperçu. */
@Composable
private fun ImportBackupDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_import_title)) },
        text = { Text(stringResource(R.string.backup_import_text)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.backup_import_choose)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
fun StatsScreen(tracks: List<Track>, settings: PlaybackSettings, albumCount: Int, artistCount: Int, onOpenReview: () -> Unit) {
    val context = LocalContext.current
    var listenedMs by remember { mutableLongStateOf(settings.listenedMs) }
    LaunchedEffect(Unit) {
        while (true) {
            listenedMs = settings.listenedMs
            delay(1000)
        }
    }
    val totalSize = remember(tracks) { tracks.sumOf { it.sizeBytes } }
    val totalDuration = remember(tracks) { tracks.sumOf { it.durationMs } }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        SectionTitle(stringResource(R.string.stats_library))
        StatRow(stringResource(R.string.stats_tracks), tracks.size.toString())
        StatRow(stringResource(R.string.stats_albums), albumCount.toString())
        StatRow(stringResource(R.string.stats_artists), artistCount.toString())
        StatRow(stringResource(R.string.stats_total_size), TrackDetails.size(totalSize))
        StatRow(stringResource(R.string.stats_total_duration), formatLongDuration(totalDuration))
        Spacer(Modifier.height(24.dp))
        SectionTitle(stringResource(R.string.stats_listening))
        StatRow(stringResource(R.string.stats_listened_time), formatLongDuration(listenedMs))
        OutlinedButton(onClick = onOpenReview) { Text(stringResource(R.string.review_title)) }
        ListeningSections()
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun StatRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        // Le libellé garde sa largeur : une valeur longue (titre — artiste) passe à la ligne et
        // se coupe, au lieu d'écraser le libellé jusqu'à une lettre par ligne.
        Text(label)
        Spacer(Modifier.width(16.dp))
        Text(
            value,
            Modifier.weight(1f),
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun formatLongDuration(ms: Long): String {
    val totalMinutes = ms / 60_000
    val days = totalMinutes / (24 * 60)
    val hours = totalMinutes / 60 % 24
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> stringResource(R.string.stats_duration_days, days, hours, minutes)
        hours > 0 -> stringResource(R.string.stats_duration_hours, hours, minutes)
        else -> stringResource(R.string.stats_duration_minutes, minutes)
    }
}
