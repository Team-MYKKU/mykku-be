package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestListFilter
import com.example.mykku.contest.domain.vo.ContestSortType
import com.example.mykku.contest.domain.vo.ContestStatusType
import java.time.LocalDateTime
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
class ContestRepositoryAdapter(
    private val contestJpaRepository: ContestJpaRepository
) : ContestRepository {

    override fun save(contest: Contest): Contest {
        if (contest.id.value == 0L) {
            return contestJpaRepository.save(ContestJpaEntity.fromDomain(contest)).toDomain()
        }
        val jpaEntity = contestJpaRepository.findByIdOrNull(contest.id.value)
            ?: throw IllegalStateException("수정할 콘테스트 행이 없습니다: ${contest.id.value}")
        jpaEntity.updateFromDomain(contest)
        return contestJpaRepository.save(jpaEntity).toDomain()
    }

    override fun findById(id: ContestId): Contest? {
        return contestJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findAllByIds(ids: List<ContestId>): List<Contest> {
        if (ids.isEmpty()) return emptyList()
        return contestJpaRepository.findAllById(ids.map { it.value })
            .map { it.toDomain() }
    }

    override fun findByStatus(status: ContestStatusType): List<Contest> {
        return contestJpaRepository.findByStatus(status)
            .map { it.toDomain() }
    }

    override fun findByStatusAndExpiredAtAfter(status: ContestStatusType, dateTime: LocalDateTime): List<Contest> {
        return contestJpaRepository.findByStatusAndExpiredAtAfter(status, dateTime)
            .map { it.toDomain() }
    }

    override fun findWithPagination(
        filter: ContestListFilter,
        sortType: ContestSortType,
        pageable: Pageable,
        currentTime: LocalDateTime
    ): Page<Contest> {
        val page = when (filter) {
            ContestListFilter.ALL -> contestJpaRepository.findAllByOrderByCreatedAtDesc(pageable)
            ContestListFilter.ACTIVE -> findActiveContests(sortType, currentTime, pageable)
            ContestListFilter.EXPIRED ->
                contestJpaRepository.findByExpiredAtLessThanEqualOrderByCreatedAtDesc(currentTime, pageable)
            ContestListFilter.PENDING_SELECTION -> contestJpaRepository
                .findByExpiredAtLessThanEqualAndStatusNotOrderByCreatedAtDesc(currentTime, WINNER_SELECTED, pageable)
            ContestListFilter.WINNER_SELECTED ->
                contestJpaRepository.findByStatusOrderByCreatedAtDesc(WINNER_SELECTED, pageable)
        }
        return page.map { it.toDomain() }
    }

    private fun findActiveContests(
        sortType: ContestSortType,
        currentTime: LocalDateTime,
        pageable: Pageable
    ): Page<ContestJpaEntity> {
        return when (sortType) {
            ContestSortType.LATEST, ContestSortType.POPULAR ->
                contestJpaRepository.findByExpiredAtAfterOrderByCreatedAtDesc(currentTime, pageable)
            ContestSortType.OLDEST ->
                contestJpaRepository.findByExpiredAtAfterOrderByCreatedAtAsc(currentTime, pageable)
        }
    }

    override fun deleteById(id: ContestId) {
        contestJpaRepository.deleteContestById(id.value)
    }

    companion object {
        private val WINNER_SELECTED = ContestStatusType.WINNER_SELECTED
    }
}
