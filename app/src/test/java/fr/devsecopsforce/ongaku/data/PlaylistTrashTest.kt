package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PlaylistTrashTest {

    private val day = 24L * 60 * 60 * 1000
    private val route = Playlist("a", "Route", listOf(1, 2))
    private val sport = Playlist("b", "Sport", listOf(3))
    private val calme = Playlist("c", "Calme")
    private val data = AppData(playlists = listOf(route, sport, calme))

    @Test
    fun `supprimer puis annuler remet la liste à sa place, morceaux compris`() {
        val trashed = data.trashPlaylist("b", nowMs = 10 * day)
        assertEquals(listOf("a", "c"), trashed.playlists.map(Playlist::id))
        assertEquals(TrashedPlaylist(sport, deletedAt = 10 * day, index = 1), trashed.trashedPlaylists.single())

        assertEquals(data, trashed.restorePlaylist("b"))
    }

    @Test
    fun `une liste du même nom créée entre-temps garde son nom`() {
        val trashed = data.trashPlaylist("a", nowMs = 0)
        val recreated = trashed.copy(playlists = trashed.playlists + Playlist("d", "route"))
        val restored = recreated.restorePlaylist("a")
        assertEquals(listOf("Route (2)", "Sport", "Calme", "route"), restored.playlists.map(Playlist::name))
        assertEquals(listOf(1L, 2L), restored.playlists.first().trackIds)
    }

    @Test
    fun `remise en place quand des listes ont disparu depuis`() {
        val trashed = data.trashPlaylist("c", nowMs = 0).trashPlaylist("b", nowMs = 0).trashPlaylist("a", nowMs = 0)
        // « Calme » était troisième, il ne reste aucune liste : elle revient en premier.
        assertEquals(listOf("c"), trashed.restorePlaylist("c").playlists.map(Playlist::id))
        assertSame(trashed, trashed.restorePlaylist("inconnue"))
    }

    @Test
    fun `au bout de trente jours la liste est effacée`() {
        val trashed = data.trashPlaylist("a", nowMs = 0).trashPlaylist("b", nowMs = 5 * day)
        assertSame(trashed, trashed.purgedTrash(29 * day))
        assertEquals(listOf("b"), trashed.purgedTrash(30 * day).trashedPlaylists.map { it.playlist.id })
        // Une nouvelle suppression fait aussi le ménage.
        assertEquals(listOf("c", "b"), trashed.trashPlaylist("c", nowMs = 31 * day).trashedPlaylists.map { it.playlist.id })
    }

    @Test
    fun `jours restants affichés`() {
        val entry = TrashedPlaylist(route, deletedAt = 0)
        assertEquals(30, PlaylistTrash.daysLeft(entry, 0))
        assertEquals(30, PlaylistTrash.daysLeft(entry, day / 2))
        assertEquals(1, PlaylistTrash.daysLeft(entry, 29 * day + 1))
        assertEquals(1, PlaylistTrash.daysLeft(entry, 40 * day))
    }

    @Test
    fun `vider la corbeille`() {
        val trashed = data.trashPlaylist("a", nowMs = 0).trashPlaylist("b", nowMs = 0)
        assertEquals(listOf("b"), trashed.emptyTrash("a").trashedPlaylists.map { it.playlist.id })
        assertEquals(emptyList<TrashedPlaylist>(), trashed.emptyTrash().trashedPlaylists)
    }

    @Test
    fun `un morceau mis à la corbeille d'Android quitte aussi les listes supprimées`() {
        val trashed = data.trashPlaylist("a", nowMs = 0)
        assertEquals(listOf(2L), trashed.withoutTracks(setOf(1)).trashedPlaylists.single().playlist.trackIds)
        assertEquals(setOf(1L, 2L, 3L), trashed.referencedIds())
    }
}
