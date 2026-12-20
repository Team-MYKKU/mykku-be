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
)

data class AdminNoticePageResult(
    val content: List<AdminNoticeSummaryResult>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val isLast: Boolean
) {
    companion object {
        fun of(page: Page<AdminNoticeSummaryResult>): AdminNoticePageResult {
            return AdminNoticePageResult(
                content = page.content,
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

data class NoticeSummaryResult(
    val id: Long,
    val title: String,
    val isPinned: Boolean,
    val publishedAt: LocalDateTime
)

data class PagedNoticesResult(
    val content: List<NoticeSummaryResult>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val isLast: Boolean
) {
    companion object {
        fun of(page: Page<NoticeSummaryResult>): PagedNoticesResult {
            return PagedNoticesResult(
                content = page.content,
                page = page.number,
                size = page.size,
                totalElements = page.totalElements,
                totalPages = page.totalPages,
                // PageImpl.isLast는 number + 1을 Int로 더해 page = Int.MAX_VALUE에서 음수로 넘어간다.
                isLast = page.number.toLong() + 1 >= page.totalPages
            )
        }
    }
}

data class NoticeDetailResult(
    val id: Long,
    val title: String,
    val content: String,
    val isPinned: Boolean,
    val publishedAt: LocalDateTime
) {
    companion object {
        fun from(notice: Notice): NoticeDetailResult {
            return NoticeDetailResult(
                id = notice.id.value,
                title = notice.title,
                content = notice.content,
                isPinned = notice.isPinned,
                publishedAt = displayedPublishedAt(notice)
            )
        }

        private fun displayedPublishedAt(notice: Notice): LocalDateTime {
            if (notice.status == NoticeStatus.TESTER_ONLY) return notice.publishedAt ?: notice.createdAt
            return checkNotNull(notice.publishedAt) { "보이는 공지는 게시 시각이 있어야 합니다: ${notice.id}" }
        }
    }
}
