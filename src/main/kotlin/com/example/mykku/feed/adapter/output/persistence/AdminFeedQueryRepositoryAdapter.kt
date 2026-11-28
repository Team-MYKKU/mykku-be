package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.feed.application.dto.AdminFeedListItem
import com.example.mykku.feed.application.port.output.AdminFeedQueryRepository
import com.example.mykku.feed.domain.vo.BoardFeedFilter
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

@Repository
class AdminFeedQueryRepositoryAdapter(
    private val adminFeedQueryJpaRepository: AdminFeedQueryJpaRepository
) : AdminFeedQueryRepository {

    override fun findPage(boardId: Long, filter: BoardFeedFilter, pageable: Pageable): Page<AdminFeedListItem> {
        return adminFeedQueryJpaRepository.findPage(boardId, filter.createdBefore, filter.titleKeyword, pageable)
            .map { it.toListItem() }
    }

    override fun count(boardId: Long, filter: BoardFeedFilter): Long {
        return adminFeedQueryJpaRepository.count(boardId, filter.createdBefore, filter.titleKeyword)
    }

    override fun findNewestIds(boardId: Long, filter: BoardFeedFilter, limit: Int): List<FeedId> {
        val firstPage = PageRequest.of(0, limit)
        return adminFeedQueryJpaRepository.findIds(boardId, filter.createdBefore, filter.titleKeyword, firstPage)
            .map { FeedId.of(it) }
    }

    private fun AdminFeedRow.toListItem(): AdminFeedListItem = AdminFeedListItem(
        id = getId(),
        title = getTitle(),
        authorNickname = getAuthorNickname(),
        authorWithdrawn = getAuthorPk() == null,
        createdAt = getCreatedAt(),
        likeCount = getLikeCount().toInt(),
        commentCount = getCommentCount().toInt(),
        imageCount = getImageCount().toInt()
    )
}
