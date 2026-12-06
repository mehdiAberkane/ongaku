// Bilan d'écoute d'un mois ou d'une année, et son export en image. Tout reste sur le téléphone : l'image
// s'écrit dans le fichier choisi avec le sélecteur d'Android, sans Internet ni permission en plus.
@file:OptIn(ExperimentalLayoutApi::class)

package fr.devsecopsforce.ongaku.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.ListeningHistory
import fr.devsecopsforce.ongaku.data.ListeningReview
import fr.devsecopsforce.ongaku.data.ListeningReviews
import fr.devsecopsforce.ongaku.data.Ranked
import fr.devsecopsforce.ongaku.data.ReviewPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Une ligne du bilan : un titre de section, ou un libellé et sa valeur. */
internal data class ReviewLine(val label: String, val value: String = "", val header: Boolean = false)

private val MONTH_FORMAT = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.FRENCH)
private val DAY_FORMAT = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH)

/** « Novembre 2026 » ou « 2026 ». */
internal fun periodTitle(period: ReviewPeriod): String = period.month
    ?.let { YearMonth.of(period.year, it).format(MONTH_FORMAT).replaceFirstChar { c -> c.uppercase() } }
    ?: period.year.toString()

@Composable
internal fun ReviewScreen() {
    val context = LocalContext.current
    val history = remember(context) { ListeningHistory.get(context) }
    val plays by history.plays.collectAsStateWithLifecycle()
    val days by history.days.collectAsStateWithLifecycle()
    var monthly by rememberSaveable { mutableStateOf(true) }
    val periods = remember(plays, days, monthly) { ListeningReviews.periods(plays, days, monthly) }
    var year by rememberSaveable { mutableStateOf(0) }
    var month by rememberSaveable { mutableStateOf(0) }
    // Le choix gardé n'existe plus (changement de mode) : la période la plus récente.
    val selected = periods.firstOrNull { it.year == year && (it.month ?: 0) == month } ?: periods.firstOrNull()
    val review = remember(plays, days, selected) { selected?.let { ListeningReviews.review(plays, days, it) } }
    val lines = review?.let { reviewLines(it) }.orEmpty()
    val scope = rememberCoroutineScope()
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri == null || review == null) return@rememberLauncherForActivityResult
        val title = periodTitle(review.period)
        scope.launch {
            val saved = withContext(Dispatchers.IO) { writeImage(context, uri, ReviewImage.render(title, lines)) }
            Toast.makeText(context, if (saved) R.string.review_saved else R.string.review_save_failed, Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (periods.isEmpty()) {
            Hint(stringResource(R.string.review_empty))
            return@Column
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = monthly, onClick = { monthly = true }, label = { Text(stringResource(R.string.review_by_month)) })
            FilterChip(selected = !monthly, onClick = { monthly = false }, label = { Text(stringResource(R.string.review_by_year)) })
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            periods.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = {
                        year = option.year
                        month = option.month ?: 0
                    },
                    label = { Text(periodTitle(option)) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        lines.forEach { line ->
            if (line.header) {
                Spacer(Modifier.height(16.dp))
                SectionTitle(line.label)
            } else if (line.value.isEmpty()) {
                Text(line.label, Modifier.padding(vertical = 4.dp))
            } else {
                StatRow(line.label, line.value)
            }
        }
        Spacer(Modifier.height(24.dp))
        OutlinedButton(
            onClick = { saver.launch("bilan-${selected?.year}${selected?.month?.let { "-%02d".format(it) }.orEmpty()}.png") },
            Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.review_save)) }
        Hint(stringResource(R.string.review_save_note))
    }
}

/** Les lignes du bilan, les mêmes à l'écran et dans l'image. */
@Composable
private fun reviewLines(review: ListeningReview): List<ReviewLine> {
    val context = LocalContext.current
    val lines = mutableListOf<ReviewLine>()
    lines += ReviewLine(stringResource(R.string.stats_listened_time), formatLongDuration(review.listenedMs))
    if (review.previousListenedMs > 0) {
        val diff = review.listenedMs - review.previousListenedMs
        val label = stringResource(R.string.review_vs_previous, periodTitle(review.period.previous()).lowercase(Locale.FRENCH))
        lines += ReviewLine(
            label,
            when {
                diff > 0 -> "+" + formatLongDuration(diff)
                diff < 0 -> "−" + formatLongDuration(abs(diff))
                else -> stringResource(R.string.review_same)
            },
        )
    }
    lines += ReviewLine(stringResource(R.string.stats_plays), review.plays.toString())
    lines += ReviewLine(stringResource(R.string.stats_distinct_tracks), review.distinctTracks.toString())
    review.busiestDay?.let { busiest ->
        lines += ReviewLine(
            stringResource(R.string.review_busiest_day),
            busiest.day.format(DAY_FORMAT) + " · " + formatLongDuration(busiest.listenedMs),
        )
    }
    lines += ReviewLine(stringResource(R.string.review_discoveries), review.discoveries.toString())
    lines += rankLines(context, stringResource(R.string.review_top_tracks), review.topTracks)
    lines += rankLines(context, stringResource(R.string.review_top_artists), review.topArtists)
    lines += rankLines(context, stringResource(R.string.review_top_albums), review.topAlbums)
    lines += rankLines(context, stringResource(R.string.review_top_discoveries), review.topDiscoveries)
    return lines
}

private fun rankLines(context: Context, header: String, ranked: List<Ranked>): List<ReviewLine> {
    if (ranked.isEmpty()) return emptyList()
    return listOf(ReviewLine(header, header = true)) + ranked.mapIndexed { index, entry ->
        ReviewLine(
            "${index + 1}. " + listOf(entry.title, entry.subtitle).filter { it.isNotBlank() }.joinToString(" — "),
            context.resources.getQuantityString(R.plurals.library_play_count, entry.plays, entry.plays),
        )
    }
}

private fun writeImage(context: Context, uri: android.net.Uri, bitmap: Bitmap): Boolean = try {
    context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
} catch (e: IOException) {
    false
} catch (e: SecurityException) {
    false
} finally {
    bitmap.recycle()
}

/** Dessine le bilan dans une image de 1080 pixels de large : couleurs fixes, pas de dépendance au thème. */
internal object ReviewImage {
    private const val WIDTH = 1080
    private const val MARGIN = 72f
    private const val ROW = 64f
    private const val HEADER_GAP = 40f
    private const val BACKGROUND = 0xFF1B1B1F.toInt()
    private const val ACCENT = 0xFFB9C3FF.toInt()
    private const val TEXT = 0xFFE4E1E6.toInt()
    private const val SECONDARY = 0xFFC7C5D0.toInt()

    fun render(title: String, lines: List<ReviewLine>): Bitmap {
        val height = (MARGIN * 2 + 160f + lines.sumOf { (if (it.header) ROW + HEADER_GAP else ROW).toDouble() } + 60f).toInt()
        val bitmap = createBitmap(WIDTH, height)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var y = MARGIN + 60f
        paint.color = SECONDARY
        paint.textSize = 36f
        canvas.drawText("Ongaku", MARGIN, y, paint)
        y += 90f
        paint.color = TEXT
        paint.textSize = 76f
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(title, MARGIN, y, paint)
        y += 50f
        val width = WIDTH - 2 * MARGIN
        lines.forEach { line ->
            if (line.header) {
                y += HEADER_GAP
                paint.color = ACCENT
                paint.textSize = 42f
                paint.typeface = Typeface.DEFAULT_BOLD
                y += ROW
                canvas.drawText(line.label, MARGIN, y - 14f, paint)
            } else {
                y += ROW
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 38f
                val valueWidth = paint.measureText(line.value)
                paint.color = SECONDARY
                canvas.drawText(line.value, WIDTH - MARGIN - valueWidth, y - 14f, paint)
                paint.color = TEXT
                val room = (width - valueWidth - 32f).coerceAtLeast(0f)
                canvas.drawText(
                    TextUtils.ellipsize(line.label, android.text.TextPaint(paint), room, TextUtils.TruncateAt.END).toString(),
                    MARGIN,
                    y - 14f,
                    paint,
                )
            }
        }
        return bitmap
    }
}
