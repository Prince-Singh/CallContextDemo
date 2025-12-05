package com.example.callcontext.nlp

object ExtractiveSummarizer {

    private val STOPWORDS = setOf(
        "the","is","are","a","an","of","to","and","in","on",
        "for","with","that","this","it","was","as","at","be",
        "have","has","had","i","you","he","she","we","they"
    )

    private val BONUS_KEYWORDS = listOf(
        "will","plan","decide","meet","schedule","issue","problem","error","blocked","tomorrow"
    )

    fun summarize(transcript: String, maxSentences: Int = 3): String {
        val sentences = splitIntoSentences(transcript)
        if (sentences.isEmpty()) return ""

        val freq = buildWordFrequencies(sentences)
        val scores = scoreSentences(sentences, freq)
        return buildSummary(sentences, scores, maxSentences)
    }

    fun splitIntoSentences(text: String): List<String> {
        val normalized = text.replace("\n", " ").trim()
        if (normalized.isEmpty()) return emptyList()
        return normalized.split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun buildWordFrequencies(sentences: List<String>): Map<String, Int> {
        val freq = mutableMapOf<String, Int>()
        for (s in sentences) {
            val tokens = s.lowercase()
                .replace(Regex("[^a-z0-9 ]"), " ")
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() && it !in STOPWORDS }
            for (t in tokens) {
                freq[t] = (freq[t] ?: 0) + 1
            }
        }
        return freq
    }

    fun scoreSentences(sentences: List<String>, wordFreq: Map<String, Int>): Map<String, Double> {
        val scores = mutableMapOf<String, Double>()
        for (s in sentences) {
            val tokens = s.lowercase()
                .replace(Regex("[^a-z0-9 ]"), " ")
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() && it !in STOPWORDS }
            if (tokens.isEmpty()) {
                scores[s] = 0.0
                continue
            }
            var sum = 0.0
            for (t in tokens) {
                sum += (wordFreq[t] ?: 0).toDouble()
            }
            var score = sum / tokens.size
            // bonus for certain patterns
            if (s.contains("?")) score += 1.0
            val lower = s.lowercase()
            for (k in BONUS_KEYWORDS) {
                if (lower.contains(k)) score += 1.0
            }
            scores[s] = score
        }
        return scores
    }

    fun buildSummary(sentences: List<String>, scores: Map<String, Double>, maxSentences: Int = 3): String {
        val indexed = sentences.mapIndexed { idx, s -> idx to s }
        val top = indexed.sortedByDescending { scores[it.second] ?: 0.0 }
            .take(maxSentences)
            .sortedBy { it.first }
            .map { it.second }
        return top.joinToString(" ")
    }
}
