package com.example.mykku.like.application.port.output

import com.example.mykku.like.domain.entity.LikeFeedEntity

interface LikeFeedRepository {
    fun save(likeFeed: LikeFeedEntity): LikeFeedEntity
    fun existsByMemberIdAndFeedId(memberPk: Long, feedId: Long): Boolean
    fun deleteByMemberIdAndFeedId(memberPk: Long, feedId: Long): Int
    fun findLikedIds(memberPk: Long, feedIds: List<Long>): Set<Long>
    fun findIdsByFeedId(feedId: Long): List<Long>
    fun deleteAllByIdsIfPresent(ids: List<Long>)
    fun countByFeedId(feedId: Long): Int
    fun countByTargetIdIn(feedIds: List<Long>): Map<Long, Int>
}
