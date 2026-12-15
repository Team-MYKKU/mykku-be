package com.example.mykku.admin.dto.notice

import com.example.mykku.notice.application.dto.AdminNoticeResult
import com.example.mykku.notice.domain.vo.NoticeStatus
import java.time.LocalDateTime

data class AdminNoticeResponse(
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
        fun from(result: AdminNoticeResult): AdminNoticeResponse {
            return AdminNoticeResponse(
                id = result.id,
                title = result.title,
                content = result.content,
                status = result.status,
                isPinned = result.isPinned,
                publishedAt = result.publishedAt,
                createdAt = result.createdAt,
                updatedAt = result.updatedAt
            )
        }
    }
}
