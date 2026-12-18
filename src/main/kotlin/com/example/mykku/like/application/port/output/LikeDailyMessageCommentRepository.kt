package com.example.mykku.like.application.port.output

import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity

interface LikeDailyMessageCommentRepository {
    fun save(likeDailyMessageComment: LikeDailyMessageCommentEntity): LikeDailyMessageCommentEntity
    fun existsByMemberIdAndDailyMessageCommentId(memberId: Long, dailyMessageCommentId: Long): Boolean
    fun deleteByMemberIdAndDailyMessageCommentId(memberId: Long, dailyMessageCommentId: Long)
    fun findLikedIds(memberId: Long, dailyMessageCommentIds: List<Long>): Set<Long>
    fun countByTargetIdIn(dailyMessageCommentIds: List<Long>): Map<Long, Int>
}
