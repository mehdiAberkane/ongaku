package fr.devsecopsforce.ongaku.data

import androidx.core.content.edit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AutoBackupSettingsTest {

    private val settings = AutoBackupSettings(RuntimeEnvironment.getApplication())

    @Test
    fun `l'ancien indicateur d'échec devient un premier échec`() {
        settings.prefs.edit { putBoolean("last_failed", true) }

        assertEquals(1, settings.failures)
        assertTrue(settings.lastFailed)
    }

    @Test
    fun `les échecs se comptent et une réussite les remet à zéro`() {
        settings.failures = settings.failures + 1
        settings.failures = settings.failures + 1
        assertEquals(2, settings.failures)

        settings.failures = 0
        assertEquals(0, settings.failures)
        assertFalse(settings.lastFailed)
        // L'ancien indicateur ne revient pas fausser le compte.
        assertFalse(settings.prefs.contains("last_failed"))
    }

    @Test
    fun `le document en cours d'écriture est gardé jusqu'à la fin`() {
        assertNull(settings.pendingDocument)
        settings.pendingDocument = "content://dossier/document/1"
        assertEquals("content://dossier/document/1", settings.pendingDocument)
        settings.pendingDocument = null
        assertNull(settings.pendingDocument)
    }
}
