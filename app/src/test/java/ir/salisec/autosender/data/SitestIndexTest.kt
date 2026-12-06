package ir.salisec.autosender.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.1.0 regression tests for the hardened sitest indexer. The field bugs behind this
 * release were: MIUI-style pickers reporting null MIME types (so isFile()/isDirectory()
 * both returned false and every folder/PDF became invisible) and Persian/Arabic letter
 * variants in folder names breaking domain matching.
 */
class SitestIndexTest {

    // ---- PDF / JSON detection by NAME (never by MIME) ----

    @Test
    fun pdfDetectedRegardlessOfCaseAndSpaces() {
        assertTrue(SitestIndex.isPdfName("report.pdf"))
        assertTrue(SitestIndex.isPdfName("Report.PDF"))
        assertTrue(SitestIndex.isPdfName(" 2026-11-14_trial_fa.pdf "))
        assertTrue(SitestIndex.isPdfName("گزارش_امنیت.pdf"))
    }

    @Test
    fun nonPdfNamesRejected() {
        assertFalse(SitestIndex.isPdfName(".pdf"))          // bare extension
        assertFalse(SitestIndex.isPdfName("report.pdfx"))   // trailing junk
        assertFalse(SitestIndex.isPdfName("report.docx"))
        assertFalse(SitestIndex.isPdfName(""))
        assertFalse(SitestIndex.isPdfName(null))
        assertFalse(SitestIndex.isJsonName("sidecar.txt"))
        assertTrue(SitestIndex.isJsonName("sidecar.JSON"))
    }

    // ---- folder-name normalization ----

    @Test
    fun invisibleMarksAreDeletedNotSpaced() {
        // ZWNJ/RLM/LRM must not turn "numberland.ir" into "numberland .ir"
        assertEquals("numberland.ir", SitestIndex.normalizeName("Numberland\u200C.ir"))
        assertEquals("numberland.ir", SitestIndex.normalizeName("\u200Enumberland.ir\u200F"))
        assertEquals("numberland.ir", SitestIndex.normalizeName("NumberLand.IR"))
        assertEquals("numberland.ir", SitestIndex.normalizeName("  numberland.ir  "))
    }

    @Test
    fun arabicLettersAndDigitsUnifyWithPersianForms() {
        assertEquals("شرکت", SitestIndex.normalizeName("شركت"))     // Arabic kaf -> Persian ک
        assertEquals("شرکت", SitestIndex.normalizeName("شرکت"))
        assertEquals("9", SitestIndex.normalizeName("۹"))
        assertEquals("139", SitestIndex.normalizeName("١٣٩"))       // Arabic-Indic digits
    }

    @Test
    fun nullNameNormalizesToBlank() {
        assertEquals("", SitestIndex.normalizeName(null))
        assertEquals("", SitestIndex.normalizeName(""))
    }

    // ---- candidate normalization + matching ----

    @Test
    fun folderCandidatesAreNormalized() {
        val candidates = ReportReader.folderCandidates("NumberLand.IR", "")
        assertTrue(candidates.contains("numberland.ir"))
        assertTrue(candidates.contains("numberland_ir"))
        assertTrue(candidates.contains("numberland"))
        assertTrue(candidates.all { it == it.trim().lowercase() })
    }

    @Test
    fun matchingSurvivesPrefixesAndMarks() {
        // Same ladder the real matcher uses: exact -> prefix -> substring on the normalized name
        val candidates = ReportReader.folderCandidates("numberland.ir", "")
        // "numberland.ir_2026" with an invisible mark glued in still matches
        val weirdName = "Numberland\u200C.ir_2026"
        val normalized = SitestIndex.normalizeName(weirdName)
        assertTrue(
            candidates.any { c -> normalized == c || (c.length >= 3 && normalized.startsWith(c)) }
        )
    }
}
