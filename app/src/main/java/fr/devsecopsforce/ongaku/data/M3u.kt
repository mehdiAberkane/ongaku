package fr.devsecopsforce.ongaku.data

import android.annotation.SuppressLint
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Listes .m3u / .m3u8 échangées avec d'autres lecteurs. Les chemins y sont dans la forme de
 * [Track.relativePath] : « Music/Rock/01 Aube.flac » sur le stockage du téléphone,
 * « /storage/1234-ABCD/Music/… » sur une carte SD.
 */
object M3u {
    /** Une liste de dix mille morceaux tient en un mégaoctet. */
    const val MAX_BYTES = 2L * 1024 * 1024

    private const val INTERNAL = "/storage/emulated/0/"

    // Chemin écrit par d'autres lecteurs dans leurs listes : on le lit, on ne s'en sert pas pour ouvrir un fichier.
    @SuppressLint("SdCardPath")
    private const val SDCARD = "/sdcard/"
    private const val STORAGE = "/storage/"
    private const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"
    private const val DOWNLOADS = "com.android.providers.downloads.documents"
    private val BACKSLASH = Char(92)
    private val BOM = Char(0xFEFF).toString()
    private val WINDOWS_DRIVE = Regex("^[A-Za-z]:/")

    /** Une ligne de la liste : son chemin tel qu'écrit, et le texte de son #EXTINF (« Artiste - Titre »). */
    data class Entry(val location: String, val info: String? = null)

    /** Morceaux retrouvés, dans l'ordre et sans doublon ; noms des introuvables ; adresses web ignorées. */
    data class Report(val trackIds: List<Long>, val missing: List<String>, val ignored: Int)

    /** Texte du fichier : UTF-8 s'il est valide, sinon Windows-1252 (anciens .m3u faits sur PC). */
    fun decode(bytes: ByteArray): String {
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
        return text.removePrefix(BOM)
    }

    fun parse(text: String): List<Entry> {
        val entries = ArrayList<Entry>()
        var info: String? = null
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF:", ignoreCase = true) ->
                    info = line.substringAfter(',', "").trim().ifEmpty { null }
                line.startsWith("#") -> Unit
                else -> {
                    entries += Entry(line, info)
                    info = null
                }
            }
        }
        return entries
    }

    /**
     * Contenu d'un .m3u8 pour [tracks]. [listFolder] : dossier où le fichier est enregistré, dans la
     * forme de [Track.relativePath] ; les chemins partent alors de lui (« ../Rock/01 Aube.flac »).
     * null s'il est inconnu (Drive…) : les chemins partent de la racine du stockage.
     */
    fun write(tracks: List<Track>, listFolder: String?): String = buildString {
        append("#EXTM3U\n")
        tracks.forEach { track ->
            val seconds = if (track.durationMs > 0) track.durationMs / 1000 else -1
            val label = if (track.artistMissing) track.title else "${track.artist} - ${track.title}"
            append("#EXTINF:").append(seconds).append(',').append(label.replace('\r', ' ').replace('\n', ' ')).append('\n')
            append(location(track.relativePath, listFolder)).append('\n')
        }
    }

    /**
     * Chemin de [path] vu depuis [listFolder] ; absolu si le morceau est sur un autre stockage.
     * Un chemin relatif qui commence par « # » est écrit après « ./ », sinon tout lecteur le prendrait
     * pour un commentaire (règle commune avec Kanade).
     */
    fun location(path: String, listFolder: String?): String {
        if (listFolder == null) return if (path.startsWith("#")) "./$path" else path
        if (volumeOf(path) != volumeOf(listFolder)) return if (path.startsWith("/")) path else INTERNAL + path
        val from = segments(listFolder)
        val to = segments(path)
        var common = 0
        while (common < from.size && common < to.size - 1 && from[common] == to[common]) common++
        val relative = (List(from.size - common) { ".." } + to.drop(common)).joinToString("/")
        return if (relative.startsWith("#")) "./$relative" else relative
    }

    private fun volumeOf(path: String) = if (path.startsWith(STORAGE)) path.removePrefix(STORAGE).substringBefore('/') else ""

    private fun segments(path: String): List<String> {
        val inVolume = if (path.startsWith(STORAGE)) path.removePrefix(STORAGE).substringAfter('/', "") else path
        return inVolume.split('/').filter { it.isNotEmpty() }
    }

    /**
     * Dossier d'un document du stockage d'Android, d'après son fournisseur et son identifiant
     * (« primary:Music/Listes/a.m3u8 », « raw:/storage/emulated/0/Download/a.m3u8 »), dans la forme de
     * [Track.relativePath]. null si l'identifiant n'est pas un chemin (Drive, « msf:12 »…).
     */
    fun folderOf(authority: String?, documentId: String): String? {
        val path = when {
            authority == EXTERNAL_STORAGE && ':' in documentId -> {
                val volume = documentId.substringBefore(':')
                val rest = documentId.substringAfter(':')
                if (volume == "primary") rest else "$STORAGE$volume/$rest"
            }
            authority == DOWNLOADS && documentId.startsWith("raw:") -> internal(documentId.removePrefix("raw:"))
            else -> return null
        }
        return path.substringBeforeLast('/', "")
    }

    private fun internal(path: String) = when {
        path.startsWith(INTERNAL) -> path.removePrefix(INTERNAL)
        path.startsWith(SDCARD) -> path.removePrefix(SDCARD)
        else -> path
    }

    /**
     * Retrouve les morceaux de la liste : par chemin (relatif au fichier ou absolu), puis par la fin
     * du chemin, puis par nom de fichier ; des homonymes sont départagés par l'artiste et le titre.
     */
    fun resolve(entries: List<Entry>, library: List<Track>, listFolder: String?): Report {
        val byPath = library.associateBy { it.relativePath.lowercase() }
        val byName = library.groupBy { it.relativePath.substringAfterLast('/').lowercase() }
        val found = LinkedHashSet<Long>()
        val missing = ArrayList<String>()
        var ignored = 0
        entries.forEach { entry ->
            val location = normalize(entry.location)
            if (location == null) {
                ignored++
                return@forEach
            }
            val track = exact(location, listFolder, byPath) ?: closest(location, entry.info, byName)
            if (track != null) found += track.id else missing += entry.info ?: location.substringAfterLast('/')
        }
        return Report(found.toList(), missing, ignored)
    }

    /** Chemin avec des « / », adresse file:// décodée ; null pour une adresse web. */
    private fun normalize(location: String): String? {
        val path = when {
            location.startsWith("file://", ignoreCase = true) -> percentDecode(location.substring(7))
            "://" in location -> return null
            else -> location
        }
        return path.replace(BACKSLASH, '/')
    }

    private fun percentDecode(text: String): String {
        if ('%' !in text) return text
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val hex = if (c == '%' && i + 2 < text.length) text.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) {
                bytes.write(hex)
                i += 3
            } else {
                bytes.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
        }
        return bytes.toString("UTF-8")
    }

    private fun exact(location: String, listFolder: String?, byPath: Map<String, Track>): Track? {
        val candidates = when {
            location.startsWith(INTERNAL) || location.startsWith(SDCARD) -> listOf(internal(location))
            location.startsWith("/") -> listOf(location)
            WINDOWS_DRIVE.containsMatchIn(location) -> emptyList()
            else -> listOfNotNull(
                listFolder?.let { resolveDots(if (it.isEmpty()) location else "$it/$location") },
                resolveDots(location),
            )
        }
        return candidates.firstNotNullOfOrNull { byPath[it.lowercase()] }
    }

    /** « Music/Listes/../Rock/a.flac » → « Music/Rock/a.flac » ; null s'il remonte trop haut. */
    private fun resolveDots(path: String): String? {
        val parts = ArrayList<String>()
        path.split('/').forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
                else -> parts += part
            }
        }
        return (if (path.startsWith("/")) "/" else "") + parts.joinToString("/")
    }

    private fun closest(location: String, info: String?, byName: Map<String, List<Track>>): Track? {
        val parts = location.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
        val candidates = parts.lastOrNull()?.let { byName[it.lowercase()] } ?: return null
        val scored = candidates.groupBy { trailingMatch(it.relativePath, parts) }
        val best = scored.getValue(scored.keys.max())
        best.singleOrNull()?.let { return it }
        // Même fin de chemin pour plusieurs morceaux : l'artiste et le titre de #EXTINF départagent.
        val label = info?.lowercase() ?: return null
        return best.singleOrNull {
            label == "${it.artist} - ${it.title}".lowercase() ||
                label == "${primaryArtist(it.artist, false)} - ${it.title}".lowercase() || label == it.title.lowercase()
        }
    }

    private fun trailingMatch(path: String, parts: List<String>): Int {
        val own = path.split('/').filter { it.isNotEmpty() }
        var count = 0
        while (count < own.size && count < parts.size &&
            own[own.size - 1 - count].equals(parts[parts.size - 1 - count], ignoreCase = true)
        ) {
            count++
        }
        return count
    }
}
