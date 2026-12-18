package com.example.mykku.like.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.ChunkedIds
import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.like.domain.entity.LikeFeedEntity
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.member.exception.MemberException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
class LikeFeedRepositoryAdapter(
    private val likeFeedJpaRepository: LikeFeedJpaRepository,
    private val memberJpaRepository: MemberJpaRepository,
    private val feedJpaRepository: FeedJpaRepository
) : LikeFeedRepository {

    override fun save(likeFeed: LikeFeedEntity): LikeFeedEntity {
        val member = memberJpaRepository.findByIdOrNull(likeFeed.memberId)
            ?: throw MemberException.memberNotFound()
        // 피드 존재는 LikeFeedUseCaseImpl이 같은 트랜잭션에서 먼저 읽어 확인한다
        val feed = feedJpaRepository.getReferenceById(likeFeed.feedId)

        val jpaEntity = LikeFeedJpaEntity.fromDomain(likeFeed, member, feed)
        return likeFeedJpaRepository.save(jpaEntity).toDomain()
    }

    override fun existsByMemberIdAndFeedId(memberId: Long, feedId: Long): Boolean {
        return likeFeedJpaRepository.existsByMemberIdAndFeedId(memberId, feedId)
    }

    override fun deleteByMemberIdAndFeedId(memberId: Long, feedId: Long) {
        likeFeedJpaRepository.deleteByMemberIdAndFeedId(memberId, feedId)
    }

    override fun findLikedIds(memberId: Long, feedIds: List<Long>): Set<Long> {
        if (feedIds.isEmpty()) return emptySet()
        return likeFeedJpaRepository.findLikedFeedIds(memberId, feedIds).toSet()
    }

    override fun findIdsByFeedId(feedId: Long): List<Long> {
        return likeFeedJpaRepository.findIdsByFeedId(feedId)
    }

    override fun deleteAllByIdsExactly(ids: List<Long>) {
        ChunkedIds.deleteExactly(LikeFeedJpaEntity::class.java, ids) { likeFeedJpaRepository.bulkDeleteByIdIn(it) }
    }

    override fun countByFeedId(feedId: Long): Int {
        return likeFeedJpaRepository.countByFeedId(feedId).toInt()
    }

    override fun countByTargetIdIn(feedIds: List<Long>): Map<Long, Int> {
        if (feedIds.isEmpty()) return emptyMap()
        return likeFeedJpaRepository.countGroupedByFeedIdIn(feedIds).toCountMap()
    }
}
