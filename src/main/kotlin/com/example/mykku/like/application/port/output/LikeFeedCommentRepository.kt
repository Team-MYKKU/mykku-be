package com.example.mykku.like.application.port.output

import com.example.mykku.like.domain.entity.LikeFeedCommentEntity

interface LikeFeedCommentRepository {
    fun save(likeFeedComment: LikeFeedCommentEntity): LikeFeedCommentEntity
    fun existsByMemberIdAndFeedCommentId(memberPk: Long, feedCommentId: Long): Boolean
    fun deleteByMemberIdAndFeedCommentId(memberPk: Long, feedCommentId: Long): Int
    fun deleteAllByFeedCommentIdIn(feedCommentIds: List<Long>)
    fun findIdsByFeedId(feedId: Long): List<Long>
    fun deleteAllByIdsIfPresent(ids: List<Long>)
    fun countByTargetIdIn(feedCommentIds: List<Long>): Map<Long, Int>
    fun findLikedIds(memberPk: Long, feedCommentIds: List<Long>): Set<Long>
}
