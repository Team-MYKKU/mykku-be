package com.example.mykku.feed.application.port.output

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface FeedCommentRepository {
    fun save(feedComment: FeedComment): FeedComment
    fun update(feedComment: FeedComment): FeedComment
    fun findById(id: FeedCommentId): FeedComment?
    fun findByIdOrThrow(id: FeedCommentId): FeedComment
    fun findBoardVisibilityByCommentId(id: FeedCommentId): ContentVisibility?
    fun findByFeedIdAndParentCommentIsNull(
        feedId: FeedId,
        excludedMemberPks: Set<Long>,
        pageable: Pageable
    ): Page<FeedComment>
    fun findFirstCommentsByFeedIds(feedIds: List<FeedId>, excludedMemberPks: Set<Long>): Map<Long, FeedComment>
    fun findByParentCommentIds(parentCommentIds: List<FeedCommentId>): List<FeedComment>
    fun countByFeedId(feedId: FeedId, excludedMemberPks: Set<Long>): Long
    fun countByFeedIdIn(feedIds: List<FeedId>, excludedMemberPks: Set<Long>): Map<Long, Int>
    fun findAllByFeedId(feedId: FeedId): List<FeedComment>
    fun delete(feedComment: FeedComment)
    fun deleteAllByIds(ids: List<FeedCommentId>)
    fun deleteAllRepliesFirst(comments: List<FeedComment>)
}
