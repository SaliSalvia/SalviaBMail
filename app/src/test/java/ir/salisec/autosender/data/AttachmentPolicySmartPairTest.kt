package ir.salisec.autosender.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.1 tiered trial-pair selection: real-world report files whose Persian and
 * English versions were saved a minute apart (different filename timestamps),
 * or without the "trial" marker, must still pair up — while unlabeled files
 * and full/paid reports never qualify.
 */
class AttachmentPolicySmartPairTest {

    private fun pdf(
        name: String,
        uri: String = "content://$name",
        pages: Int? = 2,
        lastModified: Long = 1000L,
        readOk: Boolean = true
    ) = PdfDoc(name, uri, pages, lastModified = lastModified, readOk = readOk)

    @Test
    fun minuteLevelTimestampDriftStillPairs() {
        val fa = pdf("2026-11-14_13-06_trial_fa.pdf")
        val en = pdf("2026-11-14_13-07_trial_en.pdf")
        val pair = AttachmentPolicy.selectTrialPair(listOf(fa, en))
        assertEquals(setOf(fa.uri, en.uri), pair.map { it.uri }.toSet())
    }

    @Test
    fun crossDayFilesNeverPair() {
        val fa = pdf("2026-11-14_13-06_trial_fa.pdf")
        val en = pdf("2026-11-10_09-00_trial_en.pdf")
        assertTrue(AttachmentPolicy.selectTrialPair(listOf(fa, en)).isEmpty())
    }

    @Test
    fun noTrialMarkerButExplicitLanguageStillPairs() {
        val fa = pdf("summary_fa.pdf")
        val en = pdf("summary_en.pdf")
        val pair = AttachmentPolicy.selectTrialPair(listOf(fa, en))
        assertEquals(setOf(fa.uri, en.uri), pair.map { it.uri }.toSet())
    }

    @Test
    fun persianScriptFilenameWithoutMarkerCountsAsFa() {
        val fa = pdf("گزارش نمونه.pdf")
        val en = pdf("summary_en.pdf")
        val pair = AttachmentPolicy.selectTrialPair(listOf(fa, en))
        assertEquals(setOf(fa.uri, en.uri), pair.map { it.uri }.toSet())
    }

    @Test
    fun sameFamilyPairIsPreferredWhenScanTimesAreEqual() {
        val fa = pdf("2026-11-14_13-06_trial_fa.pdf", lastModified = 2000L)
        val en = pdf("2026-11-14_13-06_trial.pdf", lastModified = 2000L)
        val driftFa = pdf("2026-11-14_13-06_trial_fa.pdf", "content://drift-fa", lastModified = 3000L)
        val driftEn = pdf("2026-11-14_13-07_trial_en.pdf", "content://drift-en", lastModified = 3000L)
        // All four carry the same scan-day timestamp in their filenames, so recency is
        // equal and the exact-family pair must win over the drifted one.
        val pair = AttachmentPolicy.selectTrialPair(listOf(fa, en, driftFa, driftEn))
        assertEquals(setOf(fa.uri, en.uri), pair.map { it.uri }.toSet())
    }

    @Test
    fun fullReportsAreNeverSelectedInAnyTier() {
        val fullFa = pdf("2026-11-14_full_fa.pdf", pages = 18)
        val fullEn = pdf("2026-11-14_full_en.pdf", pages = 18)
        val trialFa = pdf("2026-11-14_trial_fa.pdf")
        val trialEn = pdf("2026-11-14_trial_en.pdf")
        val pair = AttachmentPolicy.selectTrialPair(listOf(fullFa, fullEn, trialFa, trialEn))
        assertEquals(setOf(trialFa.uri, trialEn.uri), pair.map { it.uri }.toSet())
        assertTrue(AttachmentPolicy.selectTrialPair(listOf(fullFa, fullEn)).isEmpty())
    }

    @Test
    fun languageDetectionBasics() {
        assertEquals("fa", AttachmentPolicy.languageOf("2026-11-14_trial_fa.pdf"))
        assertEquals("en", AttachmentPolicy.languageOf("2026-11-14_trial.pdf"))
        assertEquals("fa", AttachmentPolicy.languageOf("گزارش نمونه.pdf"))
        assertEquals("en", AttachmentPolicy.languageOf("summary_en.pdf"))
        assertNull(AttachmentPolicy.languageOf("report_v1.pdf"))
    }

    @Test
    fun relaxedNameGuardStillRefusesFullAndNonPdfAndAmbiguous() {
        // Stems may differ now, but full reports / non-PDF / ambiguous pairs still fail.
        assertFalse(AttachmentPolicy.isValidTrialPair(listOf("2026-11-14_trial_fa.pdf", "2026-11-14_full.pdf")))
        assertFalse(AttachmentPolicy.isValidTrialPair(listOf("2026-11-14_trial_fa.pdf", "notes.txt")))
        assertFalse(AttachmentPolicy.isValidTrialPair(listOf("2026-11-14_trial_fa_en.pdf", "2026-11-14_trial.pdf")))
        assertTrue(
            AttachmentPolicy.isValidTrialPair(
                listOf("2026-11-14_13-06_trial_fa.pdf", "2026-11-14_13-07_trial_en.pdf")
            )
        )
        assertTrue(
            AttachmentPolicy.isValidTrialPair(listOf("summary_fa.pdf", "summary_en.pdf"))
        )
    }
}
