// Media3 marque certaines API comme instables (susceptibles de changer d'une version à l'autre).
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import fr.devsecopsforce.ongaku.data.LibraryCache
import fr.devsecopsforce.ongaku.data.LibraryFilterStore
import fr.devsecopsforce.ongaku.data.ListeningHistory
import fr.devsecopsforce.ongaku.data.Mix
import fr.devsecopsforce.ongaku.data.PlaybackSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * « File sans fin », côté service (elle agit aussi application fermée et en voiture) : à l'approche de
 * la fin de la file, des morceaux proches du dernier y sont ajoutés ([Mix]). Un morceau déjà dans la
 * file n'est pas repris : quand toute la bibliothèque y est, la lecture s'arrête comme d'habitude.
 */
class EndlessQueue(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: PlaybackSettings,
    initial: ExoPlayer,
) : Player.Listener {
    private var player = initial
    private var job: Job? = null

    init {
        initial.addListener(this)
    }

    /** Le fondu enchaîné a confié la lecture à un autre lecteur. */
    fun switchTo(next: ExoPlayer) {
        player.removeListener(this)
        player = next.also { it.addListener(this) }
        check()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            )
        ) {
            check()
        }
    }

    /** À rappeler aussi quand le réglage ou le minuteur de sommeil change. */
    fun check() {
        if (job?.isActive == true || !due()) return
        job = scope.launch {
            val filter = LibraryFilterStore.get(context).state.value
            val library = LibraryCache.tracks(context)
            // La file a pu changer pendant la lecture de la bibliothèque.
            if (!due()) return@launch
            val timeline = player.currentTimeline
            val last = timeline.getLastWindowIndex(player.shuffleModeEnabled)
            if (last == C.INDEX_UNSET) return@launch
            val seedId = NotificationRules.trackId(player.getMediaItemAt(last).mediaId)
            val seed = library.firstOrNull { it.id == seedId } ?: return@launch
            val queued = (0 until player.mediaItemCount).mapNotNull { NotificationRules.trackId(player.getMediaItemAt(it).mediaId) }
            val plays = ListeningHistory.get(context).plays.value
            val mergeFeaturing = settings.mergeFeaturing
            // Toute la bibliothèque est parcourue : hors du fil principal.
            val added = withContext(Dispatchers.Default) {
                Mix.build(
                    seed = seed,
                    library = library.filter(filter::matches),
                    plays = plays,
                    size = EndlessQueueRules.BATCH,
                    exclude = queued.toSet(),
                    mergeFeaturing = mergeFeaturing,
                )
            }
            if (added.isNotEmpty() && due()) QueueCommands.apply(player, QueueCommands.ADD, QueueCommands.addArgs(added, next = false))
        }
    }

    private fun due(): Boolean = player.mediaItemCount > 0 && EndlessQueueRules.shouldExtend(
        enabled = settings.endlessQueue,
        playing = player.playWhenReady,
        repeating = player.repeatMode != Player.REPEAT_MODE_OFF,
        stopsAtTrackEnd = SleepTimer.state.value.let { it == SleepTimerState.TrackEnd || it == SleepTimerState.QueueEnd },
        left = left(),
    )

    /** Morceaux après celui en cours, comptés jusqu'au seuil seulement. */
    private fun left(): Int {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return 0
        var index = player.currentMediaItemIndex
        var count = 0
        while (count <= EndlessQueueRules.WHEN_LEFT) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) break
            count++
        }
        return count
    }

    fun release() {
        job?.cancel()
        player.removeListener(this)
    }
}
