package com.mwaslati.app

import java.text.Normalizer
import java.util.Locale
import kotlin.math.min

object RouteSearch {
    private val marks = Regex("[\\u064B-\\u065F\\u0670]")
    private val punctuation = Regex("[^\\p{L}\\p{N}�]+")
    private val stopSeparator = Regex("\\s*[.،؛|]\\s*|\\s+-\\s+|\\s+←\\s+|\\s+->\\s+")

    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale("ar"))
        .replace(marks, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        .replace(punctuation, " ")
        .trim()

    fun browse(lines: List<RouteLine>, query: String): List<RouteLine> {
        val q = normalize(query)
        if (q.isBlank()) return lines
        return lines.filter { matches(it.searchable, q) }
    }

    fun recommend(lines: List<RouteLine>, from: String, to: String): List<RouteLine> {
        val fromQuery = normalize(from)
        val toQuery = normalize(to)
        if (fromQuery.isBlank() || toQuery.isBlank()) return emptyList()

        return lines.mapNotNull { line ->
            val path = normalize("${line.start} ${line.path} ${line.end}")
            val fromScore = matchScore(path, fromQuery)
            val toScore = matchScore(path, toQuery)
            if (fromScore == 0 || toScore == 0) null else {
                val startBonus = if (matches(line.start, fromQuery)) 4 else 0
                val endBonus = if (matches(line.end, toQuery)) 4 else 0
                val orderBonus = looseIndex(path, fromQuery) <= looseIndex(path, toQuery)
                line to (fromScore + toScore + startBonus + endBonus + if (orderBonus) 3 else 0)
            }
        }.sortedByDescending { it.second }.map { it.first }.take(80)
    }

    fun placeSuggestions(lines: List<RouteLine>): List<String> {
        val suggestions = linkedMapOf<String, String>()

        fun addPlace(value: String) {
            val cleaned = value.trim(' ', '.', '،', '؛', '-', '|')
            val key = normalize(cleaned)
            if (key.length >= 2 && key !in suggestions) suggestions[key] = cleaned
        }

        lines.forEach { line ->
            addPlace(line.start)
            addPlace(line.end)
            addPlace(line.region)
            splitPlaces(line.path).forEach(::addPlace)
        }

        return suggestions.values.toList()
    }

    fun suggestPlaces(places: List<String>, query: String, limit: Int = 18): List<String> {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isBlank()) return emptyList()

        return places.mapNotNull { place ->
            val normalizedPlace = normalize(place)
            val fuzzyScore = matchScore(place, normalizedQuery)
            val score = when {
                normalizedPlace == normalizedQuery -> 500
                normalizedPlace.startsWith(normalizedQuery) -> 450
                normalizedPlace.split(' ').any { it.startsWith(normalizedQuery) } -> 400
                normalizedPlace.contains(normalizedQuery) -> 350
                fuzzyScore > 0 -> 250 + fuzzyScore
                else -> null
            }
            score?.let { place to it }
        }.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length })
            .take(limit)
            .map { it.first }
    }

    private fun splitPlaces(value: String): List<String> =
        value.split(stopSeparator).map { it.trim() }.filter { it.length > 1 }

    private fun looseIndex(text: String, query: String): Int {
        val first = query.split(' ').firstOrNull { it.length > 1 } ?: return Int.MAX_VALUE
        return text.indexOf(first).let { if (it < 0) Int.MAX_VALUE else it }
    }

    private fun matchScore(text: String, query: String): Int {
        val normalizedText = normalize(text)
        if (normalizedText.contains(query)) return 10
        val queryWords = query.split(' ').filter { it.length > 1 }
        if (queryWords.isEmpty()) return 0
        val hits = queryWords.count { queryWord -> wordMatches(normalizedText, queryWord) }
        return if (hits == queryWords.size) 4 + hits else 0
    }

    private fun matches(text: String, normalizedQuery: String): Boolean =
        matchScore(text, normalize(normalizedQuery)) > 0

    private fun wordMatches(text: String, query: String): Boolean {
        val cleanQuery = query.replace("�", "")
        return text.split(' ').any { candidate ->
            val cleanCandidate = candidate.replace("�", "")
            cleanCandidate.contains(cleanQuery) || cleanQuery.contains(cleanCandidate) ||
                levenshtein(cleanCandidate, cleanQuery) <= min(2, (cleanQuery.length / 3).coerceAtLeast(1))
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        a.forEachIndexed { i, ca ->
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            b.forEachIndexed { j, cb ->
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + if (ca == cb) 0 else 1,
                )
            }
            previous = current
        }
        return previous[b.length]
    }
}
