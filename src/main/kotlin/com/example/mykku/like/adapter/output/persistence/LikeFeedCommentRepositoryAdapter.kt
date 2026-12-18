package com.example.mykku.like.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.ChunkedIds
import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedCommentJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedCommentJpaRepository
import com.example.mykku.like.application.port.output.LikeFeedCommentRepository
import com.example.mykku.like.domain.entity.LikeFeedCommentEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.member.exception.MemberException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
class LikeFeedCommentRepositoryAdapter(
    private val likeFeedCommentJpaRepository: LikeFeedCommentJpaRepository,
    private val memberJpaRepository: MemberJpaRepository,
    private val feedCommentJpaRepository: FeedCommentJpaRepository
) : LikeFeedCommentRepository {

    override fun save(likeFeedComment: LikeFeedCommentEntity): LikeFeedCommentEntity {
        val member = memberJpaRepository.findByIdOrNull(likeFeedComment.memberId)
            ?: throw MemberException.memberNotFound()
        // 댓글 존재는 LikeFeedCommentUseCaseImpl이 같은 트랜잭션에서 먼저 읽어 확인한다
        val feedComment = feedCommentJpaRepository.getReferenceById(likeFeedComment.feedCommentId)

        val jpaEntity = LikeFeedCommentJpaEntity.fromDomain(likeFeedComment, member, feedComment)
        return likeFeedCommentJpaRepository.save(jpaEntity).toDomain()
    }

    override fun existsByMemberIdAndFeedCommentId(memberId: Long, feedCommentId: Long): Boolean {
        return likeFeedCommentJpaRepository.existsByMemberIdAndFeedCommentId(memberId, feedCommentId)
    }

    override fun deleteByMemberIdAndFeedCommentId(memberId: Long, feedCommentId: Long) {
        likeFeedCommentJpaRepository.deleteByMemberIdAndFeedCommentId(memberId, feedCommentId)
    }

    override fun deleteAllByFeedCommentIdIn(feedCommentIds: List<Long>) {
        if (feedCommentIds.isEmpty()) return
        likeFeedCommentJpaRepository.deleteAllByFeedCommentIdIn(feedCommentIds)
    }

    override fun findIdsByFeedId(feedId: Long): List<Long> {
        return likeFeedCommentJpaRepository.findIdsByFeedId(feedId)
    }

    override fun deleteAllByIdsExactly(ids: List<Long>) {
        ChunkedIds.deleteExactly(LikeFeedCommentJpaEntity::class.java, ids) {
            likeFeedCommentJpaRepository.bulkDeleteByIdIn(it)
        }
    }

    override fun countByTargetIdIn(feedCommentIds: List<Long>): Map<Long, Int> {
        if (feedCommentIds.isEmpty()) return emptyMap()
        return likeFeedCommentJpaRepository.countGroupedByFeedCommentIdIn(feedCommentIds).toCountMap()
    }

    override fun findLikedIds(memberId: Long, feedCommentIds: List<Long>): Set<Long> {
        if (feedCommentIds.isEmpty()) return emptySet()
        return likeFeedCommentJpaRepository.findLikedFeedCommentIds(memberId, feedCommentIds).toSet()
    }
}
