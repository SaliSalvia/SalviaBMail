package ir.salisec.autosender.data

/**
 * Pure (JVM-testable) folder-matching engine used by [ReportReader] to pair each
 * contact with one subfolder of the user's sitest tree.
 *
 * v3.1 fixes for real-world folder names that the old exact/prefix/substring
 * matcher silently rejected:
 *  - separators: `example-ir`, `example_ir`, `example ir` must match `example.ir`
 *  - Unicode: Arabic ي/ك/ة and Persian digits inside folder names are folded
 *    (`شماره-۱` == `شماره-1`)
 *  - decorations: `numberland.ir (2)`, `2026 numberland.ir`, `numberland.ir v2`
 *    must still match `numberland.ir`
 *  - extra labels: folder `mail.numberland.ir` matches domain `numberland.ir`
 *  - company-name folders when the contact address is a free mailbox (gmail.com …):
 *    the email's local part is tried against the folder key
 */
object FolderMatcher {

    /** Consumer-mailbox domains whose folder cannot be matched by the domain itself. */
    val freeEmailDomains = setOf(
        "gmail.com", "googlemail.com", "yahoo.com", "ymail.com", "outlook.com",
        "hotmail.com", "live.com", "icloud.com", "me.com", "proton.me", "protonmail.com",
        "mail.ru", "yandex.com", "yandex.ru", "aol.com", "zoho.com"
    )

    /**
     * Comparable key: lowercase, Persian/Arabic digits folded to ASCII, Arabic
     * letters folded to their Persian forms, zero-width marks removed, and every
     * run of non-alphanumerics collapsed to a single `.`.
     */
    fun matchKey(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(
                when (ch) {
                    '۰' -> '0'; '۱' -> '1'; '۲' -> '2'; '۳' -> '3'; '۴' -> '4'
                    '۵' -> '5'; '۶' -> '6'; '۷' -> '7'; '۸' -> '8'; '۹' -> '9'
                    '٠' -> '0'; '١' -> '1'; '٢' -> '2'; '٣' -> '3'; '٤' -> '4'
                    '٥' -> '5'; '٦' -> '6'; '٧' -> '7'; '٨' -> '8'; '٩' -> '9'
                    'أ', 'إ', 'آ' -> 'ا'; 'ة' -> 'ه'; 'ي' -> 'ی'; 'ك' -> 'ک'
                    '\u200C', '\u200F', '\u200E', '\u200D' -> ' '
                    else -> ch
                }
            )
        }
        val collapsed = sb.toString()
            .lowercase()
            .replace(Regex("""[\u064B-\u065F\u0670]"""), "") // Arabic diacritics
            .replace(Regex("""[^a-z0-9\u0600-\u06FF]+"""), ".")
        return collapsed.trim('.', ' ')
    }

    /** true when the text contains Arabic/Persian script letters. */
    fun hasPersianScript(s: String): Boolean =
        Regex("""[\u0621-\u064A\u066E-\u06D3]""").containsMatchIn(s)

    /** Registrable part of a domain without the public suffix: `shop.example.ir` -> `shop.example`. */
    private fun registrableKey(domain: String): String {
        val key = matchKey(domain)
        val labels = key.split('.').filter { it.isNotBlank() }
        if (labels.size <= 1) return key
        return labels.dropLast(1).joinToString(".")
    }

    /** `b` equals `a`, or `b` starts with `a` at a token boundary (`a.x…`). */
    private fun boundaryStartsWith(a: String, b: String): Boolean =
        a == b || b.startsWith("$a.")

    /** `a` occurs inside `b` as a run of whole tokens (`2026.numberland.ir` contains `numberland.ir`). */
    private fun boundaryContains(a: String, b: String): Boolean {
        if (a.length < 3) return false
        val aTokens = a.split('.').filter { it.isNotBlank() }
        val bTokens = b.split('.').filter { it.isNotBlank() }
        val n = aTokens.size
        if (n == 0 || bTokens.size < n) return false
        for (i in 0..bTokens.size - n) {
            if (aTokens == bTokens.subList(i, i + n)) return true
        }
        return false
    }

    /**
     * Best-matching folder name for a contact, or null. Matching is tiered, most
     * specific first; inside a tier the first folder (in the given order) wins.
     */
    fun findFolderName(folderNames: List<String>, domain: String, email: String): String? {
        if (folderNames.isEmpty()) return null
        val d = domain.trim().removePrefix("www.").lowercase().trimEnd('.')
        val local = email.substringBefore('@').trim().lowercase()
        val isFreeMailbox = d in freeEmailDomains

        val byKey = folderNames.associateBy { matchKey(it) }
        val domainKey = matchKey(d)
        val registrable = registrableKey(d).takeIf { it.isNotBlank() }
        val localKey = matchKey(local).takeIf { local.length >= 3 }

        // Tier 1: exact domain key (any separator style) or domain + decoration suffix.
        if (domainKey.isNotBlank() && !isFreeMailbox) {
            byKey[domainKey]?.let { return it }
            folderNames.firstOrNull { boundaryStartsWith(domainKey, matchKey(it)) }?.let { return it }
            // Folder sits deeper (mail.example.ir for example.ir).
            folderNames.firstOrNull { boundaryContains(domainKey, matchKey(it)) }?.let { return it }
        }
        // Tier 2: registrable part without the TLD (example.ir -> example) at boundary,
        // including the reverse direction (single leading label folder `shop` for
        // domain `shop.example.com`).
        if (registrable != null && registrable.length >= 3 && !isFreeMailbox) {
            folderNames.firstOrNull { boundaryStartsWith(registrable, matchKey(it)) }?.let { return it }
            folderNames.firstOrNull { boundaryContains(registrable, matchKey(it)) }?.let { return it }
            folderNames.firstOrNull { f ->
                val k = matchKey(f)
                k.length >= 3 && registrable.startsWith("$k.")
            }?.let { return it }
        }
        // Tier 3: email local part (works for free mailboxes whose folders are named
        // after the address owner or the company).
        if (localKey != null) {
            folderNames.firstOrNull { boundaryStartsWith(localKey, matchKey(it)) }?.let { return it }
            folderNames.firstOrNull { boundaryContains(localKey, matchKey(it)) }?.let { return it }
        }
        // Tier 4: for free-mailbox contacts, the provider domain itself (folder literally
        // named gmail.com etc.) as the legacy matcher did.
        if (isFreeMailbox && domainKey.isNotBlank()) {
            byKey[domainKey]?.let { return it }
        }
        return null
    }
}
