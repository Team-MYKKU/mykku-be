package com.example.mykku.notice.application.dto

import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeStatus
import org.springframework.data.domain.Page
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

data class AdminNoticeSummaryResult(
    val id: Long,
    val title: String,
    val status: NoticeStatus,
    val isPinned: Boolean,
    val publishedAt: LocalDateTime?,
    val createdAt: LocalDateTime
) {
    companion object {
        fun from(notice: Notice): AdminNoticeSummaryResult {
            return AdminNoticeSummaryResult(
                id = notice.id.value,
                title = notice.title,
                status = notice.status,
                isPinned = notice.isPinned,
                publishedAt = notice.publishedAt,
                createdAt = notice.createdAt
            )
        }
    }
}

data class AdminNoticePageResult(
    val content: List<AdminNoticeSummaryResult>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val isLast: Boolean
) {
    companion object {
        fun of(page: Page<Notice>): AdminNoticePageResult {
            return AdminNoticePageResult(
                content = page.content.map(AdminNoticeSummaryResult::from),
                page = page.number,
                size = page.size,
                totalElements = page.totalElements,
                totalPages = page.totalPages,
                isLast = page.isLast
            )
        }
    }
}

data class AdminNoticeListResult(
    val notices: AdminNoticePageResult,
    val visiblePinnedCount: Long
)
