package com.example.mykku.feed.domain.vo

import java.time.LocalDateTime
import java.util.Objects

class BoardFeedFilter private constructor(
    val createdBefore: LocalDateTime?,
    val titleKeyword: String?
) {
    val isEmpty: Boolean
        get() = createdBefore == null && titleKeyword == null

    override fun equals(other: Any?): Boolean =
        other is BoardFeedFilter && createdBefore == other.createdBefore && titleKeyword == other.titleKeyword

    override fun hashCode(): Int = Objects.hash(createdBefore, titleKeyword)

    companion object {
        fun of(createdBefore: LocalDateTime?, keyword: String?): BoardFeedFilter {
            val titleKeyword = keyword?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            return BoardFeedFilter(createdBefore, titleKeyword)
        }
    }
}
