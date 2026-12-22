package com.example.mykku.contest.adapter.output.persistence

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestListFilter
import com.example.mykku.contest.domain.vo.ContestSortType
import com.example.mykku.contest.domain.vo.ContestStatusType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository
import java.time.Clock
import java.time.LocalDateTime

@Repository
class ContestRepositoryAdapter(
    private val clock: Clock,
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

    override fun findByIdForUpdate(id: ContestId): Contest? {
        return contestJpaRepository.findByIdForUpdate(id.value)?.toDomain()
    }

    override fun findAllByIds(ids: List<ContestId>): List<Contest> {
        if (ids.isEmpty()) return emptyList()
        return contestJpaRepository.findAllById(ids.map { it.value })
            .map { it.toDomain() }
    }

    override fun findByStatusAndVisibilityInOrderByIdAsc(
        status: ContestStatusType,
        visibilities: Set<ContentVisibility>
    ): List<Contest> {
        return contestJpaRepository.findByStatusAndVisibilityInOrderByIdAsc(status, visibilities)
            .map { it.toDomain() }
    }

    override fun updateVisibility(id: ContestId, visibility: ContentVisibility): Boolean {
        return contestJpaRepository.updateVisibility(id.value, visibility.name, LocalDateTime.now(clock)) == 1
    }

    override fun findByStatusAndExpiredAtAfterAndVisibilityIn(
        status: ContestStatusType,
        dateTime: LocalDateTime,
        visibilities: Set<ContentVisibility>
    ): List<Contest> {
        return contestJpaRepository.findByStatusAndExpiredAtAfterAndVisibilityIn(status, dateTime, visibilities)
            .map { it.toDomain() }
    }

    override fun findWithPagination(
        filter: ContestListFilter,
        sortType: ContestSortType,
        pageable: Pageable,
        currentTime: LocalDateTime,
        scope: ViewerScope
    ): Page<Contest> {
        val page = when (scope) {
            ViewerScope.ADMIN -> findAll(filter, sortType, pageable, currentTime)
            else -> findVisible(filter, sortType, pageable, currentTime, scope.visibilities)
        }
        return page.map { it.toDomain() }
    }

    private fun findVisible(
        filter: ContestListFilter,
        sortType: ContestSortType,
        pageable: Pageable,
        currentTime: LocalDateTime,
        visibilities: Set<ContentVisibility>
    ): Page<ContestJpaEntity> {
        return when (filter) {
            ContestListFilter.ALL -> contestJpaRepository.findByVisibilityInOrderByCreatedAtDesc(visibilities, pageable)
            ContestListFilter.ACTIVE -> findVisibleActiveContests(sortType, currentTime, visibilities, pageable)
            ContestListFilter.EXPIRED -> contestJpaRepository
                .findByExpiredAtLessThanEqualAndVisibilityInOrderByCreatedAtDesc(currentTime, visibilities, pageable)
            ContestListFilter.PENDING_SELECTION, ContestListFilter.WINNER_SELECTED ->
                throw IllegalStateException("어드민 전용 목록 필터는 어드민 보는 범위로만 부릅니다: $filter")
        }
    }

    private fun findVisibleActiveContests(
        sortType: ContestSortType,
        currentTime: LocalDateTime,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestJpaEntity> {
        return when (sortType) {
            ContestSortType.LATEST, ContestSortType.POPULAR -> contestJpaRepository
                .findByExpiredAtAfterAndVisibilityInOrderByCreatedAtDesc(currentTime, visibilities, pageable)
            ContestSortType.OLDEST -> contestJpaRepository
                .findByExpiredAtAfterAndVisibilityInOrderByCreatedAtAsc(currentTime, visibilities, pageable)
        }
    }

    private fun findAll(
        filter: ContestListFilter,
        sortType: ContestSortType,
        pageable: Pageable,
        currentTime: LocalDateTime
    ): Page<ContestJpaEntity> {
        return when (filter) {
            ContestListFilter.ALL -> contestJpaRepository.findAllByOrderByCreatedAtDesc(pageable)
            ContestListFilter.ACTIVE -> findActiveContests(sortType, currentTime, pageable)
            ContestListFilter.EXPIRED ->
                contestJpaRepository.findByExpiredAtLessThanEqualOrderByCreatedAtDesc(currentTime, pageable)
            ContestListFilter.PENDING_SELECTION -> contestJpaRepository
                .findByExpiredAtLessThanEqualAndStatusNotOrderByCreatedAtDesc(currentTime, WINNER_SELECTED, pageable)
            ContestListFilter.WINNER_SELECTED ->
                contestJpaRepository.findByStatusOrderByCreatedAtDesc(WINNER_SELECTED, pageable)
        }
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
