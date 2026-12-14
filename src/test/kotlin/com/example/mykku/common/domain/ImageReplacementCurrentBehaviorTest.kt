package com.example.mykku.common.domain

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestImageJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestImageJpaRepository
import com.example.mykku.contest.application.dto.UpdateContestCommand
import com.example.mykku.contest.application.port.input.UpdateContestUseCase
import com.example.mykku.contest.domain.vo.ContestContent
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.event.adapter.output.persistence.entity.EventImageJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventImageJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.dto.UpdateEventCommand
import com.example.mykku.event.application.port.input.UpdateEventUseCase
import com.example.mykku.event.domain.vo.EventContent
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("콘테스트·이벤트 수정의 이미지 교체 규칙 현재 동작 테스트")
class ImageReplacementCurrentBehaviorTest : BaseRepositoryTest() {

    @Autowired private lateinit var updateContestUseCase: UpdateContestUseCase
    @Autowired private lateinit var updateEventUseCase: UpdateEventUseCase
    @Autowired private lateinit var contestImageJpaRepository: ContestImageJpaRepository
    @Autowired private lateinit var eventImageJpaRepository: EventImageJpaRepository
    @Autowired private lateinit var eventJpaRepository: EventJpaRepository
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("콘테스트")
    inner class ContestCase {

        @Test
        @DisplayName("유지 목록에 같은 URL이 두 번 있으면 CN112이고 이미지는 그대로다")
        fun `유지 중복은 CN112`() {
            val id = seedContest()

            assertContestError(id, keep = listOf(A, A), new = emptyList(), ContestErrorCode.INVALID_KEEP_IMAGE_URLS)
            assertThat(images("contest_image", "contest_id", id)).containsExactly(A to 0, B to 1)
        }

        @Test
        @DisplayName("남의 URL을 유지하면서 합계가 11장이면 장수(CN101)보다 유지 목록(CN112)을 먼저 본다")
        fun `유지 목록이 장수보다 먼저`() {
            val id = seedContest()

            assertContestError(id, keep = listOf(A, OTHER), new = urls(9), ContestErrorCode.INVALID_KEEP_IMAGE_URLS)
        }

        @Test
        @DisplayName("유지 목록이 맞고 합계가 11장이면 CN101이다")
        fun `합계 11장은 CN101`() {
            val id = seedContest()

            assertContestError(id, keep = listOf(A, B), new = urls(9), ContestErrorCode.CONTEST_IMAGE_LIMIT_EXCEEDED)
        }

        @Test
        @DisplayName("교체 뒤 순서는 요청한 유지 순서 다음 새 이미지 순서이고 orderIndex는 0부터 다시 매긴다")
        fun `교체 순서`() {
            val id = seedContest()

            updateContestUseCase.execute(contestCommand(id, keep = listOf(B, A), new = listOf(C, D)))
            flushAndClear()

            assertThat(images("contest_image", "contest_id", id)).containsExactly(B to 0, A to 1, C to 2, D to 3)
        }

        @Test
        @DisplayName("합계가 정확히 10장이면 저장한다")
        fun `합계 10장은 통과`() {
            val id = seedContest()

            updateContestUseCase.execute(contestCommand(id, keep = listOf(A), new = urls(9)))
            flushAndClear()

            assertThat(images("contest_image", "contest_id", id)).hasSize(10)
        }

        private fun assertContestError(id: Long, keep: List<String>, new: List<String>, code: ContestErrorCode) {
            assertThatThrownBy { updateContestUseCase.execute(contestCommand(id, keep, new)) }
                .isInstanceOf(ContestException::class.java)
                .extracting("errorCode")
                .isEqualTo(code)
        }

        private fun seedContest(): Long {
            val contest = createAndSaveContest(startedAt = STARTED_AT, expiredAt = EXPIRED_AT)
            listOf(A, B).forEachIndexed { i, url ->
                contestImageJpaRepository.save(ContestImageJpaEntity(url = url, orderIndex = i, contest = contest))
            }
            flushAndClear()
            return contest.id!!
        }

        private fun contestCommand(id: Long, keep: List<String>, new: List<String>) = UpdateContestCommand(
            contestId = id,
            content = ContestContent("제목", null, null, STARTED_AT, EXPIRED_AT),
            thumbnailUrl = null,
            keepImageUrls = keep,
            newImageUrls = new,
            tags = listOf("태그")
        )
    }

    @Nested
    @DisplayName("이벤트")
    inner class EventCase {

        @Test
        @DisplayName("유지 목록에 같은 URL이 두 번 있으면 EV104이고 이미지는 그대로다")
        fun `유지 중복은 EV104`() {
            val id = seedEvent()

            assertEventError(id, keep = listOf(A, A), new = emptyList(), EventErrorCode.INVALID_KEEP_IMAGE_URLS)
            assertThat(images("event_image", "event_id", id)).containsExactly(A to 0, B to 1)
        }

        @Test
        @DisplayName("남의 URL을 유지하면서 합계가 11장이면 장수(EV101)보다 유지 목록(EV104)을 먼저 본다")
        fun `유지 목록이 장수보다 먼저`() {
            val id = seedEvent()

            assertEventError(id, keep = listOf(A, OTHER), new = urls(9), EventErrorCode.INVALID_KEEP_IMAGE_URLS)
        }

        @Test
        @DisplayName("유지 목록이 맞고 합계가 11장이면 EV101이다")
        fun `합계 11장은 EV101`() {
            val id = seedEvent()

            assertEventError(id, keep = listOf(A, B), new = urls(9), EventErrorCode.EVENT_IMAGE_LIMIT_EXCEEDED)
        }

        @Test
        @DisplayName("교체 뒤 순서는 요청한 유지 순서 다음 새 이미지 순서이고 orderIndex는 0부터 다시 매긴다")
        fun `교체 순서`() {
            val id = seedEvent()

            updateEventUseCase.execute(eventCommand(id, keep = listOf(B, A), new = listOf(C, D)))
            flushAndClear()

            assertThat(images("event_image", "event_id", id)).containsExactly(B to 0, A to 1, C to 2, D to 3)
        }

        @Test
        @DisplayName("합계가 정확히 10장이면 저장한다")
        fun `합계 10장은 통과`() {
            val id = seedEvent()

            updateEventUseCase.execute(eventCommand(id, keep = listOf(A), new = urls(9)))
            flushAndClear()

            assertThat(images("event_image", "event_id", id)).hasSize(10)
        }

        private fun assertEventError(id: Long, keep: List<String>, new: List<String>, code: EventErrorCode) {
            assertThatThrownBy { updateEventUseCase.execute(eventCommand(id, keep, new)) }
                .isInstanceOf(EventException::class.java)
                .extracting("errorCode")
                .isEqualTo(code)
        }

        private fun seedEvent(): Long {
            val event = eventJpaRepository.save(
                EventJpaEntity(
                    title = "이벤트",
                    startedAt = STARTED_AT,
                    expiredAt = EXPIRED_AT,
                    status = EventStatusType.ACTIVE,
                    thumbnailUrl = "https://example.com/thumbnail.jpg"
                )
            )
            listOf(A, B).forEachIndexed { i, url ->
                eventImageJpaRepository.save(EventImageJpaEntity(url = url, orderIndex = i, event = event))
            }
            flushAndClear()
            return event.id!!
        }

        private fun eventCommand(id: Long, keep: List<String>, new: List<String>) = UpdateEventCommand(
            eventId = id,
            content = EventContent("제목", null, null, STARTED_AT, EXPIRED_AT, null),
            thumbnailUrl = null,
            keepImageUrls = keep,
            newImageUrls = new
        )
    }

    private fun images(table: String, fk: String, id: Long): List<Pair<String, Int>> =
        jdbcTemplate.query("SELECT url, order_index FROM $table WHERE $fk = ? ORDER BY order_index", { rs, _ ->
            rs.getString("url") to rs.getInt("order_index")
        }, id)

    private fun urls(count: Int) = (1..count).map { "https://example.com/new-$it.jpg" }

    private companion object {
        const val A = "https://example.com/a.jpg"
        const val B = "https://example.com/b.jpg"
        const val C = "https://example.com/c.jpg"
        const val D = "https://example.com/d.jpg"
        const val OTHER = "https://example.com/other.jpg"
        val STARTED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2030, 1, 1, 0, 0)
    }
}
