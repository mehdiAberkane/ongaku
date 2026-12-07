package fr.devsecopsforce.ongaku.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ListeningHistoryTest {

    @Test
    fun `seules les cinq copies abîmées les plus récentes sont gardées`() {
        val copies = (1..7).map { "history.jsonl.corrupt-$it" }
        assertEquals(listOf("history.jsonl.corrupt-2", "history.jsonl.corrupt-1"), ListeningHistory.staleCopies(copies.shuffled()))
        assertEquals(emptyList<String>(), ListeningHistory.staleCopies(copies.take(5)))
    }

    private val context = RuntimeEnvironment.getApplication()
    private val log get() = File(context.filesDir, ListeningHistory.FILE_NAME)
    private val legacy get() = File(context.filesDir, ListeningHistory.LEGACY_FILE_NAME)

    private val a = Play(1_000, 5, "Song", "A", "X")
    private val b = Play(2_000, 6, "Other", "B", "Y")
    private val c = Play(3_000, 7, "Third", "C", "Z")

    @Before
    fun setUp() {
        ListeningHistory.resetForTests()
        context.filesDir.listFiles()?.filter { it.name.startsWith("history.") }?.forEach { it.delete() }
    }

    /** Relit les fichiers comme au prochain lancement, une fois les écritures terminées. */
    private fun reopen(): ListeningHistory {
        ListeningHistory.resetForTests()
        return ListeningHistory.get(context)
    }

    @Test
    fun `l'ancien format est relu puis converti`() {
        legacy.writeText(ListeningHistory.serialize(listOf(a, b)))

        assertEquals(listOf(a, b), ListeningHistory.get(context).allPlays())
        val reread = reopen()
        assertFalse(legacy.exists())
        assertEquals(listOf(a, b), reread.allPlays())
        assertEquals(2, log.readLines().size)
    }

    @Test
    fun `un ancien fichier illisible est mis de côté`() {
        legacy.writeText("{pas du json")

        assertEquals(emptyList<Play>(), ListeningHistory.get(context).allPlays())
        assertFalse(legacy.exists())
        assertTrue(context.filesDir.list()!!.any { it.startsWith("${ListeningHistory.LEGACY_FILE_NAME}.corrupt-") })
    }

    @Test
    fun `une écoute s'ajoute en fin de fichier sans réécrire le reste`() {
        val history = ListeningHistory.get(context)
        history.record(a)
        history.record(b)
        assertEquals(listOf(a, b), history.plays.value)
        val before = reopen().let { log.readText() }

        ListeningHistory.get(context).record(c)
        reopen()
        val after = log.readText()
        assertTrue(after.startsWith(before))
        assertEquals(ListeningHistory.formatLine(c) + "\n", after.removePrefix(before))
        assertEquals(listOf(a, b, c), ListeningHistory.get(context).allPlays())
    }

    @Test
    fun `une écoute comptée pendant le chargement est gardée après les autres`() {
        log.writeText(ListeningHistory.formatLines(listOf(a, b)))

        ListeningHistory.get(context).record(c)
        assertEquals(listOf(a, b, c), ListeningHistory.get(context).allPlays())
        assertEquals(listOf(a, b, c), reopen().allPlays())
    }

    @Test
    fun `un recalage réécrit tout le fichier`() {
        log.writeText(ListeningHistory.formatLines(listOf(a, b)))

        ListeningHistory.get(context).remap(mapOf(5L to 50L))
        val reread = reopen()
        assertEquals(listOf(50L, 6L), reread.allPlays().map { it.trackId })
        assertEquals(ListeningHistory.formatLines(listOf(a.copy(trackId = 50), b)), log.readText())
    }

    @Test
    fun `une dernière écoute coupée est ignorée et le reste gardé`() {
        val cut = ListeningHistory.formatLine(c).dropLast(7)
        log.writeText(ListeningHistory.formatLines(listOf(a, b)) + cut)

        val history = ListeningHistory.get(context)
        assertEquals(listOf(a, b), history.allPlays())
        // L'ajout suivant ne se colle pas à la ligne coupée : le fichier est d'abord remis en état.
        history.record(c)
        reopen()
        val contents = ListeningHistory.parseLog(log.readText())
        assertTrue(contents.clean)
        assertEquals(listOf(a, b, c), contents.plays)
    }

    @Test
    fun `relecture ligne par ligne`() {
        val text = ListeningHistory.formatLine(a) + "\n[1,2\n" + ListeningHistory.formatLine(b) + "\n"
        val contents = ListeningHistory.parseLog(text)
        assertEquals(listOf(a, b), contents.plays)
        assertEquals(1, contents.skipped)
        assertFalse(contents.clean)

        assertTrue(ListeningHistory.parseLog("").clean)
        assertFalse(ListeningHistory.parseLog(ListeningHistory.formatLine(a)).clean)
        // Un saut de ligne dans un titre reste sur la ligne de son écoute.
        val odd = Play(4_000, 8, "Deux\nlignes", "D", "W")
        assertEquals(listOf(odd), ListeningHistory.parseLog(ListeningHistory.formatLines(listOf(odd))).plays)
    }

    @Test
    fun `un fichier sans aucune écoute lisible est mis de côté`() {
        log.writeText("abîmé\n")

        assertEquals(emptyList<Play>(), ListeningHistory.get(context).allPlays())
        assertFalse(log.exists())
        assertTrue(context.filesDir.list()!!.any { it.startsWith("${ListeningHistory.FILE_NAME}.corrupt-") })
    }
}
