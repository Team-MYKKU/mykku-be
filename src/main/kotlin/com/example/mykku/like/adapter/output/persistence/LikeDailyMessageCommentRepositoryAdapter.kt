package com.example.mykku.like.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeDailyMessageCommentJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeDailyMessageCommentJpaRepository
import com.example.mykku.like.application.port.output.LikeDailyMessageCommentRepository
import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.member.exception.MemberException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
class LikeDailyMessageCommentRepositoryAdapter(
    private val likeDailyMessageCommentJpaRepository: LikeDailyMessageCommentJpaRepository,
    private val memberJpaRepository: MemberJpaRepository,
    private val dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository
) : LikeDailyMessageCommentRepository {

    override fun save(likeDailyMessageComment: LikeDailyMessageCommentEntity): LikeDailyMessageCommentEntity {
        val member = memberJpaRepository.findByIdOrNull(likeDailyMessageComment.memberPk)
            ?: throw MemberException.memberNotFound()
        // 댓글 존재는 LikeDailyMessageCommentUseCaseImpl이 같은 트랜잭션에서 먼저 읽어 확인한다
        val dailyMessageComment =
            dailyMessageCommentJpaRepository.getReferenceById(likeDailyMessageComment.dailyMessageCommentId)

        val jpaEntity =
            LikeDailyMessageCommentJpaEntity.fromDomain(likeDailyMessageComment, member, dailyMessageComment)
        return likeDailyMessageCommentJpaRepository.save(jpaEntity).toDomain()
    }

    override fun existsByMemberIdAndDailyMessageCommentId(memberPk: Long, dailyMessageCommentId: Long): Boolean {
        return likeDailyMessageCommentJpaRepository
            .existsByMemberIdAndDailyMessageCommentId(memberPk, dailyMessageCommentId)
    }

    override fun deleteByMemberIdAndDailyMessageCommentId(memberPk: Long, dailyMessageCommentId: Long): Int {
        return likeDailyMessageCommentJpaRepository
            .bulkDeleteByMemberIdAndDailyMessageCommentId(memberPk, dailyMessageCommentId)
    }

    override fun findLikedIds(memberPk: Long, dailyMessageCommentIds: List<Long>): Set<Long> {
        if (dailyMessageCommentIds.isEmpty()) return emptySet()
        return likeDailyMessageCommentJpaRepository
            .findLikedDailyMessageCommentIds(memberPk, dailyMessageCommentIds)
            .toSet()
    }

    override fun countByTargetIdIn(dailyMessageCommentIds: List<Long>): Map<Long, Int> {
        if (dailyMessageCommentIds.isEmpty()) return emptyMap()
        return likeDailyMessageCommentJpaRepository
            .countGroupedByDailyMessageCommentIdIn(dailyMessageCommentIds)
            .toCountMap()
    }
}
