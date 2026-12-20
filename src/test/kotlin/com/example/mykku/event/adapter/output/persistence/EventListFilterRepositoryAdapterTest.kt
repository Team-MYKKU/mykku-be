package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventListFilter
import com.example.mykku.event.domain.vo.EventSortType
import com.example.mykku.event.domain.vo.EventStatusType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("EventRepositoryAdapter 목록 필터의 종료 경계 통합 테스트")
class EventListFilterRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var eventRepository: EventRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("ACTIVE·LATEST - 종료 일시가 현재 시각과 같거나 지난 이벤트를 빼고 종료 전 이벤트만 등록일시 최신순으로 돌려준다")
    fun `findWithPagination - ACTIVE LATEST는 만료·경계 이벤트를 빼고 등록일시 최신순이다`() {
        val fixture = saveFixture()

        val ids = findIds(EventListFilter.ACTIVE, EventSortType.LATEST, fixture)

        assertThat(ids).containsExactly(fixture.newerActive, fixture.olderActive)
    }

    @Test
    @DisplayName("ACTIVE·OLDEST - 종료 일시가 현재 시각과 같거나 지난 이벤트를 빼고 종료 전 이벤트만 등록일시 오래된순으로 돌려준다")
    fun `findWithPagination - ACTIVE OLDEST는 만료·경계 이벤트를 빼고 등록일시 오래된순이다`() {
        val fixture = saveFixture()

        val ids = findIds(EventListFilter.ACTIVE, EventSortType.OLDEST, fixture)

        assertThat(ids).containsExactly(fixture.olderActive, fixture.newerActive)
    }

    @Test
    @DisplayName("ACTIVE·POPULAR - 종료 일시가 현재 시각과 같거나 지난 이벤트를 빼고 현재 LATEST와 같은 등록일시 최신순으로 돌려준다")
    fun `findWithPagination - ACTIVE POPULAR는 만료·경계 이벤트를 빼고 LATEST와 같은 등록일시 최신순이다`() {
        val fixture = saveFixture()

        val ids = findIds(EventListFilter.ACTIVE, EventSortType.POPULAR, fixture)

        assertThat(ids).containsExactly(fixture.newerActive, fixture.olderActive)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(EventSortType::class)
    @DisplayName("EXPIRED - 종료 일시가 현재 시각과 같은 이벤트와 발표가 끝난 이벤트를 포함하고 sortType과 관계없이 등록일시 최신순이다")
    fun `findWithPagination - EXPIRED는 경계·발표 완료 이벤트를 포함하고 sortType과 관계없이 등록일시 최신순이다`(
        sortType: EventSortType
    ) {
        val fixture = saveFixture()

        val ids = findIds(EventListFilter.EXPIRED, sortType, fixture)

        assertThat(ids).containsExactly(fixture.expired, fixture.winnerSelected, fixture.boundary)
    }

    @Test
    @DisplayName("EXPIRED - 발표가 끝난 이벤트는 저장 상태와 조회 시점 상태가 모두 WINNER_SELECTED, 나머지는 저장 상태 ACTIVE에 조회 시점 EXPIRED다")
    fun `findWithPagination - EXPIRED의 발표 완료 이벤트는 WINNER_SELECTED로 경계·만료 이벤트는 EXPIRED로 판정된다`() {
        val fixture = saveFixture()

        val events = find(EventListFilter.EXPIRED, EventSortType.LATEST).filter { it.id in fixture.ids }

        assertThat(events.map { it.id to it.status }).containsExactly(
            fixture.expired to EventStatusType.ACTIVE,
            fixture.winnerSelected to EventStatusType.WINNER_SELECTED,
            fixture.boundary to EventStatusType.ACTIVE
        )
        assertThat(events.map { it.id to it.resolveStatus(CURRENT_TIME) }).containsExactly(
            fixture.expired to EventStatusType.EXPIRED,
            fixture.winnerSelected to EventStatusType.WINNER_SELECTED,
            fixture.boundary to EventStatusType.EXPIRED
        )
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(EventSortType::class)
    @DisplayName("ACTIVE·EXPIRED - 첫 페이지가 가득 차 건수 조회를 따로 할 때도 totalElements는 같은 경계로 센 ACTIVE 2건·EXPIRED 3건이다")
    fun `findWithPagination - 건수 조회의 totalElements도 만료·경계 판정이 같다`(sortType: EventSortType) {
        saveFixture()

        assertThat(totalOf(EventListFilter.ACTIVE, sortType)).isEqualTo(2)
        assertThat(totalOf(EventListFilter.EXPIRED, sortType)).isEqualTo(3)
    }

    private class ListFixture(
        val newerActive: EventId,
        val olderActive: EventId,
        val boundary: EventId,
        val expired: EventId,
        val winnerSelected: EventId
    ) {
        val ids = listOf(newerActive, olderActive, boundary, expired, winnerSelected)
    }

    private fun saveFixture(): ListFixture {
        val fixture = ListFixture(
            newerActive = saveEvent(CURRENT_TIME.plusDays(7), EventStatusType.ACTIVE, createdHour = 4),
            boundary = saveEvent(CURRENT_TIME, EventStatusType.ACTIVE, createdHour = 1),
            olderActive = saveEvent(CURRENT_TIME.plusSeconds(1), EventStatusType.ACTIVE, createdHour = 2),
            expired = saveEvent(CURRENT_TIME.minusDays(1), EventStatusType.ACTIVE, createdHour = 5),
            winnerSelected = saveEvent(CURRENT_TIME.minusDays(2), EventStatusType.WINNER_SELECTED, createdHour = 3)
        )
        flushAndClear()
        return fixture
    }

    private fun saveEvent(expiredAt: LocalDateTime, status: EventStatusType, createdHour: Long): EventId {
        val saved = eventJpaRepository.save(
            EventJpaEntity(
                title = "목록 경계 이벤트",
                startedAt = CURRENT_TIME.minusDays(10),
                expiredAt = expiredAt,
                status = status,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        jdbcTemplate.update(UPDATE_CREATED_AT, BASE_CREATED_AT.plusHours(createdHour), saved.id)
        return EventId(saved.id!!)
    }

    private fun findIds(filter: EventListFilter, sortType: EventSortType, fixture: ListFixture): List<EventId> {
        return find(filter, sortType).map { it.id }.filter { it in fixture.ids }
    }

    private fun find(filter: EventListFilter, sortType: EventSortType): List<Event> {
        return eventRepository.findWithPagination(filter, sortType, PageRequest.of(0, 100), CURRENT_TIME, ADMIN).content
    }

    private fun totalOf(filter: EventListFilter, sortType: EventSortType): Long {
        val page = eventRepository.findWithPagination(filter, sortType, PageRequest.of(0, 1), CURRENT_TIME, ADMIN)
        return page.totalElements
    }

    private companion object {
        val ADMIN = ViewerScope.ADMIN
        val CURRENT_TIME: LocalDateTime = LocalDateTime.of(2026, 6, 1, 12, 0, 0)
        val BASE_CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        const val UPDATE_CREATED_AT = "UPDATE event SET created_at = ? WHERE id = ?"
    }
}
