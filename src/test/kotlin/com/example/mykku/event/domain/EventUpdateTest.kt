package com.example.mykku.event.domain

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventContent
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDateTime

@DisplayName("Event.update 규칙 테스트")
class EventUpdateTest {

    @Nested
    @DisplayName("기간 검사(EV107)")
    inner class InvalidPeriod {

        @Test
        @DisplayName("시작이 종료(2026-12-09T21:00)보다 늦으면 EV107이고 필드는 그대로다")
        fun `기간 검사 - 시작이 종료보다 늦으면 EV107`() {
            val event = storedEvent(EventStatusType.ACTIVE)
            val content = contentOf(at("2026-12-10T09:00"), NEW_EXPIRED_AT)

            assertRejected(event, content, EventErrorCode.INVALID_EVENT_PERIOD)
        }

        @Test
        @DisplayName("현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - 시작이 종료보다 1마이크로초만 늦어도 EV107이고 필드는 그대로다")
        fun `현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 기간 검사 - 소수 초만 늦어도 EV107`() {
            val event = storedEvent(EventStatusType.ACTIVE)
            val content = contentOf(at("2026-12-09T21:00:00.000001"), NEW_EXPIRED_AT)

            assertRejected(event, content, EventErrorCode.INVALID_EVENT_PERIOD)
        }

        @Test
        @DisplayName("시작과 종료가 같으면 허용하고 그 기간을 저장한다")
        fun `기간 검사 - 시작과 종료가 같으면 허용`() {
            val event = storedEvent(EventStatusType.ACTIVE)
            val content = contentOf(NEW_EXPIRED_AT, NEW_EXPIRED_AT)

            assertThatCode { event.update(content, thumbnailUrl = null) }.doesNotThrowAnyException()

            assertThat(event.startedAt).isEqualTo(NEW_EXPIRED_AT)
            assertThat(event.expiredAt).isEqualTo(NEW_EXPIRED_AT)
        }
    }

    @Nested
    @DisplayName("당첨자 선정 뒤 기간 잠금(EV105)")
    inner class PeriodLockAfterWinnerSelected {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["2026-12-01T10:00:01", "2026-12-01T09:59:59.999999", "2026-11-30T10:00:00.250"])
        @DisplayName(
            "현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - " +
                "WINNER_SELECTED에서 시작이 저장값(2026-12-01T10:00:00.250)과 다른 초면 EV105이고 필드는 그대로다"
        )
        fun `현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 기간 잠금 - 시작이 다른 초면 EV105`(startedAt: String) {
            val event = storedEvent(EventStatusType.WINNER_SELECTED)
            val content = contentOf(at(startedAt), STORED_EXPIRED_AT)

            assertRejected(event, content, EventErrorCode.PERIOD_LOCKED_AFTER_WINNER_SELECTED)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["2026-12-07T18:00:01", "2026-12-07T17:59:59.999999", "2026-12-08T18:00:00.750"])
        @DisplayName(
            "현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - " +
                "WINNER_SELECTED에서 종료가 저장값(2026-12-07T18:00:00.750)과 다른 초면 EV105이고 필드는 그대로다"
        )
        fun `현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 기간 잠금 - 종료가 다른 초면 EV105`(expiredAt: String) {
            val event = storedEvent(EventStatusType.WINNER_SELECTED)
            val content = contentOf(STORED_STARTED_AT, at(expiredAt))

            assertRejected(event, content, EventErrorCode.PERIOD_LOCKED_AFTER_WINNER_SELECTED)
        }

        @ParameterizedTest(name = "{displayName} [{0} ~ {1}]")
        @CsvSource(
            "2026-12-01T10:00:00.250, 2026-12-07T18:00:00.750",
            "2026-12-01T10:00, 2026-12-07T18:00:00.999999",
            "2026-12-01T10:00:00.999999, 2026-12-07T18:00"
        )
        @DisplayName(
            "현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - " +
                "WINNER_SELECTED에서 시작·종료가 저장값과 같은 초 안이면 허용하고 소수 초까지 새 값을 저장한다"
        )
        fun `현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 기간 잠금 - 같은 초 안의 차이는 허용`(
            startedAt: String,
            expiredAt: String
        ) {
            val event = storedEvent(EventStatusType.WINNER_SELECTED)
            val content = contentOf(at(startedAt), at(expiredAt))

            assertThatCode { event.update(content, thumbnailUrl = null) }.doesNotThrowAnyException()

            assertThat(event.startedAt).isEqualTo(at(startedAt))
            assertThat(event.expiredAt).isEqualTo(at(expiredAt))
            assertThat(event.title).isEqualTo(NEW_TITLE)
            assertThat(event.status).isEqualTo(EventStatusType.WINNER_SELECTED)
        }

        @Test
        @DisplayName("ACTIVE면 기간을 바꿀 수 있고 제목·부제·설명·기간·구글폼 링크를 새 값으로 저장한다")
        fun `기간 잠금 - ACTIVE는 기간 변경 허용`() {
            val event = storedEvent(EventStatusType.ACTIVE)
            val content = contentOf(NEW_STARTED_AT, NEW_EXPIRED_AT)

            assertThatCode { event.update(content, thumbnailUrl = null) }.doesNotThrowAnyException()

            assertThat(listOf(event.title, event.subTitle, event.description))
                .containsExactly(NEW_TITLE, "새 부제", "새 설명")
            assertThat(event.startedAt).isEqualTo(NEW_STARTED_AT)
            assertThat(event.expiredAt).isEqualTo(NEW_EXPIRED_AT)
            assertThat(event.googleFormUrl).isEqualTo(OTHER_FORM_URL)
            assertThat(event.type).isEqualTo(EventType.GOOGLE_FORM)
            assertThat(event.status).isEqualTo(EventStatusType.ACTIVE)
        }
    }

    @Nested
    @DisplayName("검사 순서")
    inner class ValidationOrder {

        @Test
        @DisplayName("WINNER_SELECTED에서 기간을 뒤집어 바꾸면 EV105가 아니라 EV107이다")
        fun `검사 순서 - EV107이 EV105보다 먼저`() {
            val event = storedEvent(EventStatusType.WINNER_SELECTED)
            val content = contentOf(NEW_EXPIRED_AT, NEW_STARTED_AT)

            assertRejected(event, content, EventErrorCode.INVALID_EVENT_PERIOD)
        }

        @Test
        @DisplayName("기간이 뒤집히고 GOOGLE_FORM 이벤트의 구글폼 링크가 빠지면 EV109가 아니라 EV107이다")
        fun `검사 순서 - EV107이 EV109보다 먼저`() {
            val event = storedEvent(EventStatusType.ACTIVE)
            val content = contentOf(NEW_EXPIRED_AT, NEW_STARTED_AT, googleFormUrl = null)

            assertRejected(event, content, EventErrorCode.INVALID_EVENT_PERIOD)
        }

        @Test
        @DisplayName("WINNER_SELECTED에서 기간이 바뀌고 구글폼 링크가 빠지면 EV109가 아니라 EV105다")
        fun `검사 순서 - EV105가 EV109보다 먼저`() {
            val event = storedEvent(EventStatusType.WINNER_SELECTED)
            val content = contentOf(NEW_STARTED_AT, NEW_EXPIRED_AT, googleFormUrl = null)

            assertRejected(event, content, EventErrorCode.PERIOD_LOCKED_AFTER_WINNER_SELECTED)
        }
    }

    @Nested
    @DisplayName("썸네일·부제·설명과 수정 시각")
    inner class ThumbnailAndTimestamps {

        @Test
        @DisplayName("썸네일 주소가 null이면 기존 썸네일을 그대로 둔다")
        fun `썸네일 - null이면 기존 값 유지`() {
            val event = storedEvent(EventStatusType.ACTIVE)

            event.update(contentOf(NEW_STARTED_AT, NEW_EXPIRED_AT), thumbnailUrl = null)

            assertThat(event.thumbnailUrl).isEqualTo(OLD_THUMBNAIL_URL)
        }

        @Test
        @DisplayName("썸네일 주소가 있으면 그 주소로 바꾼다")
        fun `썸네일 - 값이 있으면 교체`() {
            val event = storedEvent(EventStatusType.ACTIVE)

            event.update(contentOf(NEW_STARTED_AT, NEW_EXPIRED_AT), NEW_THUMBNAIL_URL)

            assertThat(event.thumbnailUrl).isEqualTo(NEW_THUMBNAIL_URL)
        }

        @Test
        @DisplayName("부제와 설명은 썸네일과 달리 null을 받으면 null로 바뀐다")
        fun `부제와 설명 - null이면 지운다`() {
            val event = storedEvent(EventStatusType.ACTIVE)
            val content = contentOf(NEW_STARTED_AT, NEW_EXPIRED_AT).copy(subTitle = null, description = null)

            event.update(content, thumbnailUrl = null)

            assertThat(event.subTitle).isNull()
            assertThat(event.description).isNull()
        }

        @Test
        @DisplayName("수정하면 updatedAt을 수정한 시각으로 바꾸고 createdAt은 그대로 둔다")
        fun `수정 시각 - updatedAt 갱신`() {
            val event = storedEvent(EventStatusType.ACTIVE)
            val before = LocalDateTime.now()

            event.update(contentOf(NEW_STARTED_AT, NEW_EXPIRED_AT), thumbnailUrl = null)

            assertThat(event.updatedAt).isBetween(before, LocalDateTime.now())
            assertThat(event.createdAt).isEqualTo(CREATED_AT)
        }
    }

    private fun assertRejected(event: Event, content: EventContent, expected: EventErrorCode) {
        val before = fieldsOf(event)

        val exception = assertThrows<EventException> { event.update(content, NEW_THUMBNAIL_URL) }

        assertThat(exception.errorCode).isEqualTo(expected)
        assertThat(fieldsOf(event)).isEqualTo(before)
    }

    private fun fieldsOf(event: Event): List<Any?> {
        return listOf(
            event.title, event.subTitle, event.description, event.startedAt, event.expiredAt, event.thumbnailUrl,
            event.googleFormUrl, event.type, event.status, event.createdAt, event.updatedAt
        )
    }

    private fun contentOf(
        startedAt: LocalDateTime,
        expiredAt: LocalDateTime,
        googleFormUrl: String? = OTHER_FORM_URL
    ): EventContent {
        return EventContent(NEW_TITLE, "새 부제", "새 설명", startedAt, expiredAt, googleFormUrl)
    }

    private fun storedEvent(status: EventStatusType): Event {
        return Event.reconstitute(
            id = EventId(1L),
            title = "기존 제목",
            subTitle = "기존 부제",
            description = "기존 설명",
            startedAt = STORED_STARTED_AT,
            expiredAt = STORED_EXPIRED_AT,
            thumbnailUrl = OLD_THUMBNAIL_URL,
            type = EventType.GOOGLE_FORM,
            googleFormUrl = FORM_URL,
            status = status,
            createdAt = CREATED_AT,
            updatedAt = UPDATED_AT,
            visibility = ContentVisibility.PUBLIC
        )
    }

    private fun at(value: String): LocalDateTime = LocalDateTime.parse(value)

    companion object {
        private const val NEW_TITLE = "새 제목"
        private const val OLD_THUMBNAIL_URL = "https://example.com/old-thumbnail.jpg"
        private const val NEW_THUMBNAIL_URL = "https://example.com/new-thumbnail.jpg"
        private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        private const val OTHER_FORM_URL = "https://forms.gle/abc123"
        private val STORED_STARTED_AT = LocalDateTime.parse("2026-12-01T10:00:00.250")
        private val STORED_EXPIRED_AT = LocalDateTime.parse("2026-12-07T18:00:00.750")
        private val NEW_STARTED_AT = LocalDateTime.of(2026, 12, 2, 9, 0)
        private val NEW_EXPIRED_AT = LocalDateTime.of(2026, 12, 9, 21, 0)
        private val CREATED_AT = LocalDateTime.of(2020, 1, 1, 9, 0)
        private val UPDATED_AT = LocalDateTime.of(2020, 1, 2, 9, 0)
    }
}
