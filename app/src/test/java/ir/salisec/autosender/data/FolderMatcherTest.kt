package ir.salisec.autosender.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v3.1 smart sitest-folder matching (separator/Unicode/decoration insensitive). */
class FolderMatcherTest {

    @Test
    fun matchesExactDomainWithAnySeparatorStyle() {
        listOf("numberland.ir", "numberland-ir", "numberland_ir", "NUMBERLAND.IR", "Numberland-IR")
            .forEach { folder ->
                assertEquals(folder, folder, FolderMatcher.findFolderName(listOf(folder), "numberland.ir", "info@numberland.ir"))
            }
    }

    @Test
    fun matchesDecoratedAndDatedFolders() {
        val domain = "numberland.ir"
        listOf(
            "numberland.ir (2)",        // file-manager copy
            "2026 numberland.ir",       // date prefix
            "numberland.ir v2",         // version suffix
            "numberland.ir - final",    // textual suffix
            "2026.numberland.ir",       // dotted date prefix
            "mail.numberland.ir"        // deeper label
        ).forEach { folder ->
            assertEquals(folder, folder, FolderMatcher.findFolderName(listOf(folder), domain, "info@numberland.ir"))
        }
    }

    @Test
    fun persianFolderNamesMatchWhenTheyCarryTheDomainSignal() {
        // The domain key inside a Persian-labeled folder still matches.
        assertEquals(
            "گزارش numberland.ir",
            FolderMatcher.findFolderName(listOf("گزارش numberland.ir"), "numberland.ir", "info@numberland.ir")
        )
        assertEquals(
            "numberland.ir ۱۴۰۴",
            FolderMatcher.findFolderName(listOf("numberland.ir ۱۴۰۴"), "numberland.ir", "info@numberland.ir")
        )
        // An unrelated Persian-only folder carries no matchable signal.
        assertNull(FolderMatcher.findFolderName(listOf("پوشه بدون ارتباط"), "numberland.ir", "info@numberland.ir"))
    }

    @Test
    fun arabicLetterAndDigitFoldingProducesIdenticalKeys() {
        // Arabic ي/ك fold to Persian ی/ک so names copied from different sources compare equal.
        assertEquals("نمونه.یکی", FolderMatcher.matchKey("نمونه-يكي"))
        assertEquals("example.ir.1404", FolderMatcher.matchKey("example IR ۱۴۰۴"))
    }

    @Test
    fun freeMailboxContactsMatchByLocalPartOrProviderDomain() {
        assertEquals("ali.ahmadi", FolderMatcher.findFolderName(listOf("ali.ahmadi"), "gmail.com", "ali.ahmadi@gmail.com"))
        assertEquals("gmail.com", FolderMatcher.findFolderName(listOf("gmail.com"), "gmail.com", "ali.ahmadi@gmail.com"))
        assertNull(FolderMatcher.findFolderName(listOf("other"), "gmail.com", "ali.ahmadi@gmail.com"))
    }

    @Test
    fun prefersExactDomainOverDecoratedFolder() {
        assertEquals(
            "numberland.ir",
            FolderMatcher.findFolderName(
                listOf("numberland.ir (2)", "numberland.ir"), "numberland.ir", "info@numberland.ir"
            )
        )
    }

    @Test
    fun registrablePartWithoutTldAlsoMatches() {
        assertEquals("numberland", FolderMatcher.findFolderName(listOf("numberland"), "numberland.ir", "info@numberland.ir"))
        assertEquals("shop", FolderMatcher.findFolderName(listOf("shop"), "shop.example.com", "info@example.com"))
    }

    @Test
    fun unrelatedFolderNeverMatches() {
        assertNull(FolderMatcher.findFolderName(listOf("otherdomain.ir", "کاملا متفاوت"), "numberland.ir", "info@numberland.ir"))
    }
}
