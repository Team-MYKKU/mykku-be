package com.example.mykku.notice.domain.entity

import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.domain.vo.NoticeStatus
import java.time.LocalDateTime

class Notice private constructor(
    val id: NoticeId,
    val title: String,
    val content: String,
    val isPinned: Boolean,
    val status: NoticeStatus,
    val publishedAt: LocalDateTime?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    companion object {
        const val TITLE_MAX_LENGTH = 100
        const val CONTENT_MAX_LENGTH = 10_000

        fun create(
            title: String,
            content: String,
            isPinned: Boolean,
            status: NoticeStatus,
            now: LocalDateTime
        ): Notice {
            val publishedAt = if (status == NoticeStatus.PUBLISHED) now else null
            return Notice(NoticeId(0L), title, content, isPinned, status, publishedAt, now, now)
        }

        fun reconstitute(
            id: NoticeId,
            title: String,
            content: String,
            isPinned: Boolean,
            status: NoticeStatus,
            publishedAt: LocalDateTime?,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime
        ): Notice {
            return Notice(id, title, content, isPinned, status, publishedAt, createdAt, updatedAt)
        }
    }
}
