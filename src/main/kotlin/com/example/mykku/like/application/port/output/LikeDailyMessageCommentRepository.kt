package com.example.mykku.like.application.port.output

import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity

interface LikeDailyMessageCommentRepository {
    fun save(likeDailyMessageComment: LikeDailyMessageCommentEntity): LikeDailyMessageCommentEntity
    fun existsByMemberIdAndDailyMessageCommentId(memberPk: Long, dailyMessageCommentId: Long): Boolean
    fun deleteByMemberIdAndDailyMessageCommentId(memberPk: Long, dailyMessageCommentId: Long): Int
    fun findLikedIds(memberPk: Long, dailyMessageCommentIds: List<Long>): Set<Long>
    fun countByTargetIdIn(dailyMessageCommentIds: List<Long>): Map<Long, Int>
}
