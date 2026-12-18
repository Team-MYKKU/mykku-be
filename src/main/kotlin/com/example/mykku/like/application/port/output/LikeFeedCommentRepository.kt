package com.example.mykku.like.application.port.output

import com.example.mykku.like.domain.entity.LikeFeedCommentEntity

interface LikeFeedCommentRepository {
    fun save(likeFeedComment: LikeFeedCommentEntity): LikeFeedCommentEntity
    fun existsByMemberIdAndFeedCommentId(memberId: Long, feedCommentId: Long): Boolean
    fun deleteByMemberIdAndFeedCommentId(memberId: Long, feedCommentId: Long)
    fun deleteAllByFeedCommentIdIn(feedCommentIds: List<Long>)
    fun findIdsByFeedId(feedId: Long): List<Long>
    fun deleteAllByIdsExactly(ids: List<Long>)
    fun countByTargetIdIn(feedCommentIds: List<Long>): Map<Long, Int>
    fun findLikedIds(memberId: Long, feedCommentIds: List<Long>): Set<Long>
}
