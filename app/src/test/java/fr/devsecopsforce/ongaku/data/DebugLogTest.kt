package fr.devsecopsforce.ongaku.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class DebugLogTest {
    private val context = RuntimeEnvironment.getApplication()
    private val file = File(context.filesDir, "debug.log")

    @Before
    fun fresh() {
        DebugLog.reset()
        file.delete()
    }

    @Test
    fun `éteint, rien n'est noté`() {
        DebugLog.add(context, "morceau")

        assertFalse(DebugLog.isEnabled(context))
        assertEquals(emptyList<String>(), DebugLog.lines(context))
        assertFalse(file.exists())
    }

    @Test
    fun `allumé, il commence par la version et les réglages puis note les lignes datées`() {
        DebugLog.setEnabled(context, true)
        DebugLog.add(context, "morceau : #1 Aube\nsuite", nowMs = 0L)

        val lines = DebugLog.lines(context)
        assertEquals(3, lines.size)
        assertTrue(lines[0], "journal allumé : Ongaku " in lines[0])
        assertTrue(lines[1], "réglages : fondu=0s" in lines[1])
        // Un retour à la ligne ne casse pas le format : une ligne par événement.
        val expected = DebugLog.format(0L, "morceau : #1 Aube suite")
        assertEquals(expected, lines[2])
        assertTrue(expected, expected.matches(Regex("""\d{4}-\d\d-\d\d \d\d:\d\d:\d\d\.\d{3} {2}morceau : #1 Aube suite""")))
    }

    @Test
    fun `seules les dernières lignes sont gardées`() {
        DebugLog.setEnabled(context, true)
        repeat(DebugLog.MAX_LINES + 5) { DebugLog.add(context, "ligne $it") }

        val lines = DebugLog.lines(context)
        assertEquals(DebugLog.MAX_LINES, lines.size)
        assertTrue(lines.last().endsWith("ligne ${DebugLog.MAX_LINES + 4}"))
        assertTrue(lines.first().endsWith("ligne 5"))
    }

    @Test
    fun `le journal survit à un redémarrage du processus, et l'extinction l'écrit tout de suite`() {
        DebugLog.setEnabled(context, true)
        DebugLog.add(context, "avant le redémarrage")
        DebugLog.setEnabled(context, false)
        assertTrue(file.exists())

        DebugLog.reset()

        assertFalse(DebugLog.isEnabled(context))
        assertTrue(DebugLog.lines(context).last().endsWith("avant le redémarrage"))
        // Éteint, il ne note plus rien mais garde ce qu'il a.
        DebugLog.add(context, "après l'extinction")
        assertFalse(DebugLog.lines(context).any { it.endsWith("après l'extinction") })
    }

    @Test
    fun `effacer vide le journal et supprime le fichier`() {
        DebugLog.setEnabled(context, true)
        DebugLog.flushNow(context)
        assertTrue(file.exists())

        DebugLog.clear(context)

        assertEquals(emptyList<String>(), DebugLog.lines(context))
        assertFalse(file.exists())
    }

    @Test
    fun `enregistrer le journal dans le document choisi`() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        DebugLog.setEnabled(context, true)
        DebugLog.add(context, "dernier événement", nowMs = 0L)
        val target = File(context.cacheDir, "export.txt")

        assertTrue(DebugLog.exportTo(context, Uri.fromFile(target)))

        val saved = target.readText()
        assertTrue(saved, saved.endsWith("1970-01-01 00:00:00.000  dernier événement\n"))
        assertEquals(DebugLog.lines(context), saved.trimEnd('\n').split("\n"))
    }

    @Test
    fun `un document inaccessible n'est pas une erreur du lecteur`() {
        DebugLog.setEnabled(context, true)

        assertFalse(DebugLog.exportTo(context, Uri.parse("content://fr.devsecopsforce.absent/journal")))
    }
}
