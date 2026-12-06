package fr.devsecopsforce.ongaku.data

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class FullBackupTest {

    private val context = RuntimeEnvironment.getApplication()
    private val song = track(1, title = "Song", artist = "A", album = "X")
    private val other = track(2, title = "Other", artist = "B", album = "Y")
    private val library = listOf(song, other)

    private fun tempFile(bytes: ByteArray) = File.createTempFile("img", ".img").apply {
        writeBytes(bytes)
        deleteOnExit()
    }

    private val tempDir get() = File(context.cacheDir, "import")

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** Images lues par la deuxième passe, par chemin. */
    private fun images(archive: ByteArray, wanted: Set<String>): Map<String, ByteArray> = buildMap {
        BackupArchive.readImages(ByteArrayInputStream(archive), wanted, tempDir) { path, file -> put(path, file.readBytes()) }
    }

    private fun assertRefused(block: () -> Unit) {
        try {
            block()
            fail("archive acceptée")
        } catch (e: BackupArchive.TooLargeException) {
            // attendu
        }
    }

    @Test
    fun `l'archive garde la description et les images`() {
        val out = ByteArrayOutputStream()
        BackupArchive.write(
            out,
            """{"format":"ongaku-backup"}""",
            mapOf("images/a.img" to tempFile(byteArrayOf(1, 2, 3)), "images/b.img" to tempFile(byteArrayOf(4))),
        )
        val archive = out.toByteArray()

        assertEquals("""{"format":"ongaku-backup"}""", BackupArchive.readDescription(ByteArrayInputStream(archive)))
        // Seules les images demandées sont lues, une à la fois, et leur fichier temporaire disparaît.
        val read = images(archive, setOf("images/a.img"))
        assertEquals(setOf("images/a.img"), read.keys)
        assertArrayEquals(byteArrayOf(1, 2, 3), read["images/a.img"])
        assertTrue(tempDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun `une ancienne sauvegarde JSON se lit encore`() {
        val json = """{"format":"ongaku-backup"}""".toByteArray()
        assertEquals("""{"format":"ongaku-backup"}""", BackupArchive.readDescription(ByteArrayInputStream(json)))
        assertTrue(images(json, setOf("images/a.img")).isEmpty())
    }

    @Test
    fun `un chemin piégé dans l'archive est ignoré`() {
        assertTrue(BackupArchive.isSafeImagePath("images/0f3a-b1.img"))
        assertFalse(BackupArchive.isSafeImagePath("images/../ongaku.json"))
        assertFalse(BackupArchive.isSafeImagePath("images/sub/x.img"))
        assertFalse(BackupArchive.isSafeImagePath("/data/x.img"))
        assertFalse(BackupArchive.isSafeImagePath("images/"))

        val archive = zip("ongaku.json" to "{}".toByteArray(), "images/../../evil" to byteArrayOf(9))
        assertTrue(images(archive, setOf("images/../../evil")).isEmpty())
    }

    @Test
    fun `une archive sans description est refusée`() {
        try {
            BackupArchive.readDescription(ByteArrayInputStream(zip("images/a.img" to byteArrayOf(1))))
            fail("archive acceptée")
        } catch (e: java.io.IOException) {
            // attendu
        }
    }

    @Test
    fun `une image trop lourde fait refuser l'archive, demandée ou non`() {
        val archive = zip("ongaku.json" to "{}".toByteArray(), "images/big.img" to ByteArray((BackupArchive.MAX_IMAGE_BYTES + 1).toInt()))
        // La description, écrite en premier, se lit sans toucher à l'image.
        assertEquals("{}", BackupArchive.readDescription(ByteArrayInputStream(archive)))
        assertRefused { images(archive, setOf("images/big.img")) }
        assertRefused { images(archive, setOf("images/autre.img")) }
        assertTrue(tempDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun `des entrées en trop font refuser l'archive`() {
        val entries = (0..BackupArchive.MAX_ENTRIES).map { "images/$it.img" to byteArrayOf(1) }.toTypedArray()
        val archive = zip("ongaku.json" to "{}".toByteArray(), *entries)
        assertRefused { images(archive, setOf("images/absente.img")) }
    }

    @Test
    fun `l'historique importé est borné`() {
        val now = 1_790_000_000_000L
        val long = "x".repeat(PlaylistBackup.MAX_TAG_LENGTH + 100)
        val json = JSONObject(PlaylistBackup.serialize(AppData(), library))
        json.put(
            "history",
            JSONObject(
                """{"tracks":[["$long","A","X"]],"plays":[[${now - 1000},0],[1000,0],[${now + 2 * 86_400_000L},0],[${now - 500},7]],"days":{"2026-09-01":60000,"1990-01-01":5,"2026-09-02":999999999,"2030-01-01":5}}""",
            ),
        )

        val imported = PlaylistBackup.parse(json.toString(), library, nowMs = now)
        // Seule l'écoute datée de façon plausible et au morceau décrit est gardée, titre coupé.
        assertEquals(listOf(now - 1000), imported.history.map { it.timeMs })
        assertEquals(PlaylistBackup.MAX_TAG_LENGTH, imported.history.single().title.length)
        assertEquals(mapOf(java.time.LocalDate.parse("2026-09-01") to 60_000L), imported.listeningDays)
    }

    @Test
    fun `la version d'Ongaku est écrite dans la sauvegarde, facultative à la lecture`() {
        val text = PlaylistBackup.serialize(AppData(), library, appVersion = "0.2.0")
        assertEquals("0.2.0", JSONObject(text).getString("appVersion"))
        assertEquals("0.2.0", PlaylistBackup.parse(text, library).appVersion)

        val older = PlaylistBackup.serialize(AppData(), library)
        assertFalse(JSONObject(older).has("appVersion"))
        assertEquals(null, PlaylistBackup.parse(older, library).appVersion)
    }

    @Test
    fun `les préférences gardent leur type`() {
        val values = mapOf("b" to true, "i" to 7, "l" to 1_795_000_000_000L, "f" to 0.72f, "s" to "DARK", "set" to setOf("mp3", "ogg"))
        assertEquals(values, PrefsCodec.decode(PrefsCodec.encode(values)))
    }

    @Test
    fun `réglages, écoutes et images passent par la sauvegarde, retrouvés par leurs tags`() {
        val extras = PlaylistBackup.Extras(
            playCounts = mapOf(1L to 5),
            lastPlayed = mapOf(1L to 9_000L),
            settings = mapOf("ongaku_settings" to mapOf("crossfade_seconds" to 4), "inconnu" to mapOf("x" to 1)),
            appImage = "images/app.img",
            trackImages = mapOf(2L to "images/t2.img"),
            albumImages = mapOf("album:y|b" to "images/a.img"),
        )
        val text = PlaylistBackup.serialize(AppData(), library, extras = extras)
        // Sur un autre téléphone, les morceaux ont d'autres identifiants.
        val elsewhere = listOf(song.copy(id = 10), other.copy(id = 20))
        val imported = PlaylistBackup.parse(text, elsewhere)

        assertEquals(mapOf(10L to (5 to 9_000L)), imported.playCounts)
        assertEquals(mapOf("ongaku_settings" to mapOf("crossfade_seconds" to 4)), imported.settings)
        assertEquals("images/app.img", imported.appImage)
        assertNull(imported.playerImage)
        assertEquals(mapOf(20L to "images/t2.img"), imported.trackImages)
        // Les albums sont désignés par leur nom et leur artiste : rien à retrouver par les tags.
        assertEquals(mapOf("album:y|b" to "images/a.img"), imported.albumImages)
    }

    @Test
    fun `une image importée ne remplace jamais une image déjà choisie`() {
        val imported = PlaylistBackup.Imported(
            favorites = emptySet(),
            playlists = emptyList(),
            missingTracks = 0,
            appImage = "images/app.img",
            playerImage = "images/player.img",
            trackImages = mapOf(1L to "images/t1.img", 2L to "images/t2.img"),
            albumImages = mapOf("album:x|a" to "images/ax.img", "album:y|b" to "images/ay.img"),
        )
        val local = AppData(
            appBackground = "mine.img",
            trackBackgrounds = mapOf(1L to "mine1.img"),
            albumBackgrounds = mapOf("album:x|a" to "minex.img"),
        )

        assertEquals(
            setOf("images/player.img", "images/t2.img", "images/ay.img"),
            PlaylistBackup.neededImages(local, imported),
        )
        val saved = mapOf("images/player.img" to "p.img", "images/t2.img" to "t2.img", "images/ay.img" to "ay.img")
        val merged = PlaylistBackup.mergeImages(local, imported, saved)
        assertEquals("mine.img", merged.appBackground)
        assertEquals("p.img", merged.playerBackground)
        assertEquals(mapOf(1L to "mine1.img", 2L to "t2.img"), merged.trackBackgrounds)
        assertEquals(mapOf("album:x|a" to "minex.img", "album:y|b" to "ay.img"), merged.albumBackgrounds)
    }

    @Test
    fun `réimporter ses écoutes ne les double pas`() {
        val counts = PlayCounts(context)
        counts.increment(1, nowMs = 1_000)
        counts.increment(1, nowMs = 2_000)

        counts.mergeMax(mapOf(1L to (2 to 2_000L), 3L to (4 to 500L)))
        assertEquals(mapOf(1L to 2, 3L to 4), counts.all())
        counts.mergeMax(mapOf(1L to (6 to 1_000L)))
        assertEquals(6, counts.all()[1L])
        assertEquals(2_000L, counts.lastPlayed()[1L])
    }

    @Test
    fun `un import sans écoutes nouvelles n'écrit aucun fichier`() {
        val counts = PlayCounts(context)
        counts.mergeMax(emptyMap())
        assertTrue(counts.prefs.all.isEmpty())
        assertTrue(counts.lastPlayedPrefs.all.isEmpty())

        ListeningHistory.resetForTests()
        val history = ListeningHistory.get(context)
        history.merge(emptyList(), emptyMap())
        ListeningHistory.resetForTests()
        assertFalse(File(context.filesDir, ListeningHistory.FILE_NAME).exists())
        assertFalse(File(context.filesDir, ListeningHistory.LEGACY_FILE_NAME).exists())
    }
}
