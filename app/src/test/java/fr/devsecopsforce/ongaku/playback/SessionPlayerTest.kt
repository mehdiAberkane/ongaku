@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package fr.devsecopsforce.ongaku.playback

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SessionPlayerTest {

    private val exo = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build().apply {
        setMediaItems(listOf(MediaItem.fromUri("file:///a.mp3"), MediaItem.fromUri("file:///b.mp3")))
    }
    private var always = false
    private val player = SessionPlayer(exo) { always }

    @After
    fun release() = exo.release()

    @Test
    fun `sans l'option, précédent revient au début d'un morceau entamé`() {
        exo.seekTo(1, 10_000)
        player.seekToPrevious()
        assertEquals(1, exo.currentMediaItemIndex)
        assertEquals(0L, exo.currentPosition)
    }

    @Test
    fun `avec l'option, précédent passe au morceau précédent quelle que soit la position`() {
        always = true
        exo.seekTo(1, 10_000)
        player.seekToPrevious()
        assertEquals(0, exo.currentMediaItemIndex)
    }

    @Test
    fun `avec l'option, précédent sur le premier morceau revient au début`() {
        always = true
        exo.seekTo(0, 10_000)
        player.seekToPrevious()
        assertEquals(0, exo.currentMediaItemIndex)
        assertEquals(0L, exo.currentPosition)
    }

    @Test
    fun `l'ExoPlayer se retrouve derrière le lecteur de la session`() {
        assertSame(exo, player.exoPlayer)
        assertSame(exo, exo.exoPlayer)
    }
}
