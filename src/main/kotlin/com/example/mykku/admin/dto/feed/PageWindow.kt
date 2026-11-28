package com.example.mykku.admin.dto.feed

data class PageWindow(
    val start: Int,
    val end: Int
) {
    companion object {
        private const val RADIUS = 5L

        fun around(page: Int, totalPages: Int): PageWindow {
            val last = (totalPages - 1).coerceAtLeast(0).toLong()
            val current = page.toLong().coerceIn(0, last)
            val start = (current - RADIUS).coerceAtLeast(0)
            val end = (current + RADIUS).coerceAtMost(last)
            return PageWindow(start.toInt(), end.toInt())
        }
    }
}
