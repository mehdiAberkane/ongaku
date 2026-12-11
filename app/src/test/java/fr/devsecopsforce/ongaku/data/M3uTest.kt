package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class M3uTest {

    private val aube = track(1, title = "Aube", artist = "Les Essais", folder = "Music/Rock", extension = "flac", durationMs = 40_500)
    private val midi = track(2, title = "Midi", artist = "Les Essais", folder = "Music/Rock", extension = "flac")
    private val nuit = track(3, title = "Nuit", artistMissing = true, folder = "Music/Jazz")
    private val sd = track(4, title = "Loin", relativePath = "/storage/1234-ABCD/Music/Loin.mp3")

    // Même nom de fichier que « Nuit », dans un autre dossier et d'un autre artiste.
    private val nuitBis = track(5, title = "Nuit", artist = "Autre", folder = "Download")
    private val library = listOf(aube, midi, nuit, sd, nuitBis)

    @Test
    fun `export avec chemins relatifs au dossier de la liste`() {
        val text = M3u.write(listOf(aube, nuit, sd), "Music/Listes")
        assertEquals(
            listOf(
                "#EXTM3U",
                "#EXTINF:40,Les Essais - Aube",
                "../Rock/Aube.flac",
                "#EXTINF:180,Nuit",
                "../Jazz/Nuit.mp3",
                "#EXTINF:180,Artiste - Loin",
                "/storage/1234-ABCD/Music/Loin.mp3",
                "",
            ),
            text.split("\n"),
        )
    }

    @Test
    fun `chemins selon l'emplacement de la liste`() {
        assertEquals("Rock/Aube.flac", M3u.location("Music/Rock/Aube.flac", "Music"))
        assertEquals("Aube.flac", M3u.location("Music/Rock/Aube.flac", "Music/Rock"))
        assertEquals("Music/Rock/Aube.flac", M3u.location("Music/Rock/Aube.flac", ""))
        // Emplacement inconnu : depuis la racine du stockage.
        assertEquals("Music/Rock/Aube.flac", M3u.location("Music/Rock/Aube.flac", null))
        // Liste sur la carte SD, morceau sur le téléphone : chemin complet.
        assertEquals("/storage/emulated/0/Music/Rock/Aube.flac", M3u.location("Music/Rock/Aube.flac", "/storage/1234-ABCD/Listes"))
        assertEquals("../Music/Loin.mp3", M3u.location("/storage/1234-ABCD/Music/Loin.mp3", "/storage/1234-ABCD/Listes"))
    }

    @Test
    fun `dossier d'un document du stockage`() {
        val storage = "com.android.externalstorage.documents"
        assertEquals("Music/Listes", M3u.folderOf(storage, "primary:Music/Listes/a.m3u8"))
        assertEquals("", M3u.folderOf(storage, "primary:a.m3u8"))
        assertEquals("/storage/1234-ABCD/Listes", M3u.folderOf(storage, "1234-ABCD:Listes/a.m3u8"))
        assertEquals("Download", M3u.folderOf("com.android.providers.downloads.documents", "raw:/storage/emulated/0/Download/a.m3u8"))
        assertNull(M3u.folderOf("com.android.providers.downloads.documents", "msf:31"))
        assertNull(M3u.folderOf("com.google.android.apps.docs.storage", "acc=1;doc=encoded=abc"))
    }

    @Test
    fun `lecture, balises et lignes vides`() {
        val entries = M3u.parse("#EXTM3U\r\n\r\n#EXTINF:40,Les Essais - Aube\r\n../Rock/Aube.flac\r\n# commentaire\r\nMidi.flac\r\n")
        assertEquals(listOf(M3u.Entry("../Rock/Aube.flac", "Les Essais - Aube"), M3u.Entry("Midi.flac", null)), entries)
    }

    @Test
    fun `encodage, UTF-8 avec BOM ou Windows-1252`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertEquals("Été.mp3", M3u.decode(bom + "Été.mp3".toByteArray(Charsets.UTF_8)))
        assertEquals("Été.mp3", M3u.decode("Été.mp3".toByteArray(charset("windows-1252"))))
    }

    @Test
    fun `aller-retour, la liste exportée se relit à l'identique`() {
        val tracks = listOf(midi, aube, sd, nuit)
        val text = M3u.write(tracks, "Music/Listes")
        val report = M3u.resolve(M3u.parse(text), library, "Music/Listes")
        assertEquals(tracks.map { it.id }, report.trackIds)
        assertEquals(emptyList<String>(), report.missing)
    }

    @Test
    fun `un chemin relatif qui commence par un croisillon n'est pas pris pour un commentaire`() {
        val hit = track(6, title = "Hit", folder = "Music/Listes/#1 Dads")
        val root = track(7, title = "Racine", folder = "#2")
        for (listFolder in listOf("Music/Listes", "", null)) {
            val text = M3u.write(listOf(hit, root), listFolder)
            val report = M3u.resolve(M3u.parse(text), listOf(hit, root), listFolder)
            assertEquals(listOf(6L, 7L), report.trackIds)
        }
        assertEquals("./#1 Dads/Hit.mp3", M3u.location(hit.relativePath, "Music/Listes"))
        assertEquals("./#2/Racine.mp3", M3u.location(root.relativePath, ""))
        assertEquals("./#2/Racine.mp3", M3u.location(root.relativePath, null))
        // Écrit par Kanade avec le séparateur de Windows.
        val windows = "." + Char(92) + "#1 Dads" + Char(92) + "Hit.mp3"
        assertEquals(listOf(6L), M3u.resolve(M3u.parse(windows), listOf(hit), "Music/Listes").trackIds)
    }

    @Test
    fun `liste faite sur PC, chemins Windows et file`() {
        val text = listOf(
            "D:" + Char(92) + "Musique" + Char(92) + "Rock" + Char(92) + "Aube.flac",
            "file:///storage/emulated/0/Music/Rock/Midi.flac",
            "file:///C:/Users/moi/Music/Rock/Aube%20Live.flac",
            "/sdcard/Music/Jazz/Nuit.mp3",
            "http://radio.example/flux.mp3",
        ).joinToString("\n")
        val report = M3u.resolve(M3u.parse(text), library, null)
        assertEquals(listOf(1L, 2L, 3L), report.trackIds)
        assertEquals(listOf("Aube Live.flac"), report.missing)
        assertEquals(1, report.ignored)
    }

    @Test
    fun `homonymes, départagés par le chemin puis par l'artiste et le titre`() {
        // La fin du chemin suffit.
        assertEquals(listOf(5L), M3u.resolve(listOf(M3u.Entry("E:/Download/Nuit.mp3")), library, null).trackIds)
        // Seul le nom de fichier : #EXTINF tranche.
        assertEquals(listOf(5L), M3u.resolve(listOf(M3u.Entry("Nuit.mp3", "Autre - Nuit")), library, null).trackIds)
        // Rien pour trancher : introuvable plutôt qu'un morceau au hasard.
        val unsure = M3u.resolve(listOf(M3u.Entry("Nuit.mp3")), library, null)
        assertEquals(emptyList<Long>(), unsure.trackIds)
        assertEquals(listOf("Nuit.mp3"), unsure.missing)
    }

    @Test
    fun `chemin relatif au fichier, doublons retirés, introuvable nommé par son EXTINF`() {
        val entries = listOf(
            M3u.Entry("../Rock/Aube.flac"),
            M3u.Entry("../Rock/Aube.flac"),
            M3u.Entry("../Rock/Absent.flac", "Les Essais - Absent"),
        )
        val report = M3u.resolve(entries, library, "Music/Listes")
        assertEquals(listOf(1L), report.trackIds)
        assertEquals(listOf("Les Essais - Absent"), report.missing)
    }
}
