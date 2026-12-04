package com.aura.phone.ui.contacts

import com.aura.phone.core.model.ContactItem
import java.text.Normalizer

internal data class SectionRange(
    val key: String,
    val startIndex: Int,
    val endIndexInclusive: Int
)

internal data class ContactsSectionIndex(
    val sections: List<Pair<String, List<ContactItem>>>,
    val sectionStartIndices: Map<String, Int>,
    val sectionRanges: List<SectionRange>,
    val railLabels: List<String>
) {
    fun resolvedSectionForRailLabel(label: String): String? {
        if (sectionStartIndices.containsKey(label)) return label
        val idx = railLabels.indexOf(label)
        if (idx < 0) return sectionRanges.firstOrNull()?.key
        for (forward in (idx + 1) until railLabels.size) {
            val candidate = railLabels[forward]
            if (sectionStartIndices.containsKey(candidate)) return candidate
        }
        for (backward in (idx - 1) downTo 0) {
            val candidate = railLabels[backward]
            if (sectionStartIndices.containsKey(candidate)) return candidate
        }
        return sectionRanges.firstOrNull()?.key
    }

    fun targetItemIndexForRailLabel(label: String): Int? {
        val resolved = resolvedSectionForRailLabel(label) ?: return null
        return sectionStartIndices[resolved]
    }

    fun sectionForItemIndex(itemIndex: Int): String? {
        if (sectionRanges.isEmpty()) return null
        for (range in sectionRanges) {
            if (itemIndex in range.startIndex..range.endIndexInclusive) {
                return range.key
            }
        }
        val first = sectionRanges.first()
        if (itemIndex < first.startIndex) return null
        return sectionRanges.last().key
    }

    companion object {
        private val LATIN_AZ = ('A'..'Z').map { it.toString() }
        private val COMBINING_MARKS_REGEX = "\\p{Mn}+".toRegex()

        fun sectionKeyForName(displayName: String): String {
            val trimmed = displayName.trim()
            if (trimmed.isEmpty() || trimmed == "Unnamed") return "#"
            val firstCodePoint = trimmed.codePointAt(0)
            if (!Character.isLetter(firstCodePoint)) return "#"

            val firstCharCount = Character.charCount(firstCodePoint)
            val firstSymbol = trimmed.substring(0, firstCharCount)
            val normalized = Normalizer.normalize(firstSymbol, Normalizer.Form.NFD)
                .replace(COMBINING_MARKS_REGEX, "")
            if (normalized.isEmpty()) return "#"
            val base = normalized.first()
            return if (base in 'a'..'z' || base in 'A'..'Z') {
                base.uppercaseChar().toString()
            } else {
                firstSymbol.uppercase()
            }
        }

        fun build(
            sortedContacts: List<ContactItem>,
            starredCount: Int,
            leadingItemCount: Int = 3,
            favoritesItemCount: Int? = null
        ): ContactsSectionIndex {
            if (sortedContacts.isEmpty()) {
                return ContactsSectionIndex(
                    sections = emptyList(),
                    sectionStartIndices = emptyMap(),
                    sectionRanges = emptyList(),
                    railLabels = emptyList()
                )
            }

            val grouped = LinkedHashMap<String, MutableList<ContactItem>>()
            for (contact in sortedContacts) {
                val key = sectionKeyForName(contact.displayName)
                grouped.getOrPut(key) { mutableListOf() }.add(contact)
            }
            val hashBucket = grouped.remove("#")
            val sections = buildList(grouped.size + if (hashBucket != null) 1 else 0) {
                grouped.entries.forEach { add(it.key to it.value.toList()) }
                if (hashBucket != null) add("#" to hashBucket.toList())
            }

            val resolvedFavoritesCount = favoritesItemCount ?: if (starredCount > 0) (1 + starredCount) else 0
            var cursorIndex = leadingItemCount + resolvedFavoritesCount
            val startMap = LinkedHashMap<String, Int>(sections.size)
            val ranges = ArrayList<SectionRange>(sections.size)
            for ((section, items) in sections) {
                val start = cursorIndex
                val end = start + items.size
                startMap[section] = start
                ranges.add(SectionRange(section, start, end))
                cursorIndex = end + 1
            }

            val regionalKeys = sections.map { it.first }
                .filter { key -> key != "#" && key !in LATIN_AZ }
            val railLabels = buildList(LATIN_AZ.size + regionalKeys.size + 1) {
                addAll(LATIN_AZ)
                addAll(regionalKeys)
                add("#")
            }

            return ContactsSectionIndex(
                sections = sections,
                sectionStartIndices = startMap,
                sectionRanges = ranges,
                railLabels = railLabels
            )
        }
    }
}
