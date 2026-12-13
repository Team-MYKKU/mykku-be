package com.example.mykku.feed.adapter.input.web.dto

import com.example.mykku.feed.application.dto.AuthorResult
import com.example.mykku.feed.application.dto.FeedResult
import com.example.mykku.feed.application.dto.PagedFeedsResult
import com.example.mykku.role.adapter.input.web.RoleResponse
import java.time.LocalDateTime

data class PagedFeedsResponse(
    val feeds: List<FeedResponse>,
    val currentPage: Int,
    val totalPages: Int,
    val totalElements: Long,
    val size: Int,
    val hasNext: Boolean,
    val hasPrevious: Boolean
) {
    companion object {
        fun from(result: PagedFeedsResult): PagedFeedsResponse = PagedFeedsResponse(
            feeds = result.feeds.map { FeedResponse.from(it) },
            currentPage = result.currentPage,
            totalPages = result.totalPages,
            totalElements = result.totalElements,
            size = result.size,
            hasNext = result.hasNext,
            hasPrevious = result.hasPrevious
        )
    }
}

data class FeedResponse(
    val id: Long,
    val author: AuthorResponse?,
    val board: String,
    val createdAt: LocalDateTime,
    val title: String,
    val content: String,
    val images: List<FeedImageResponse>,
    val tags: List<TagResponse>,
    val likeCount: Int,
    val isLiked: Boolean,
    val commentCount: Int,
    val comment: CommentPreviewResponse
) {
    companion object {
        fun from(feedResult: FeedResult): FeedResponse = FeedResponse(
            id = feedResult.id,
            author = feedResult.author?.let(::authorOf),
            board = feedResult.board,
            createdAt = feedResult.createdAt,
            title = feedResult.title,
            content = feedResult.content,
            images = feedResult.images.map { FeedImageResponse(it.id, it.url, it.width, it.height) },
            tags = feedResult.tags.map { TagResponse(it.title, it.isContest) },
            likeCount = feedResult.likeCount,
            isLiked = feedResult.isLiked,
            commentCount = feedResult.commentCount,
            comment = CommentPreviewResponse(feedResult.comment.profileImage, feedResult.comment.content)
        )

        private fun authorOf(author: AuthorResult): AuthorResponse = AuthorResponse(
            memberId = author.memberId,
            nickname = author.nickname,
            profileImage = author.profileImage,
            role = author.role?.let { RoleResponse(it.id, it.name, it.description) }
        )
    }
}

data class CommentPreviewResponse(
    val profileImage: String?,
    val content: String
)
