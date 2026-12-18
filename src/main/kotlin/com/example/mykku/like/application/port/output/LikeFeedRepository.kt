package com.example.mykku.like.application.port.output

import com.example.mykku.like.domain.entity.LikeFeedEntity

interface LikeFeedRepository {
    fun save(likeFeed: LikeFeedEntity): LikeFeedEntity
    fun existsByMemberIdAndFeedId(memberId: Long, feedId: Long): Boolean
    fun deleteByMemberIdAndFeedId(memberId: Long, feedId: Long)
    fun findLikedIds(memberId: Long, feedIds: List<Long>): Set<Long>
    fun findIdsByFeedId(feedId: Long): List<Long>
    fun deleteAllByIdsExactly(ids: List<Long>)
    fun countByFeedId(feedId: Long): Int
    fun countByTargetIdIn(feedIds: List<Long>): Map<Long, Int>
}
