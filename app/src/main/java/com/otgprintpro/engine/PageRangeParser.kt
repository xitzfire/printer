package com.otgprintpro.engine

object PageRangeParser {
    sealed class Result {
        data class Success(val pages: List<Int>) : Result()
        data class Error(val message: String) : Result()
    }

    fun parse(rangeText: String, totalPages: Int): Result {
        if (totalPages < 1) return Result.Error("Document has no pages.")
        val trimmed = rangeText.trim()
        if (trimmed.isEmpty()) return Result.Error("Enter at least one page or range (e.g. 1-3, 5).")

        val pages = sortedSetOf<Int>()
        for (rawToken in trimmed.split(',')) {
            val token = rawToken.trim()
            if (token.isEmpty()) continue
            if (token.all { it.isDigit() }) {
                val p = token.toInt()
                if (p !in 1..totalPages) return Result.Error("Page $p is outside 1..$totalPages.")
                pages += p
            } else {
                val match = Regex("^(\\d+)\\s*[–-]\\s*(\\d+)$").matchEntire(token)
                    ?: return Result.Error("Invalid syntax '$token'. Use formats like 1-3, 5.")
                val start = match.groupValues[1].toInt()
                val end = match.groupValues[2].toInt()
                if (start !in 1..totalPages || end !in 1..totalPages) {
                    return Result.Error("Range $start-$end exceeds document length (1..$totalPages).")
                }
                if (start > end) return Result.Error("Range start ($start) cannot exceed end ($end).")
                for (p in start..end) pages += p
            }
        }
        return Result.Success(pages.toList())
    }

    fun expandCopies(pages: List<Int>, copies: Int, collated: Boolean): List<Int> {
        val safeCopies = copies.coerceIn(1, 99)
        return if (collated) {
            List(safeCopies) { pages }.flatten()
        } else {
            pages.flatMap { p -> List(safeCopies) { p } }
        }
    }
}
