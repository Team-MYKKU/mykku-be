package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.member.exception.MemberException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

@Repository
class ContestParticipationRepositoryAdapter(
    private val contestParticipationJpaRepository: ContestParticipationJpaRepository,
    private val contestJpaRepository: ContestJpaRepository,
    private val memberJpaRepository: MemberJpaRepository,
    private val feedJpaRepository: FeedJpaRepository
) : ContestParticipationRepository {

    override fun save(participation: ContestParticipation): ContestParticipation {
        val contestJpaEntity = contestJpaRepository.findById(participation.contestId.value)
            .orElseThrow { ContestException.contestNotFound() }
        val memberJpaEntity = memberJpaRepository.findById(participation.memberPk!!)
            .orElseThrow { MemberException.memberNotFound() }
        val feedJpaEntity = feedJpaRepository.findById(participation.feedId)
            .orElseThrow { FeedException.feedNotFound() }

        val jpaEntity = ContestParticipationJpaEntity.fromDomain(
            participation,
            contestJpaEntity,
            memberJpaEntity,
            feedJpaEntity
        )
        return contestParticipationJpaRepository.save(jpaEntity).toDomain()
    }

    override fun findById(id: ContestParticipationId): ContestParticipation? {
        return contestParticipationJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findAllByIdIn(ids: List<ContestParticipationId>): List<ContestParticipation> {
        if (ids.isEmpty()) return emptyList()

        return contestParticipationJpaRepository.findAllByIdIn(ids.map { it.value })
            .map { it.toDomain() }
    }

    override fun findByContestId(contestId: ContestId, pageable: Pageable): Page<ContestParticipation> {
        return contestParticipationJpaRepository.findByContest_Id(contestId.value, pageable)
            .map { it.toDomain() }
    }

    override fun findByFeedId(feedId: Long): List<ContestParticipation> {
        return contestParticipationJpaRepository.findByFeed_Id(feedId)
            .map { it.toDomain() }
    }

    override fun findContestsByMemberIdAndVisibilityIn(
        memberPk: Long,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<Contest> {
        return contestParticipationJpaRepository.findContestsByMemberIdAndVisibilityIn(memberPk, visibilities, pageable)
            .map { it.toDomain() }
    }

    override fun existsByMemberIdAndContestIdAndFeedId(memberPk: Long, contestId: ContestId, feedId: Long): Boolean {
        return contestParticipationJpaRepository.existsByMember_IdAndContest_IdAndFeed_Id(
            memberPk,
            contestId.value,
            feedId
        )
    }

    override fun deleteAllByIds(ids: List<ContestParticipationId>) {
        contestParticipationJpaRepository.deleteAllById(ids.map { it.value })
    }

    override fun countByContestIds(contestIds: List<ContestId>): Map<Long, Int> {
        if (contestIds.isEmpty()) return emptyMap()
        return contestParticipationJpaRepository.countGroupedByContestIdIn(contestIds.map { it.value }).toCountMap()
    }
}
