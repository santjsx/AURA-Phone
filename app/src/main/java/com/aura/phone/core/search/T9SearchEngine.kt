package com.aura.phone.core.search

import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.ContactPhone
import com.aura.phone.core.model.T9MatchResult
import com.aura.phone.core.model.T9MatchType
import java.text.Normalizer

class T9SearchEngine {

    companion object {
        private fun normalizeCharForSearch(c: Char): String = when (c) {
            'ß' -> "ss"
            'æ', 'Æ' -> "ae"
            'œ', 'Œ' -> "oe"
            'ø', 'Ø' -> "o"
            'đ', 'Đ' -> "d"
            'ð', 'Ð' -> "d"
            'ł', 'Ł' -> "l"
            'þ', 'Þ' -> "th"
            else -> {
                if (c.code < 128) {
                    c.lowercaseChar().toString()
                } else {
                    val nfd = java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD)
                    val sb = StringBuilder(nfd.length)
                    for (ch in nfd) {
                        if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                            sb.append(ch.lowercaseChar())
                        }
                    }
                    sb.toString()
                }
            }
        }

        internal fun foldForSearch(input: String): String {
            if (input.isEmpty()) return ""
            var needsSlowPath = false
            for (i in input.indices) {
                if (input[i].code >= 128) {
                    needsSlowPath = true
                    break
                }
            }
            if (!needsSlowPath) {
                return input.lowercase(java.util.Locale.ROOT)
            }
            val nfd = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFD)
            val sb = StringBuilder(nfd.length)
            for (ch in nfd) {
                when (ch) {
                    'ß' -> sb.append("ss")
                    'æ', 'Æ' -> sb.append("ae")
                    'œ', 'Œ' -> sb.append("oe")
                    'ø', 'Ø' -> sb.append('o')
                    'đ', 'Đ', 'ð', 'Ð' -> sb.append('d')
                    'ł', 'Ł' -> sb.append('l')
                    'þ', 'Þ' -> sb.append("th")
                    else -> if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                        sb.append(ch.lowercaseChar())
                    }
                }
            }
            return sb.toString()
        }

        internal fun hasWordPrefixMatch(foldedName: String, foldedQuery: String): Boolean {
            if (foldedQuery.isEmpty() || foldedName.length < foldedQuery.length) return false
            for (i in 0..(foldedName.length - foldedQuery.length)) {
                val atWordStart = i == 0 || !foldedName[i - 1].isLetterOrDigit()
                if (atWordStart && foldedName.regionMatches(i, foldedQuery, 0, foldedQuery.length)) {
                    return true
                }
            }
            return false
        }

        /**
         * Returns non-overlapping character index ranges in [displayText] matching [query],
         * supporting diacritic-insensitive text matches and punctuation-skipping digit matches
         * across formatted phone numbers (e.g. "55501" in "+1 (800) 555-0199").
         */
        internal fun findHighlightRanges(displayText: String, query: String): List<IntRange> {
            val cleanQuery = query.trim()
            if (displayText.isEmpty() || cleanQuery.isEmpty()) return emptyList()

            val foldedQuery = foldForSearch(cleanQuery)
            if (foldedQuery.isNotEmpty()) {
                val foldedChars = StringBuilder(displayText.length)
                val origIndexPerFoldedChar = IntArray(displayText.length * 2 + 4)
                var mappedLen = 0
                for (i in displayText.indices) {
                    val piece = normalizeCharForSearch(displayText[i])
                    if (piece.isEmpty()) continue
                    for (p in piece) {
                        if (mappedLen < origIndexPerFoldedChar.size) {
                            origIndexPerFoldedChar[mappedLen++] = i
                            foldedChars.append(p)
                        }
                    }
                }
                val matchIdx = foldedChars.indexOf(foldedQuery)
                if (matchIdx >= 0) {
                    return mergeIndicesToRanges(
                        origIndexPerFoldedChar,
                        matchIdx,
                        matchIdx + foldedQuery.length
                    )
                }
            }

            val queryDigits = cleanQuery.filter { it.isDigit() }
            if (queryDigits.length >= 2) {
                val textDigits = StringBuilder(displayText.length)
                val origIndexPerDigit = IntArray(displayText.length)
                var digitLen = 0
                for (i in displayText.indices) {
                    val ch = displayText[i]
                    if (ch.isDigit()) {
                        origIndexPerDigit[digitLen++] = i
                        textDigits.append(ch)
                    }
                }
                val matchIdx = textDigits.indexOf(queryDigits)
                if (matchIdx >= 0) {
                    return mergeIndicesToRanges(
                        origIndexPerDigit,
                        matchIdx,
                        matchIdx + queryDigits.length
                    )
                }
            }
            return emptyList()
        }

        private fun mergeIndicesToRanges(origIndices: IntArray, start: Int, endExclusive: Int): List<IntRange> {
            if (start >= endExclusive) return emptyList()
            val ranges = ArrayList<IntRange>(4)
            var rangeStart = origIndices[start]
            var rangeEnd = rangeStart
            for (k in (start + 1) until endExclusive) {
                val idx = origIndices[k]
                if (idx <= rangeEnd + 1) {
                    if (idx > rangeEnd) rangeEnd = idx
                } else {
                    ranges.add(rangeStart..rangeEnd)
                    rangeStart = idx
                    rangeEnd = idx
                }
            }
            ranges.add(rangeStart..rangeEnd)
            return ranges
        }
        fun charToT9(c: Char): Char {
            // 1. Direct ASCII digits
            if (c in '0'..'9') return c

            // 2. Pre-process specific European ligatures & special letters that don't NFD decompose cleanly (EC-029, EC-382..EC-400)
            val lower = when (c) {
                '\u0130', '\u0131', 'İ', 'ı' -> 'i' // Turkish dotted & dotless I
                'ß', 'ẞ' -> 's' // German eszett
                'Ø', 'ø' -> 'o' // Scandinavian O with stroke
                'Æ', 'æ' -> 'a' // Latin AE ligature
                'Œ', 'œ' -> 'o' // Latin OE ligature
                'Ł', 'ł' -> 'l' // Polish L with stroke
                'Đ', 'đ' -> 'd' // Croatian / Vietnamese D with stroke
                'Ð', 'ð' -> 'd' // Icelandic Eth
                'Þ', 'þ' -> 't' // Icelandic Thorn
                else -> c.lowercaseChar()
            }

            // 3. Standard Latin alphabet E.161
            when (lower) {
                'a', 'b', 'c' -> return '2'
                'd', 'e', 'f' -> return '3'
                'g', 'h', 'i' -> return '4'
                'j', 'k', 'l' -> return '5'
                'm', 'n', 'o' -> return '6'
                'p', 'q', 'r', 's' -> return '7'
                't', 'u', 'v' -> return '8'
                'w', 'x', 'y', 'z' -> return '9'
            }

            // 4. Cyrillic alphabet (Russian, Ukrainian, Belarusian, Bulgarian, Serbian)
            when (lower) {
                'а', 'б', 'в', 'г' -> return '2'
                'д', 'е', 'ё', 'ж', 'з' -> return '3'
                'и', 'й', 'і', 'ї', 'к', 'л' -> return '4'
                'м', 'н', 'о', 'п' -> return '5'
                'р', 'с', 'т', 'у' -> return '6'
                'ф', 'х', 'ц', 'ч' -> return '7'
                'ш', 'щ', 'ъ', 'ы' -> return '8'
                'ь', 'э', 'ю', 'я' -> return '9'
            }

            // 5. Greek alphabet
            when (lower) {
                'α', 'β', 'γ' -> return '2'
                'δ', 'ε', 'ζ' -> return '3'
                'η', 'θ', 'ι' -> return '4'
                'κ', 'λ', 'μ' -> return '5'
                'ν', 'ξ', 'ο' -> return '6'
                'π', 'ρ', 'σ', 'ς' -> return '7'
                'τ', 'υ', 'φ' -> return '8'
                'χ', 'ψ', 'ω' -> return '9'
            }

            // 6. Hebrew alphabet
            when (lower) {
                'א', 'ב', 'ג', 'ד' -> return '2'
                'ה', 'ו', 'ז', 'ח' -> return '3'
                'ט', 'י', 'כ', 'ך', 'ל' -> return '4'
                'מ', 'ם', 'נ', 'ן', 'ס' -> return '5'
                'ע', 'פ', 'ף', 'צ', 'ץ' -> return '6'
                'ק', 'ר', 'ש', 'ת' -> return '7'
            }

            // 7. Arabic alphabet
            when (lower) {
                'ا', 'أ', 'إ', 'آ', 'ب', 'ت', 'ث' -> return '2'
                'ج', 'ح', 'خ' -> return '3'
                'د', 'ذ', 'ر', 'ز' -> return '4'
                'س', 'ش', 'ص', 'ض' -> return '5'
                'ط', 'ظ', 'ع', 'غ' -> return '6'
                'ف', 'ق', 'ك' -> return '7'
                'ل', 'م', 'ن' -> return '8'
                'ه', 'ة', 'و', 'ي', 'ى', 'ئ', 'ء' -> return '9'
            }

            return ' '
        }

        fun stringToT9(input: String): String {
            // Strip zero-width, bidi formatting, and control characters (EC-398, EC-399)
            val stripped = input
                .replace("[\u200B-\u200F\uFEFF\u0000\u202A-\u202E\u2066-\u2069]".toRegex(), "")
            if (stripped.isBlank()) return ""

            // Expand German eszett 'ß' -> "ss" and 'ẞ' -> "SS" before normalization (EC-180)
            val expanded = stripped.replace("ß", "ss").replace("ẞ", "SS")
            // Decompose combining diacritical marks (Unicode NFD vs NFC, Hebrew Niqqud, Arabic Harakat) (EC-181, EC-407, EC-408)
            val normalized = Normalizer.normalize(expanded, Normalizer.Form.NFD)
                .replace("[\\p{M}\\p{InCombiningDiacriticalMarks}\u0591-\u05C7\u064B-\u065F\u0670]+".toRegex(), "")
            val sb = java.lang.StringBuilder(normalized.length)
            for (ch in normalized) {
                if (ch.isWhitespace()) {
                    if (sb.isNotEmpty() && sb.last() != ' ') {
                        sb.append(' ')
                    }
                } else {
                    val digit = charToT9(ch)
                    if (digit in '0'..'9') {
                        sb.append(digit)
                    }
                }
            }
            return sb.toString().trim()
        }
    }

    private data class IndexedContact(
        val contact: ContactItem,
        val nameT9: String,
        val wordTokensT9: List<Pair<Int, String>>, // (wordStartOffset, wordT9)
        val normalizedPhones: List<Pair<ContactPhone, String>> // (phone, strippedDigits)
    )

    @Volatile
    private var index: List<IndexedContact> = emptyList()

    fun updateIndex(contacts: List<ContactItem>) {
        val newIndex = contacts.map { contact ->
            val nameT9 = stringToT9(contact.displayName)
            val tokens = mutableListOf<Pair<Int, String>>()
            // Bound word token generation to 5 words per contact, splitting on whitespace and punctuation (EC-182, EC-382..EC-400)
            val cleanName = contact.displayName
                .replace("[\u200B-\u200F\uFEFF\u0000\u202A-\u202E\u2066-\u2069]".toRegex(), "")
            val words = cleanName.split("[\\s\\p{Punct}]+".toRegex()).filter { it.isNotBlank() }.take(5)
            var offset = 0
            for (w in words) {
                val idx = contact.displayName.indexOf(w, offset, ignoreCase = true)
                if (idx != -1) {
                    tokens.add(idx to stringToT9(w))
                    offset = idx + w.length
                }
            }

            val phones = contact.phones.map { phone ->
                phone to phone.number.filter { it.isDigit() }
            }

            IndexedContact(
                contact = contact,
                nameT9 = nameT9,
                wordTokensT9 = tokens,
                normalizedPhones = phones
            )
        }
        index = newIndex
    }

    fun search(query: String, limit: Int = 30): List<T9MatchResult> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return emptyList()

        val localIndex = index
        val results = mutableListOf<T9MatchResult>()

        for (item in localIndex) {
            val primaryPhone = item.contact.primaryPhone ?: continue

            // 1. Check exact name start match in T9
            if (item.nameT9.startsWith(cleanQuery)) {
                results.add(
                    T9MatchResult(
                        contact = item.contact,
                        matchedPhone = primaryPhone,
                        matchType = T9MatchType.EXACT_NAME_PREFIX,
                        highlightStart = 0,
                        highlightLength = cleanQuery.length
                    )
                )
                continue
            }

            // 2. Check word prefix matches (e.g. surname "Doe" matches "363")
            var matchedWord = false
            for ((startIdx, wordT9) in item.wordTokensT9) {
                if (wordT9.startsWith(cleanQuery)) {
                    results.add(
                        T9MatchResult(
                            contact = item.contact,
                            matchedPhone = primaryPhone,
                            matchType = T9MatchType.T9_NAME_PREFIX,
                            highlightStart = startIdx,
                            highlightLength = cleanQuery.length
                        )
                    )
                    matchedWord = true
                    break
                }
            }
            if (matchedWord) continue

            // 3. Check phone number match (sanitizes +, spaces, punctuation in query)
            var phoneMatched = false
            val digitsQuery = cleanQuery.filter { it.isDigit() }
            if (digitsQuery.isNotBlank()) {
                for ((phone, digits) in item.normalizedPhones) {
                    val matchIdx = digits.indexOf(digitsQuery)
                    if (matchIdx != -1) {
                        results.add(
                            T9MatchResult(
                                contact = item.contact,
                                matchedPhone = phone,
                                matchType = T9MatchType.PHONE_NUMBER_MATCH,
                                highlightStart = matchIdx,
                                highlightLength = digitsQuery.length
                            )
                        )
                        phoneMatched = true
                        break
                    }
                }
            }
            if (phoneMatched) continue

            // 4. Substring match in full name T9
            val subIdx = item.nameT9.indexOf(cleanQuery)
            if (subIdx != -1) {
                results.add(
                    T9MatchResult(
                        contact = item.contact,
                        matchedPhone = primaryPhone,
                        matchType = T9MatchType.T9_NAME_SUBSTRING,
                        highlightStart = subIdx,
                        highlightLength = cleanQuery.length
                    )
                )
            }
        }

        // Rank results: EXACT_NAME_PREFIX > T9_NAME_PREFIX > PHONE_NUMBER_MATCH > T9_NAME_SUBSTRING
        // Secondary sort: Starred contacts first, then alphabetically
        return results.sortedWith(
            compareBy<T9MatchResult> { it.matchType.ordinal }
                .thenByDescending { it.contact.isStarred }
                .thenBy { it.contact.displayName.lowercase() }
        ).take(limit)
    }

    /**
     * Full-text + T9 + normalized-number contact search supporting Latin and non-Latin Unicode scripts (e.g. Telugu, Hindi).
     */
    fun searchContacts(query: String, contacts: List<ContactItem>, limit: Int = 50): List<ContactItem> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        val digitsOnly = clean.filter { it.isDigit() }
        val isPureT9 = clean.all { it.isDigit() }

        val t9MatchedIds = if (isPureT9) {
            search(clean, limit = limit).map { it.contact.id }.toSet()
        } else emptySet()

        val scored = mutableListOf<Pair<Int, ContactItem>>()
        for (contact in contacts) {
            val name = contact.displayName
            val nameStarts = name.startsWith(clean, ignoreCase = true)
            val foldedName = foldForSearch(name)
            val foldedQuery = foldForSearch(clean)
            val nameWordStarts = hasWordPrefixMatch(foldedName, foldedQuery)
            val nameContains = foldedQuery.isNotEmpty() && foldedName.contains(foldedQuery)
            val phoneMatch = contact.phones.any { phone ->
                phone.number.contains(clean, ignoreCase = true) ||
                    (digitsOnly.isNotEmpty() && phone.normalizedNumber.filter { it.isDigit() }.contains(digitsOnly))
            }
            val t9Match = contact.id in t9MatchedIds

            val rank = when {
                nameStarts -> 0
                nameWordStarts -> 1
                nameContains -> 2
                phoneMatch -> 3
                t9Match -> 4
                else -> -1
            }
            if (rank >= 0) {
                scored.add(rank to contact)
            }
        }

        return scored
            .sortedWith(
                compareBy<Pair<Int, ContactItem>> { it.first }
                    .thenByDescending { it.second.isStarred }
                    .thenBy { it.second.displayName.lowercase() }
            )
            .map { it.second }
            .take(limit)
    }
}
