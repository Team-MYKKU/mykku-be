package com.example.mykku.notice.adapter.input.web

import com.example.mykku.notice.application.dto.NoticeDetailResult
import com.example.mykku.notice.application.dto.NoticeSummaryResult
import com.example.mykku.notice.application.dto.PagedNoticesResult
import java.time.LocalDateTime

data class NoticeListResponse(
    val id: Long,
    val title: String,
    val isPinned: Boolean,
    val publishedAt: LocalDateTime
) {
    companion object {
        fun from(result: NoticeSummaryResult): NoticeListResponse {
            return NoticeListResponse(
                id = result.id,
                title = result.title,
                isPinned = result.isPinned,
                publishedAt = result.publishedAt
            )
        }
    }
}

data class PagedNoticesResponse(
    val content: List<NoticeListResponse>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val isLast: Boolean
) {
    companion object {
        fun from(result: PagedNoticesResult): PagedNoticesResponse {
            return PagedNoticesResponse(
                content = result.content.map { NoticeListResponse.from(it) },
                page = result.page,
                size = result.size,
                totalElements = result.totalElements,
                totalPages = result.totalPages,
                isLast = result.isLast
            )
        }
    }
}

data class NoticeDetailResponse(
    val id: Long,
    val title: String,
    val content: String,
    val isPinned: Boolean,
    val publishedAt: LocalDateTime
) {
    companion object {
        fun from(result: NoticeDetailResult): NoticeDetailResponse {
            return NoticeDetailResponse(
                id = result.id,
                title = result.title,
                content = result.content,
                isPinned = result.isPinned,
                publishedAt = result.publishedAt
            )
        }
    }
}
