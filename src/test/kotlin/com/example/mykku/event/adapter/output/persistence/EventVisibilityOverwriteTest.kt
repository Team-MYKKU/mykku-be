package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseControllerTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventContent
import com.example.mykku.event.domain.vo.EventId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime
import javax.sql.DataSource

@DisplayName("공개 상태 변경과 겹친 이벤트 저장 - 먼저 읽어 둔 이벤트를 저장해도 그사이 커밋된 공개 상태를 되돌리지 않는다")
class EventVisibilityOverwriteTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventRepository: EventRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("이벤트를 읽은 뒤 다른 연결이 테스터만으로 바꿔 커밋하고, 같은 트랜잭션이 내용을 수정해 저장하면 테스터만이 남는다")
    fun `수정 저장은 그사이 바뀐 공개 상태를 덮어쓰지 않는다`() {
        val id = saveEvent()

        transactionTemplate.executeWithoutResult {
            val event = eventRepository.findById(EventId(id))!!
            commitVisibilityOnOtherConnection(id, "TESTER_ONLY")
            event.update(contentOf(event, title = "바뀐 제목"), thumbnailUrl = null)
            eventRepository.save(event)
        }

        assertThat(row(id)).containsEntry("visibility", "TESTER_ONLY").containsEntry("title", "바뀐 제목")
    }

    @Test
    @DisplayName("이벤트를 읽은 뒤 다른 연결이 공개로 바꿔 커밋하고, 같은 트랜잭션이 당첨자 지정으로 저장하면 공개가 남는다")
    fun `당첨자 지정 저장은 그사이 바뀐 공개 상태를 덮어쓰지 않는다`() {
        val id = saveEvent()
        commitVisibilityOnOtherConnection(id, "PRIVATE")

        transactionTemplate.executeWithoutResult {
            val event = eventRepository.findById(EventId(id))!!
            commitVisibilityOnOtherConnection(id, "PUBLIC")
            event.markWinnerSelected()
            eventRepository.save(event)
        }

        assertThat(row(id)).containsEntry("visibility", "PUBLIC").containsEntry("status", "WINNER_SELECTED")
    }

    private fun saveEvent(): Long {
        val entity = EventJpaEntity(
            title = "원래 제목", startedAt = NOW.minusDays(10), expiredAt = NOW.minusDays(1),
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
        return eventJpaRepository.save(entity).id!!
    }

    private fun contentOf(event: Event, title: String): EventContent = EventContent(
        title = title, subTitle = event.subTitle, description = event.description,
        startedAt = event.startedAt, expiredAt = event.expiredAt, googleFormUrl = event.googleFormUrl
    )

    private fun commitVisibilityOnOtherConnection(id: Long, visibility: String) {
        dataSource.connection.use { connection ->
            connection.autoCommit = true
            connection.prepareStatement("UPDATE event SET visibility = ? WHERE id = ?").use {
                it.setString(1, visibility)
                it.setLong(2, id)
                assertThat(it.executeUpdate()).isEqualTo(1)
            }
        }
    }

    private fun row(id: Long): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT visibility, title, status FROM event WHERE id = ?", id)

    private companion object {
        val NOW: LocalDateTime = LocalDateTime.now()
    }
}
