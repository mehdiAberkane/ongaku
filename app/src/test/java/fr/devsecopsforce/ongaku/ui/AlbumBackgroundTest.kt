package fr.devsecopsforce.ongaku.ui

import fr.devsecopsforce.ongaku.data.AppData
import fr.devsecopsforce.ongaku.data.albumKeys
import fr.devsecopsforce.ongaku.data.albums
import fr.devsecopsforce.ongaku.data.artists
import fr.devsecopsforce.ongaku.data.isAlbum
import fr.devsecopsforce.ongaku.data.track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Image de fond propre à un album (ONG-65). */
@RunWith(RobolectricTestRunner::class)
class AlbumBackgroundTest {

    private val album = "album:hybrid|artiste"
    private val data = AppData(
        appBackground = "app.img",
        playerBackground = "player.img",
        trackBackgrounds = mapOf(1L to "morceau.img"),
        albumBackgrounds = mapOf(album to "album.img"),
    )

    @Test
    fun `l'image du morceau passe avant celle de l'album`() {
        assertEquals("morceau.img", playerBackgroundName(data, 1L, album))
    }

    @Test
    fun `sans image du morceau, l'image de son album est prise`() {
        assertEquals("album.img", playerBackgroundName(data, 2L, album))
    }

    @Test
    fun `un album sans image laisse l'image de l'écran de lecture, puis celle de l'application`() {
        assertEquals("player.img", playerBackgroundName(data, 2L, "album:autre|x"))
        assertEquals("player.img", playerBackgroundName(data, 2L, null))
        assertEquals("app.img", playerBackgroundName(data.copy(playerBackground = null), 2L, "album:autre|x"))
    }

    @Test
    fun `la cible du sélecteur d'image d'un album se relit à l'identique`() {
        assertEquals(BackgroundTarget.Album(album), decodeTarget(albumTarget(album)))
        // Une valeur qui n'est pas une clé d'album n'est pas une cible.
        assertNull(decodeTarget("albumbg:artist:x"))
        assertEquals(BackgroundTarget.Track(4), decodeTarget("track:4"))
    }

    @Test
    fun `chaque morceau reçoit la clé de l'album sous lequel il est rangé`() {
        val tracks = listOf(
            // Même album réparti dans deux dossiers : une seule clé.
            track(1, album = "Hybrid", albumId = 10),
            track(2, album = "hybrid ", albumId = 20),
            track(3, album = "Autre", albumId = 30),
        )
        val keys = tracks.albumKeys()
        val albums = tracks.albums()

        assertEquals(keys[1], keys[2])
        assertEquals(albums.map { it.key }.toSet(), keys.values.toSet())
        assertTrue(albums.all { it.isAlbum })
        assertFalse(tracks.artists().single().isAlbum)
    }
}
