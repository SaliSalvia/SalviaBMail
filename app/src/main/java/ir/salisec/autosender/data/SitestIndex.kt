package ir.salisec.autosender.data

import android.content.Context
import androidx.documentfile.provider.DocumentFile

/**
 * Hardened SAF ("sitest") indexing, introduced in v3.1.0.
 *
 * Why this exists: some pickers that answer ACTION_OPEN_DOCUMENT_TREE on vendor ROMs
 * (notably MIUI's global file explorer, but also several third-party file managers)
 * return a NULL MIME type for children. [DocumentFile.isFile] and [DocumentFile.isDirectory]
 * then BOTH return false, so the old indexer saw "no site folders" and "no PDFs" even
 * though the user had picked exactly the same folder that worked before. That is the
 * root cause behind the two field reports this release fixes.
 *
 * This indexer never trusts isFile()/isDirectory() alone:
 *  - a child is a report PDF / sidecar JSON when its NAME says so, whatever its MIME claims;
 *  - a child is a directory when its MIME says so, or (MIME missing) when listing it opens
 *    without error;
 *  - site folders are ALSO discovered recursively (depth <= [MAX_DEPTH]), so a wrongly
 *    picked root (one level above/below sitest, or the storage root) still finds every
 *    folder that really contains PDFs.
 */
object SitestIndex {

    /** How deep under the picked root we search for folders that contain PDFs. */
    const val MAX_DEPTH = 3

    /** Safety bound so a wrongly picked storage root can never hang the scan. */
    internal const val DEFAULT_MAX_FOLDERS = 240

    /** True when [name] is a PDF by extension, ignoring case and surrounding spaces. */
    fun isPdfName(name: String?): Boolean {
        val n = name?.trim()?.lowercase().orEmpty()
        if (!n.endsWith(".pdf")) return false
        return n.length > 4 && n.substringBeforeLast('.').isNotBlank()
    }

    /** True when [name] is a JSON sidecar by extension. */
    fun isJsonName(name: String?): Boolean {
        val n = name?.trim()?.lowercase().orEmpty()
        if (!n.endsWith(".json")) return false
        return n.length > 5 && n.substringBeforeLast('.').isNotBlank()
    }

    /**
     * Normalizes a folder/file name so invisible marks and Arabic/Persian letter variants
     * cannot break domain matching. Same letter unification as the PDF text normalizer, but
     * invisible marks are DELETED (not turned into spaces) so "domain.ir" variants stay glued.
     */
    fun normalizeName(raw: String?): String {
        if (raw == null) return ""
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '\u200C', '\u200D', '\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D',
                '\u202E', '\u2066', '\u2067', '\u2068', '\u2069', '\uFEFF', '\u00A0' -> {
                    // invisible direction marks / BOM: skip
                }
                '۰' -> sb.append('0'); '۱' -> sb.append('1'); '۲' -> sb.append('2')
                '۳' -> sb.append('3'); '۴' -> sb.append('4'); '۵' -> sb.append('5')
                '۶' -> sb.append('6'); '۷' -> sb.append('7'); '۸' -> sb.append('8')
                '۹' -> sb.append('9')
                '٠' -> sb.append('0'); '١' -> sb.append('1'); '٢' -> sb.append('2')
                '٣' -> sb.append('3'); '٤' -> sb.append('4'); '٥' -> sb.append('5')
                '٦' -> sb.append('6'); '٧' -> sb.append('7'); '٨' -> sb.append('8')
                '٩' -> sb.append('9')
                'أ', 'إ', 'آ' -> sb.append('ا'); 'ة' -> sb.append('ه')
                'ي', 'ى' -> sb.append('ی'); 'ك' -> sb.append('ک')
                ' ' , '\t', '\r', '\n' -> sb.append(' ')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
            .trim()
            .lowercase()
            .replace(Regex("""[ \t]{2,}"""), " ")
    }

    /** One classified child of a SAF directory. */
    data class Child(
        val doc: DocumentFile,
        val name: String,
        val isDirectory: Boolean
    )

    /**
     * Children of [folder], classified without trusting MIME type alone.
     * Never throws: an unreadable folder simply yields no children.
     */
    fun listChildren(context: Context, folder: DocumentFile): List<Child> {
        val kids = try {
            folder.listFiles()
        } catch (_: Exception) {
            return emptyList()
        }
        if (kids.isEmpty()) return emptyList()
        var probed = 0
        return kids.mapNotNull { k ->
            val name = k.name.orEmpty()
            when {
                isPdfName(name) || isJsonName(name) -> Child(k, name, false)
                k.isDirectory -> Child(k, name, true)
                k.isFile -> null // some other file: never a site folder, never a report
                else -> {
                    // MIME missing (broken picker): decide by whether its own listing opens.
                    if (probed < 64) probed++
                    else return@mapNotNull null
                    Child(k, name, probeIsDirectory(context, k))
                }
            }
        }
    }

    /** A null-MIME child is a directory when its own child listing opens without error. */
    private fun probeIsDirectory(context: Context, doc: DocumentFile): Boolean = try {
        doc.listFiles()
        true
    } catch (_: Exception) {
        false
    }

    /** Direct subfolders of [folder], robust to null MIME types. */
    fun subfoldersIn(context: Context, folder: DocumentFile): List<DocumentFile> =
        listChildren(context, folder).filter { it.isDirectory }.map { it.doc }

    /** Every PDF directly inside [folder] by NAME (unsorted; callers apply their own ordering). */
    fun pdfsIn(context: Context, folder: DocumentFile): List<DocumentFile> =
        listChildren(context, folder)
            .filter { !it.isDirectory && isPdfName(it.name) }
            .map { it.doc }

    /** First JSON sidecar directly inside [folder] by NAME. */
    fun jsonIn(context: Context, folder: DocumentFile): DocumentFile? =
        listChildren(context, folder)
            .firstOrNull { !it.isDirectory && isJsonName(it.name) }?.doc

    /**
     * Every folder (up to [MAX_DEPTH] levels under [root], including [root] itself)
     * that directly contains at least one PDF. Bounded by [maxFolders] inspected folders
     * so a wrongly picked storage root can never hang the scan.
     */
    fun deepSiteFolders(
        context: Context,
        root: DocumentFile,
        maxFolders: Int = DEFAULT_MAX_FOLDERS
    ): List<DocumentFile> {
        val out = mutableListOf<DocumentFile>()
        var frontier = listOf(root)
        var visited = 0
        for (depth in 0 until MAX_DEPTH) {
            if (frontier.isEmpty()) break
            val next = mutableListOf<DocumentFile>()
            for (dir in frontier) {
                if (visited >= maxFolders) return out
                visited++
                val children = try {
                    listChildren(context, dir)
                } catch (_: Exception) {
                    continue
                }
                if (children.any { !it.isDirectory && isPdfName(it.name) }) {
                    out.add(dir)
                }
                children.filter { it.isDirectory }.forEach { next.add(it.doc) }
            }
            frontier = next
        }
        return out
    }

    /**
     * True when [folder]'s (normalized) name matches one of the (normalized) [candidates],
     * using the same exact -> prefix -> meaningful-substring ladder as the domain matcher.
     */
    fun nameMatches(folder: DocumentFile, candidates: List<String>): Boolean {
        val fn = normalizeName(folder.name)
        if (fn.isBlank()) return false
        for (raw in candidates) {
            val c = normalizeName(raw)
            if (c.isBlank()) continue
            if (fn == c) return true
            if (c.length >= 3 && (fn.startsWith(c) || c.startsWith(fn))) return true
            if (c.length >= 4 && fn.contains(c)) return true
        }
        return false
    }
}
