package com.example.mykku.feed.application.dto

import com.example.mykku.board.domain.entity.Board
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.BoardFeedFilter
import com.example.mykku.member.domain.entity.Member
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import java.time.LocalDateTime

data class ListAdminBoardFeedsQuery(
    val boardId: Long,
    val filter: BoardFeedFilter,
    val pageable: Pageable
)

data class GetAdminBoardFeedQuery(
    val boardId: Long,
    val feedId: Long
)

data class AdminBoardFeedCountResult(
    val count: Long,
    val maxFeedId: Long?
)

data class AdminFeedListItem(
    val id: Long,
    val title: String,
    val authorNickname: String?,
    val authorWithdrawn: Boolean,
    val createdAt: LocalDateTime,
    val likeCount: Int,
    val commentCount: Int,
    val imageCount: Int
)

data class AdminPinnedFeedResult(
    val id: Long,
    val title: String
) {
    companion object {
        fun of(feed: Feed?): AdminPinnedFeedResult? =
            feed?.let { AdminPinnedFeedResult(it.requireId().value, it.title) }
    }
}

data class AdminBoardFeedPageResult(
    val boardId: Long,
    val boardTitle: String,
    val content: List<AdminFeedListItem>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val isLast: Boolean,
    val pinnedFeed: AdminPinnedFeedResult?
) {
    companion object {
        fun of(board: Board, page: Page<AdminFeedListItem>, pinnedFeed: Feed?): AdminBoardFeedPageResult =
            AdminBoardFeedPageResult(
                boardId = board.id.value,
                boardTitle = board.title,
                content = page.content,
                page = page.number,
                size = page.size,
                totalElements = page.totalElements,
                totalPages = page.totalPages,
                isLast = page.isLast,
                pinnedFeed = AdminPinnedFeedResult.of(pinnedFeed)
            )
    }
}

data class AdminFeedAuthorResult(
    val memberId: String?,
    val nickname: String?,
    val withdrawn: Boolean
) {
    companion object {
        private val WITHDRAWN = AdminFeedAuthorResult(memberId = null, nickname = null, withdrawn = true)

        fun of(member: Member?): AdminFeedAuthorResult =
            member?.let { AdminFeedAuthorResult(it.memberId, it.nickname, withdrawn = false) } ?: WITHDRAWN
    }
}

data class AdminFeedCommentResult(
    val id: Long,
    val depth: Int,
    val descendantCount: Int,
    val content: String,
    val author: AdminFeedAuthorResult,
    val likeCount: Int,
    val createdAt: LocalDateTime
)

data class AdminFeedImageResult(
    val id: Long,
    val url: String
)

data class AdminFeedEditBoard(
    val id: Long,
    val title: String
)

data class AdminFeedEditResult(
    val id: Long,
    val board: AdminFeedEditBoard,
    val title: String,
    val content: String,
    val tags: List<String>,
    val images: List<AdminFeedImageResult>,
    val authorPk: Long?
)

data class AdminFeedDetailResult(
    val id: Long,
    val boardId: Long,
    val boardTitle: String,
    val title: String,
    val content: String,
    val images: List<AdminFeedImageResult>,
    val tags: List<String>,
    val author: AdminFeedAuthorResult,
    val authorPk: Long?,
    val createdAt: LocalDateTime,
    val likeCount: Int,
    val commentCount: Int,
    val comments: List<AdminFeedCommentResult>,
    val boardPinnedFeed: AdminPinnedFeedResult?
) {
    val imageUrls: List<String>
        get() = images.map { it.url }

    val pinned: Boolean
        get() = boardPinnedFeed?.id == id
}
