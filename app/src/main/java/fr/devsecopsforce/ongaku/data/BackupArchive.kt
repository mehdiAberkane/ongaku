package fr.devsecopsforce.ongaku.data

import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONObject

/**
 * Sauvegarde complète : une archive ZIP qui contient la description de tout ([JSON_NAME], format de
 * [PlaylistBackup]) et les images de fond ([IMAGES_DIR]). Une ancienne sauvegarde, simple fichier
 * JSON, se lit aussi.
 */
object BackupArchive {
    const val JSON_NAME = "ongaku.json"
    const val IMAGES_DIR = "images/"

    /**
     * Plafonds de lecture : une archive trafiquée ne peut ni saturer la mémoire ni le stockage du
     * téléphone. Une image passe par un fichier temporaire, jamais par la mémoire en entier ; le
     * total compte tout ce qui est décompressé, images sautées comprises.
     */
    const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 100L * 1024 * 1024
    const val MAX_ENTRIES = 5_000

    /** Ce qu'il faut savoir d'une archive refusée, pour le dire à l'utilisateur. */
    class TooLargeException(message: String) : IOException(message)

    /** [images] : chemin dans l'archive → fichier, copié en flux (jamais chargé en entier). */
    fun write(output: OutputStream, json: String, images: Map<String, File>) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_NAME))
            zip.write(json.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            images.forEach { (path, file) ->
                require(isSafeImagePath(path)) { "chemin d'image inattendu : $path" }
                zip.putNextEntry(ZipEntry(path))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /**
     * Première passe : la description seule, d'une archive ou d'un ancien fichier JSON. La lecture
     * s'arrête dès la description trouvée (elle est écrite en premier) ; ce qui la précède est sauté
     * sans être gardé.
     */
    fun readDescription(input: InputStream): String {
        val buffered = BufferedInputStream(input)
        if (!isZip(buffered)) {
            val bytes = ImportLimits.readLimited(buffered, ImportLimits.MAX_BACKUP_BYTES)
                ?: throw TooLargeException("sauvegarde JSON trop lourde")
            return String(bytes, Charsets.UTF_8)
        }
        ZipInputStream(buffered).use { zip ->
            val budget = Budget()
            while (true) {
                val entry = zip.nextEntry ?: break
                budget.entry()
                if (!entry.isDirectory && entry.name == JSON_NAME) {
                    val bytes = ImportLimits.readLimited(zip, ImportLimits.MAX_BACKUP_BYTES)
                        ?: throw TooLargeException("description trop lourde")
                    return String(bytes, Charsets.UTF_8)
                }
                budget.add(copyLimited(zip, null, MAX_IMAGE_BYTES))
            }
        }
        throw IOException("archive sans $JSON_NAME")
    }

    /**
     * Deuxième passe : seulement les images [wanted], une à la fois. Chacune est copiée dans un
     * fichier temporaire de [tempDir], passé à [onImage] puis supprimé. Un élément plus lourd que
     * [MAX_IMAGE_BYTES], ou une archive trop lourde en tout, fait refuser l'archive. Un ancien
     * fichier JSON n'a pas d'images.
     */
    fun readImages(input: InputStream, wanted: Set<String>, tempDir: File, onImage: (path: String, file: File) -> Unit) {
        val remaining = wanted.filterTo(HashSet(), ::isSafeImagePath)
        if (remaining.isEmpty()) return
        val buffered = BufferedInputStream(input)
        if (!isZip(buffered)) return
        ZipInputStream(buffered).use { zip ->
            val budget = Budget()
            while (remaining.isNotEmpty()) {
                val entry = zip.nextEntry ?: break
                budget.entry()
                val name = entry.name
                if (entry.isDirectory || !remaining.remove(name)) {
                    budget.add(copyLimited(zip, null, MAX_IMAGE_BYTES))
                    continue
                }
                tempDir.mkdirs()
                val temp = File.createTempFile("import-", ".img", tempDir)
                try {
                    budget.add(temp.outputStream().use { copyLimited(zip, it, MAX_IMAGE_BYTES) })
                    onImage(name, temp)
                } finally {
                    temp.delete()
                }
            }
        }
    }

    /**
     * Nombre d'éléments et octets décompressés : au-delà des plafonds, l'archive est refusée. Un
     * élément plus lourd qu'une image permise aussi : le reste en serait décompressé sans compter.
     */
    private class Budget {
        private var entries = 0
        private var total = 0L

        fun entry() {
            if (++entries > MAX_ENTRIES) throw TooLargeException("trop d'éléments dans l'archive")
        }

        fun add(bytes: Long) {
            if (bytes > MAX_IMAGE_BYTES) throw TooLargeException("élément trop lourd")
            total += bytes
            if (total > MAX_TOTAL_BYTES) throw TooLargeException("archive trop lourde")
        }
    }

    private fun isZip(buffered: BufferedInputStream): Boolean {
        buffered.mark(4)
        val magic = ByteArray(4)
        val count = buffered.read(magic)
        buffered.reset()
        return count == 4 && magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte() &&
            magic[2] == 3.toByte() && magic[3] == 4.toByte()
    }

    /**
     * Copie [input] dans [output] (ou le saute, sans [output]) jusqu'à [maxBytes] + 1 octets au plus :
     * le nombre rendu dépasse [maxBytes] quand l'élément est trop lourd, sans le lire en entier.
     */
    private fun copyLimited(input: InputStream, output: OutputStream?, maxBytes: Long): Long {
        val chunk = ByteArray(64 * 1024)
        var total = 0L
        while (total <= maxBytes) {
            val wanted = minOf(chunk.size.toLong(), maxBytes + 1 - total).toInt()
            val read = input.read(chunk, 0, wanted)
            if (read < 0) break
            output?.write(chunk, 0, read)
            total += read
        }
        return total
    }

    /** Un nom simple sous [IMAGES_DIR] : ni sous-dossier, ni « .. », ni chemin absolu. */
    fun isSafeImagePath(name: String): Boolean {
        if (!name.startsWith(IMAGES_DIR)) return false
        val file = name.removePrefix(IMAGES_DIR)
        return file.isNotEmpty() && file.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' } && file != "." && file != ".."
    }
}

/**
 * Préférences sauvegardées telles quelles, avec leur type : {"clé": ["b", true]}. Seuls les types
 * des préférences Android sont admis ; une valeur d'un autre type est ignorée à la relecture.
 */
object PrefsCodec {
    fun encode(values: Map<String, *>): JSONObject = JSONObject().apply {
        values.forEach { (key, value) ->
            val encoded = when (value) {
                is Boolean -> org.json.JSONArray().put("b").put(value)
                is Int -> org.json.JSONArray().put("i").put(value)
                is Long -> org.json.JSONArray().put("l").put(value)
                is Float -> org.json.JSONArray().put("f").put(value.toDouble())
                is String -> org.json.JSONArray().put("s").put(value)
                is Set<*> -> org.json.JSONArray().put("set").put(org.json.JSONArray(value.filterIsInstance<String>()))
                else -> null
            }
            if (encoded != null) put(key, encoded)
        }
    }

    fun decode(json: JSONObject): Map<String, Any> = buildMap {
        json.keys().forEach { key ->
            val entry = json.optJSONArray(key) ?: return@forEach
            val value: Any? = when (entry.optString(0)) {
                "b" -> entry.opt(1) as? Boolean
                "i" -> (entry.opt(1) as? Number)?.toInt()
                "l" -> (entry.opt(1) as? Number)?.toLong()
                "f" -> (entry.opt(1) as? Number)?.toFloat()
                "s" -> entry.opt(1) as? String
                "set" -> entry.optJSONArray(1)?.let { array -> List(array.length()) { array.optString(it) }.toSet() }
                else -> null
            }
            if (value != null) put(key, value)
        }
    }
}
