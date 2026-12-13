package app.daybook.domain

/*
 * Tags: free words on a task ("#reading", "#errands"), for grouping across courses.
 * Stored lower-case without the "#", so "#Reading" and "reading" are one tag.
 */

/** A tag word: starts with a letter, then letters, digits, "-" or "_". */
private val TagWord = Regex("[\\p{L}][\\p{L}\\p{N}_-]*")

/** [raw] as a tag, or null if it isn't one. A leading "#" is dropped. */
fun normalizeTag(raw: String): String? = raw.trim().removePrefix("#").lowercase().takeIf { TagWord.matches(it) }

/** Distinct valid tags, sorted; anything that isn't a tag word is dropped. */
fun normalizeTags(raw: Iterable<String>): List<String> = raw.mapNotNull(::normalizeTag).distinct().sorted()

/** Tags typed into a field: "#reading, errands home" → [errands, home, reading]. */
fun parseTags(text: String): List<String> = normalizeTags(text.split(Regex("[\\s,]+")))

/** For an editable field: "#errands #reading". */
fun formatTags(tags: List<String>): String = tags.joinToString(" ") { "#$it" }
