package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventListFilter
import com.example.mykku.event.domain.vo.EventSortType
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository
import java.time.Clock
import java.time.LocalDateTime

@Repository
class EventRepositoryAdapter(
    private val clock: Clock,
    private val eventJpaRepository: EventJpaRepository
) : EventRepository {

    override fun save(event: Event): Event {
        if (event.id.value == 0L) {
            return eventJpaRepository.save(EventJpaEntity.fromDomain(event)).toDomain()
        }
        val entity = eventJpaRepository.findByIdOrNull(event.id.value)
            ?: throw IllegalStateException("수정할 이벤트 행이 없습니다: ${event.id.value}")
        entity.updateFromDomain(event)
        return eventJpaRepository.save(entity).toDomain()
    }

    override fun findById(id: EventId): Event? {
        return eventJpaRepository.findById(id.value).orElse(null)?.toDomain()
    }

    override fun findByIdForUpdate(id: EventId): Event? {
        return eventJpaRepository.findByIdForUpdate(id.value)?.toDomain()
    }

    override fun findAllByIds(ids: List<EventId>): List<Event> {
        if (ids.isEmpty()) {
            return emptyList()
        }
        return eventJpaRepository.findAllById(ids.map { it.value }).map { it.toDomain() }
    }

    override fun findTypesByIds(ids: List<EventId>): Map<Long, EventType> {
        if (ids.isEmpty()) return emptyMap()
        return eventJpaRepository.findTypesByIdIn(ids.map { it.value }).associate { it.getId() to it.getType() }
    }

    override fun findParticipatedByMemberPk(
        memberPk: Long,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<Event> {
        val names = visibilities.map { it.name }
        return eventJpaRepository.findParticipatedByMemberPk(memberPk, names, pageable).map { it.toDomain() }
    }

    override fun updateVisibility(id: EventId, visibility: ContentVisibility): Boolean {
        return eventJpaRepository.updateVisibility(id.value, visibility.name, LocalDateTime.now(clock)) == 1
    }

    override fun findWithPagination(
        filter: EventListFilter,
        sortType: EventSortType,
        pageable: Pageable,
        currentTime: LocalDateTime,
        scope: ViewerScope
    ): Page<Event> {
        val page = when (scope) {
            ViewerScope.ADMIN -> findAll(filter, sortType, pageable, currentTime)
            else -> findVisible(filter, sortType, pageable, currentTime, scope.visibilities)
        }
        return page.map { it.toDomain() }
    }

    private fun findVisible(
        filter: EventListFilter,
        sortType: EventSortType,
        pageable: Pageable,
        currentTime: LocalDateTime,
        visibilities: Set<ContentVisibility>
    ): Page<EventJpaEntity> {
        return when (filter) {
            EventListFilter.ALL -> eventJpaRepository.findByVisibilityInOrderByCreatedAtDesc(visibilities, pageable)
            EventListFilter.ACTIVE -> findVisibleActiveEvents(sortType, currentTime, visibilities, pageable)
            EventListFilter.EXPIRED -> eventJpaRepository
                .findByExpiredAtLessThanEqualAndVisibilityInOrderByCreatedAtDesc(currentTime, visibilities, pageable)
            EventListFilter.PENDING_SELECTION, EventListFilter.WINNER_SELECTED ->
                throw IllegalStateException("어드민 전용 목록 필터는 어드민 보는 범위로만 부릅니다: $filter")
        }
    }

    private fun findVisibleActiveEvents(
        sortType: EventSortType,
        currentTime: LocalDateTime,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<EventJpaEntity> {
        return when (sortType) {
            EventSortType.LATEST, EventSortType.POPULAR -> eventJpaRepository
                .findByExpiredAtAfterAndVisibilityInOrderByCreatedAtDesc(currentTime, visibilities, pageable)
            EventSortType.OLDEST -> eventJpaRepository
                .findByExpiredAtAfterAndVisibilityInOrderByCreatedAtAsc(currentTime, visibilities, pageable)
        }
    }

    private fun findAll(
        filter: EventListFilter,
        sortType: EventSortType,
        pageable: Pageable,
        currentTime: LocalDateTime
    ): Page<EventJpaEntity> {
        return when (filter) {
            EventListFilter.ALL -> eventJpaRepository.findAllByOrderByCreatedAtDesc(pageable)
            EventListFilter.ACTIVE -> findActiveEvents(sortType, currentTime, pageable)
            EventListFilter.EXPIRED ->
                eventJpaRepository.findByExpiredAtLessThanEqualOrderByCreatedAtDesc(currentTime, pageable)
            EventListFilter.PENDING_SELECTION -> eventJpaRepository
                .findByExpiredAtLessThanEqualAndStatusNotOrderByCreatedAtDesc(currentTime, WINNER_SELECTED, pageable)
            EventListFilter.WINNER_SELECTED ->
                eventJpaRepository.findByStatusOrderByCreatedAtDesc(WINNER_SELECTED, pageable)
        }
    }

    private fun findActiveEvents(
        sortType: EventSortType,
        currentTime: LocalDateTime,
        pageable: Pageable
    ): Page<EventJpaEntity> {
        return when (sortType) {
            EventSortType.LATEST, EventSortType.POPULAR ->
                eventJpaRepository.findByExpiredAtAfterOrderByCreatedAtDesc(currentTime, pageable)
            EventSortType.OLDEST -> eventJpaRepository.findByExpiredAtAfterOrderByCreatedAtAsc(currentTime, pageable)
        }
    }

    override fun deleteById(id: EventId) {
        eventJpaRepository.deleteEventById(id.value)
    }

    companion object {
        private val WINNER_SELECTED = EventStatusType.WINNER_SELECTED
    }
}
