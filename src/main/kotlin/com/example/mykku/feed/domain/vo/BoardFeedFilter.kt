package com.example.mykku.feed.domain.vo

import java.time.LocalDateTime

data class BoardFeedFilter private constructor(
    val createdBefore: LocalDateTime?,
    val titleKeyword: String?
) {
    val isEmpty: Boolean
        get() = createdBefore == null && titleKeyword == null

    companion object {
        val NONE = BoardFeedFilter(null, null)

        fun of(createdBefore: LocalDateTime?, keyword: String?): BoardFeedFilter {
            val titleKeyword = keyword?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            return BoardFeedFilter(createdBefore, titleKeyword)
        }
    }
}
