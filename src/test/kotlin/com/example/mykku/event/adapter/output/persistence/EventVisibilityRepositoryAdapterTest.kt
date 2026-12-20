package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventListFilter
import com.example.mykku.event.domain.vo.EventSortType
import com.example.mykku.event.domain.vo.EventStatusType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("EventRepositoryAdapter 공개 상태 통합 테스트")
class EventVisibilityRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var eventRepository: EventRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("매핑·저장")
    inner class Mapping {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(ContentVisibility::class)
        @DisplayName("visibility 컬럼 값을 findById로 그대로 읽는다")
        fun `공개 상태를 읽는다`(visibility: ContentVisibility) {
            val id = saveEvent(visibility)
            flushAndClear()

            assertThat(eventRepository.findById(EventId(id))!!.visibility).isEqualTo(visibility)
        }

        @Test
        @DisplayName("생성 저장은 도메인의 공개 상태로 INSERT하고, 기존 이벤트 저장(수정·당첨자 지정)은 공개 상태를 쓰지 않는다")
        fun `수정 저장은 공개 상태를 쓰지 않는다`() {
            val id = saveEvent(ContentVisibility.TESTER_ONLY)
            flushAndClear()
            val event = eventRepository.findById(EventId(id))!!
            jdbcTemplate.update("UPDATE event SET visibility = 'PRIVATE' WHERE id = ?", id)

            event.markWinnerSelected()
            eventRepository.save(event)
            flushAndClear()

            assertThat(visibilityRow(id)).isEqualTo("PRIVATE")
            assertThat(eventRepository.findById(EventId(id))!!.status).isEqualTo(EventStatusType.WINNER_SELECTED)
        }
    }

    @Nested
    @DisplayName("updateVisibility 메서드는")
    inner class UpdateVisibility {

        @Test
        @DisplayName("그 행의 공개 상태만 바꾸고 참을 돌려주며, 같은 값으로 바꿔도 참이다")
        fun `바꾼다`() {
            val target = saveEvent(ContentVisibility.PUBLIC)
            val other = saveEvent(ContentVisibility.PUBLIC)

            assertThat(eventRepository.updateVisibility(EventId(target), ContentVisibility.TESTER_ONLY)).isTrue()
            assertThat(eventRepository.updateVisibility(EventId(target), ContentVisibility.TESTER_ONLY)).isTrue()

            assertThat(visibilityRow(target)).isEqualTo("TESTER_ONLY")
            assertThat(visibilityRow(other)).isEqualTo("PUBLIC")
        }

        @Test
        @DisplayName("없는 이벤트면 거짓이다")
        fun `없는 이벤트`() {
            val other = saveEvent(ContentVisibility.PUBLIC)

            assertThat(eventRepository.updateVisibility(EventId(other + 1000), ContentVisibility.PRIVATE)).isFalse()
        }

        @Test
        @DisplayName("같은 트랜잭션에서 바꾸기 전에 읽어 둔 이벤트를 바꾼 뒤 다시 읽으면 새 값이다(영속성 컨텍스트를 비운다)")
        fun `바꾼 뒤 다시 읽으면 새 값`() {
            val id = EventId(saveEvent(ContentVisibility.PUBLIC))
            assertThat(eventRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PUBLIC)

            eventRepository.updateVisibility(id, ContentVisibility.PRIVATE)

            assertThat(eventRepository.findById(id)!!.visibility).isEqualTo(ContentVisibility.PRIVATE)
        }
    }

    @Nested
    @DisplayName("findWithPagination 보는 범위")
    inner class ListScope {

        @Test
        @DisplayName("어드민 범위는 공개 상태와 상관없이 모든 이벤트를 지금 쿼리로 읽는다")
        fun `어드민 범위는 전부`() {
            val ids = ContentVisibility.entries.map { saveEvent(it) }

            val page = eventRepository.findWithPagination(EventListFilter.ALL, EventSortType.LATEST, PAGE, NOW, ADMIN)

            assertThat(page.content.map { it.id.value }).containsExactlyInAnyOrderElementsOf(ids)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(value = EventListFilter::class, names = ["PENDING_SELECTION", "WINNER_SELECTED"])
        @DisplayName("어드민 전용 필터를 앱 범위로 부르면 IllegalStateException이다(영속 예외 변환으로 감싸진다, 앱 경로에서는 닿을 수 없다)")
        fun `어드민 전용 필터는 앱 범위로 못 부른다`(filter: EventListFilter) {
            assertThatThrownBy {
                eventRepository.findWithPagination(filter, EventSortType.LATEST, PAGE, NOW, ViewerScope.TESTER)
            }.hasRootCauseInstanceOf(IllegalStateException::class.java).hasRootCauseMessage(ADMIN_ONLY_MESSAGE + filter)
        }
    }

    private fun saveEvent(visibility: ContentVisibility): Long {
        val entity = EventJpaEntity(
            title = "이벤트", startedAt = NOW.minusDays(1), expiredAt = NOW.plusDays(1),
            thumbnailUrl = "https://example.com/thumbnail.jpg", visibility = visibility
        )
        return eventJpaRepository.save(entity).id!!
    }

    private fun visibilityRow(id: Long): String =
        jdbcTemplate.queryForObject("SELECT visibility FROM event WHERE id = ?", String::class.java, id)!!

    private companion object {
        const val ADMIN_ONLY_MESSAGE = "어드민 전용 목록 필터는 어드민 보는 범위로만 부릅니다: "
        val ADMIN = ViewerScope.ADMIN
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 10, 12, 0)
        val PAGE: PageRequest = PageRequest.of(0, 10)
    }
}
