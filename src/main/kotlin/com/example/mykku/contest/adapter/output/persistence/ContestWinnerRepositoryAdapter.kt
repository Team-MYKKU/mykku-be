package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.common.adapter.persistence.toCountMap
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.contest.domain.vo.ContestWinnerId
import com.example.mykku.contest.exception.ContestException
import org.slf4j.LoggerFactory
import org.springframework.dao.IncorrectResultSizeDataAccessException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

@Repository
class ContestWinnerRepositoryAdapter(
    private val contestWinnerJpaRepository: ContestWinnerJpaRepository,
    private val contestJpaRepository: ContestJpaRepository,
    private val contestParticipationJpaRepository: ContestParticipationJpaRepository
) : ContestWinnerRepository {

    override fun updateAcceptanceSpeech(id: ContestWinnerId, speech: String): ContestWinner {
        val jpaEntity = contestWinnerJpaRepository.findById(id.value)
            .orElseThrow { ContestException.contestWinnerNotFound() }
        jpaEntity.updateAcceptanceSpeech(speech)
        return jpaEntity.toDomain()
    }

    override fun saveAll(winners: List<ContestWinner>): List<ContestWinner> {
        if (winners.isEmpty()) return emptyList()

        val contestIds = winners.map { it.contestId.value }.distinct()
        val participationIds = winners.map { it.participationId.value }.distinct()

        val contestJpaEntities = contestJpaRepository.findAllById(contestIds)
        val contestMap = contestJpaEntities.associateBy { it.id }

        val participationJpaEntities = contestParticipationJpaRepository.findAllByIdIn(participationIds)
        val participationMap = participationJpaEntities.associateBy { it.id }

        val jpaEntities = winners.map { winner -> toJpaEntity(winner, contestMap, participationMap) }

        return contestWinnerJpaRepository.saveAll(jpaEntities).map { it.toDomain() }
    }

    private fun toJpaEntity(
        winner: ContestWinner,
        contestMap: Map<Long?, ContestJpaEntity>,
        participationMap: Map<Long?, ContestParticipationJpaEntity>
    ): ContestWinnerJpaEntity {
        val contestJpaEntity = contestMap[winner.contestId.value]
            ?: throw ContestException.contestNotFound()
        val participationJpaEntity = participationMap[winner.participationId.value]
            ?: throw ContestException.participationNotFound()
        return ContestWinnerJpaEntity.fromDomain(winner, contestJpaEntity, participationJpaEntity)
    }

    override fun findById(id: ContestWinnerId): ContestWinner? {
        return contestWinnerJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findByContestId(contestId: ContestId): List<ContestWinner> {
        return contestWinnerJpaRepository.findByContest_Id(contestId.value)
            .map { it.toDomain() }
    }

    override fun findByContestIdAndMemberId(contestId: ContestId, memberPk: Long): ContestWinner? {
        return findSingleWinner(contestId.value, memberPk)?.toDomain()
    }

    override fun findByContestIds(contestIds: List<ContestId>): List<ContestWinner> {
        if (contestIds.isEmpty()) return emptyList()

        return contestWinnerJpaRepository.findByContest_IdIn(contestIds.map { it.value })
            .map { it.toDomain() }
    }

    override fun findByMemberIdAndContestVisibilityIn(
        memberPk: Long,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestWinner> {
        return contestWinnerJpaRepository.findByMemberIdAndContestVisibilityIn(memberPk, visibilities, pageable)
            .map { it.toDomain() }
    }

    override fun findAllByMemberIdAndContestVisibilityIn(
        memberPk: Long,
        visibilities: Set<ContentVisibility>
    ): List<ContestWinner> {
        return contestWinnerJpaRepository.findAllByMemberIdAndContestVisibilityIn(memberPk, visibilities)
            .map { it.toDomain() }
    }

    override fun findByMemberIdAndContestIds(memberPk: Long, contestIds: List<ContestId>): List<ContestWinner> {
        if (contestIds.isEmpty()) return emptyList()

        return contestWinnerJpaRepository.findByMemberIdAndContestIdIn(memberPk, contestIds.map { it.value })
            .map { it.toDomain() }
    }

    override fun findByParticipationIds(participationIds: List<ContestParticipationId>): List<ContestWinner> {
        if (participationIds.isEmpty()) return emptyList()

        return contestWinnerJpaRepository.findByParticipation_IdIn(participationIds.map { it.value })
            .map { it.toDomain() }
    }

    override fun deleteAllByParticipationIds(participationIds: List<ContestParticipationId>) {
        if (participationIds.isEmpty()) return

        contestWinnerJpaRepository.deleteAllByParticipation_IdIn(participationIds.map { it.value })
    }

    override fun deleteAllByIds(ids: List<ContestWinnerId>) {
        contestWinnerJpaRepository.deleteAllById(ids.map { it.value })
    }

    override fun countByContestIds(contestIds: List<ContestId>): Map<Long, Int> {
        if (contestIds.isEmpty()) return emptyMap()
        return contestWinnerJpaRepository.countGroupedByContestIdIn(contestIds.map { it.value }).toCountMap()
    }

    private fun findSingleWinner(contestId: Long, memberPk: Long): ContestWinnerJpaEntity? {
        try {
            return contestWinnerJpaRepository.findByContestIdAndMemberId(contestId, memberPk)
        } catch (exception: IncorrectResultSizeDataAccessException) {
            log.warn(DUPLICATE_WINNER_ROWS, contestId, memberPk)
            throw exception
        }
    }

    companion object {
        private const val DUPLICATE_WINNER_ROWS =
            "같은 회원의 수상 행이 한 콘테스트에 여러 개라 수상 여부를 고를 수 없습니다: contestId={}, memberPk={}"
        private val log = LoggerFactory.getLogger(ContestWinnerRepositoryAdapter::class.java)
    }
}
