package com.example.mykku.notice.application.dto

import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeStatus
import java.time.LocalDateTime

data class AdminNoticeResult(
    val id: Long,
    val title: String,
    val content: String,
    val status: NoticeStatus,
    val isPinned: Boolean,
    val publishedAt: LocalDateTime?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    companion object {
        fun from(notice: Notice): AdminNoticeResult {
            return AdminNoticeResult(
                id = notice.id.value,
                title = notice.title,
                content = notice.content,
                status = notice.status,
                isPinned = notice.isPinned,
                publishedAt = notice.publishedAt,
                createdAt = notice.createdAt,
                updatedAt = notice.updatedAt
            )
        }
    }
}
