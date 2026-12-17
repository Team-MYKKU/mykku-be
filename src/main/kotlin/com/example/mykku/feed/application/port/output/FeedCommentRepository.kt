package com.example.mykku.feed.application.port.output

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
    fun findByFeedIdAndParentCommentIsNull(
        feedId: FeedId,
        excludedMemberIds: Set<Long>,
        pageable: Pageable
    ): Page<FeedComment>
    fun findFirstCommentsByFeedIds(feedIds: List<FeedId>, excludedMemberIds: Set<Long>): Map<Long, FeedComment>
    fun findByParentCommentIds(parentCommentIds: List<FeedCommentId>): List<FeedComment>
    fun countByFeedId(feedId: FeedId, excludedMemberIds: Set<Long>): Long
    fun countByFeedIdIn(feedIds: List<FeedId>, excludedMemberIds: Set<Long>): Map<Long, Int>
    fun findIdsByFeedId(feedId: FeedId): List<Long>
    fun findAllByFeedId(feedId: FeedId): List<FeedComment>
    fun delete(feedComment: FeedComment)
    fun deleteAllByIds(ids: List<FeedCommentId>)
    fun deleteAllByFeedId(feedId: FeedId)
}
