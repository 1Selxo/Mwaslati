package com.mwaslati.app

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

object RouteSearch {
    private val arabicLocale = Locale.forLanguageTag("ar")
    private val marks = Regex("[\\u064B-\\u065F\\u0670]")
    private val punctuation = Regex("[^\\p{L}\\p{N}\\uFFFD]+")
    private val stopSeparator = Regex("\\s*[.،؛|]\\s*|\\s+-\\s+|\\s+←\\s+|\\s+->\\s+")

    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(arabicLocale)
        .replace(marks, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        .replace(punctuation, " ")
        .trim()

    class SearchIndex(lines: List<RouteLine>) {
        private val entries = lines.map { line ->
            RouteEntry(
                route = line,
                number = normalize(line.number),
                searchable = normalize(line.searchable),
                path = normalize("${line.start} ${line.path} ${line.end}"),
                start = normalize(line.start),
                end = normalize(line.end),
            )
        }

        fun browse(query: String, limit: Int = 120): List<RouteLine> {
            val normalizedQuery = normalize(query)
            if (normalizedQuery.isBlank()) return entries.map { it.route }

            return entries.asSequence()
                .mapNotNull { entry ->
                    val score = browseScore(entry, normalizedQuery)
                    if (score == 0) null else ScoredRoute(entry, score)
                }
                .sortedWith(compareByDescending<ScoredRoute> { it.score }.thenBy { it.routeOrder })
                .take(limit)
                .map { it.entry.route }
                .toList()
        }

        fun recommend(from: String, to: String, limit: Int = 80): List<RouteLine> {
            val fromQuery = normalize(from)
            val toQuery = normalize(to)
            if (fromQuery.isBlank() || toQuery.isBlank()) return emptyList()

            return entries.asSequence()
                .mapNotNull { entry ->
                    val fromScore = matchScoreNormalized(entry.path, fromQuery)
                    val toScore = matchScoreNormalized(entry.path, toQuery)
                    if (fromScore == 0 || toScore == 0) null else {
                        val startBonus = if (matchScoreNormalized(entry.start, fromQuery) > 0) 4 else 0
                        val endBonus = if (matchScoreNormalized(entry.end, toQuery) > 0) 4 else 0
                        val orderBonus = looseIndex(entry.path, fromQuery) <= looseIndex(entry.path, toQuery)
                        ScoredRoute(entry, fromScore + toScore + startBonus + endBonus + if (orderBonus) 3 else 0)
                    }
                }
                .sortedWith(compareByDescending<ScoredRoute> { it.score }.thenBy { it.routeOrder })
                .take(limit)
                .map { it.entry.route }
                .toList()
        }
    }

    class PlaceIndex(lines: List<RouteLine>) {
        private val entries = buildPlaceEntries(lines)

        fun suggest(query: String, limit: Int = 12): List<String> {
            val normalizedQuery = normalize(query)
            if (normalizedQuery.isBlank()) return emptyList()

            return entries.asSequence()
                .mapNotNull { entry ->
                    val score = placeScore(entry, normalizedQuery)
                    if (score == 0) null else entry to score
                }
                .sortedWith(compareByDescending<Pair<PlaceEntry, Int>> { it.second }.thenBy { it.first.display.length })
                .take(limit)
                .map { it.first.display }
                .toList()
        }
    }

    fun browse(lines: List<RouteLine>, query: String): List<RouteLine> = SearchIndex(lines).browse(query)

    fun recommend(lines: List<RouteLine>, from: String, to: String): List<RouteLine> =
        SearchIndex(lines).recommend(from, to)

    fun placeSuggestions(lines: List<RouteLine>): List<String> = buildPlaceEntries(lines).map { it.display }

    fun suggestPlaces(places: List<String>, query: String, limit: Int = 18): List<String> {
        val entries = places.mapNotNull { place ->
            val normalized = normalize(place)
            if (normalized.length < 2) null else PlaceEntry(place, normalized, normalized.words())
        }
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isBlank()) return emptyList()
        return entries.asSequence()
            .mapNotNull { entry ->
                val score = placeScore(entry, normalizedQuery)
                if (score == 0) null else entry to score
            }
            .sortedWith(compareByDescending<Pair<PlaceEntry, Int>> { it.second }.thenBy { it.first.display.length })
            .take(limit)
            .map { it.first.display }
            .toList()
    }

    private fun browseScore(entry: RouteEntry, query: String): Int {
        val numericQuery = query.all { it.isDigit() }
        if (numericQuery && entry.number == query) return 1000
        if (numericQuery && entry.number.startsWith(query)) return 900
        val textScore = matchScoreNormalized(entry.searchable, query)
        return if (textScore == 0) 0 else 100 + textScore
    }

    private fun placeScore(entry: PlaceEntry, query: String): Int = when {
        entry.normalized == query -> 500
        entry.normalized.startsWith(query) -> 450
        entry.words.any { it.startsWith(query) } -> 400
        entry.normalized.contains(query) -> 350
        query.length >= 3 -> matchScoreWords(entry.words, query).let { if (it == 0) 0 else 250 + it }
        else -> 0
    }

    private fun buildPlaceEntries(lines: List<RouteLine>): List<PlaceEntry> {
        val suggestions = linkedMapOf<String, PlaceEntry>()

        fun addPlace(value: String) {
            val cleaned = value.trim(' ', '.', '،', '؛', '-', '|')
            val normalized = normalize(cleaned)
            if (normalized.length >= 2 && normalized !in suggestions) {
                suggestions[normalized] = PlaceEntry(cleaned, normalized, normalized.words())
            }
        }

        lines.forEach { line ->
            addPlace(line.start)
            addPlace(line.end)
            addPlace(line.region)
            splitPlaces(line.path).forEach(::addPlace)
        }

        return suggestions.values.toList()
    }

    private fun splitPlaces(value: String): List<String> =
        value.split(stopSeparator).map { it.trim() }.filter { it.length > 1 }

    private fun looseIndex(text: String, query: String): Int {
        val first = query.words().firstOrNull { it.length > 1 } ?: return Int.MAX_VALUE
        return text.indexOf(first).let { if (it < 0) Int.MAX_VALUE else it }
    }

    private fun matchScoreNormalized(normalizedText: String, normalizedQuery: String): Int {
        if (normalizedText.contains(normalizedQuery)) return 10
        return matchScoreWords(normalizedText.words(), normalizedQuery)
    }

    private fun matchScoreWords(words: List<String>, query: String): Int {
        val queryWords = query.words().filter { it.length > 1 }
        if (queryWords.isEmpty()) return 0
        val hits = queryWords.count { queryWord -> wordMatches(words, queryWord) }
        return if (hits == queryWords.size) 4 + hits else 0
    }

    private fun wordMatches(words: List<String>, query: String): Boolean {
        val cleanQuery = query.replace("\uFFFD", "")
        if (cleanQuery.isBlank()) return false
        return words.any { candidate ->
            val cleanCandidate = candidate.replace("\uFFFD", "")
            cleanCandidate.contains(cleanQuery) ||
                (cleanCandidate.length >= 3 && cleanQuery.contains(cleanCandidate)) ||
                isCloseMatch(cleanCandidate, cleanQuery)
        }
    }

    private fun isCloseMatch(candidate: String, query: String): Boolean {
        if (candidate.length < 3 || query.length < 3) return false
        val maxDistance = min(2, (query.length / 3).coerceAtLeast(1))
        if (abs(candidate.length - query.length) > maxDistance) return false
        return levenshtein(candidate, query) <= maxDistance
    }

    private fun String.words(): List<String> = split(' ').filter { it.isNotBlank() }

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

    private data class RouteEntry(
        val route: RouteLine,
        val number: String,
        val searchable: String,
        val path: String,
        val start: String,
        val end: String,
    )

    private data class PlaceEntry(
        val display: String,
        val normalized: String,
        val words: List<String>,
    )

    private data class ScoredRoute(val entry: RouteEntry, val score: Int) {
        val routeOrder: Int = entry.route.sourceRow
    }
}
