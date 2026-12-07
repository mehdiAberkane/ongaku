package fr.devsecopsforce.ongaku.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import fr.devsecopsforce.ongaku.R
import fr.devsecopsforce.ongaku.data.Ratings
import fr.devsecopsforce.ongaku.data.Track

/** Note par étoiles d'un morceau : toucher une étoile l'enregistre et ferme. */
@Composable
internal fun RatingDialog(track: Track, rating: Int, onRate: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(track.title) },
        text = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                (1..Ratings.MAX).forEach { stars ->
                    val label = pluralStringResource(R.plurals.rating_stars, stars, stars)
                    IconButton(
                        onClick = { onRate(stars) },
                        modifier = Modifier.semantics { selected = stars == rating },
                    ) {
                        Icon(
                            if (stars <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = label,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
        dismissButton = {
            if (rating > 0) TextButton(onClick = { onRate(0) }) { Text(stringResource(R.string.rating_remove)) }
        },
    )
}
