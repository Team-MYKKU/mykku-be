package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.application.dto.AttendanceStatusResult
import com.example.mykku.event.application.dto.EntryStatusResult
import com.example.mykku.event.application.dto.GetMyEventStatusQuery
import com.example.mykku.event.application.dto.MyEventStatusResult
import com.example.mykku.event.application.port.output.EventAttendanceRepository
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.util.DefaultTimeZone
import com.example.mykku.util.TickingClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

@ExtendWith(MockitoExtension::class)
@DisplayName("내 이벤트 상태 UseCase 단위 테스트")
class GetMyEventStatusUseCaseImplTest {

    @Mock
    private lateinit var eventRepository: EventRepository

    @Mock
    private lateinit var eventAttendanceRepository: EventAttendanceRepository

    @Mock
    private lateinit var eventEntryRepository: EventEntryRepository

    @Nested
    @DisplayName("유형별 출력(유형은 검사하지 않는다)")
    inner class ByType {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(value = EventType::class, names = ["GENERAL", "GOOGLE_FORM"])
        @DisplayName("일반·구글폼 이벤트는 출석·응모 상태가 모두 null이고 출석·응모 기록을 읽지 않는다")
        fun `출석·응모가 없는 유형`(type: EventType) {
            givenEvent(event(type = type))

            val result = statusAt(IN_PROGRESS_AT)

            assertThat(result).isEqualTo(
                MyEventStatusResult(EVENT_ID, type, isInProgress = true, attendance = null, entry = null)
            )
            verifyNoInteractions(eventAttendanceRepository, eventEntryRepository)
        }

        @Test
        @DisplayName("출석체크 이벤트는 기간 날짜 범위의 내 출석 날짜로 출석 상태를 채우고 응모 상태는 null이며 응모 기록을 읽지 않는다")
        fun `출석체크 유형`() {
            givenEvent(event(type = EventType.ATTENDANCE))
            givenAttendedDates(LocalDate.parse("2026-11-26"), LocalDate.parse("2026-11-27"))

            val result = statusAt(IN_PROGRESS_AT)

            val attendance = attendance("2026-11-28", PERIOD_START_DATE, PERIOD_END_DATE, false, true, 2, 2)
            assertThat(result).isEqualTo(MyEventStatusResult(EVENT_ID, EventType.ATTENDANCE, true, attendance, null))
            verify(eventAttendanceRepository)
                .findDates(EventId(EVENT_ID), MEMBER_PK, PERIOD_START_DATE, PERIOD_END_DATE)
            verifyNoInteractions(eventEntryRepository)
        }

        @ParameterizedTest(name = "{displayName} [{0} → isEnterable {1}]")
        @CsvSource(
            "2026-11-28T01:00:00Z, true",
            "2026-11-24T14:59:59Z, false",
            "2026-12-01T15:00:00Z, false"
        )
        @DisplayName("응모 이벤트에 응모하지 않았으면 hasEntered=false이고 isEnterable은 진행 여부와 같으며, 출석 기록을 읽지 않는다")
        fun `응모 유형 - 응모 전`(instant: String, inProgress: Boolean) {
            givenEvent(event(type = EventType.ENTRY))
            givenEntered(false)

            val result = statusAt(Instant.parse(instant))

            assertThat(result).isEqualTo(
                MyEventStatusResult(
                    eventId = EVENT_ID,
                    type = EventType.ENTRY,
                    isInProgress = inProgress,
                    attendance = null,
                    entry = EntryStatusResult(hasEntered = false, isEnterable = inProgress)
                )
            )
            verifyNoInteractions(eventAttendanceRepository)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @CsvSource("2026-11-28T01:00:00Z", "2026-11-24T14:59:59Z", "2026-12-01T15:00:00Z")
        @DisplayName("응모 이벤트에 응모했으면 진행 상태와 관계없이 hasEntered=true, isEnterable=false다")
        fun `응모 유형 - 응모 뒤`(instant: String) {
            givenEvent(event(type = EventType.ENTRY))
            givenEntered(true)

            val result = statusAt(Instant.parse(instant))

            assertThat(result.entry).isEqualTo(EntryStatusResult(hasEntered = true, isEnterable = false))
            assertThat(result.attendance).isNull()
        }

        @Test
        @DisplayName("응모 여부는 이벤트 id와 요청한 회원 PK로 한 번 읽는다")
        fun `응모 여부 포트 인자`() {
            givenEvent(event(type = EventType.ENTRY))
            givenEntered(true)

            statusAt(IN_PROGRESS_AT)

            verify(eventEntryRepository).existsByEventIdAndMemberId(EventId(EVENT_ID), MEMBER_PK)
            verifyNoMoreInteractions(eventEntryRepository)
        }

        @Test
        @DisplayName("이벤트가 없으면 EV001이고 출석·응모 기록을 읽지 않는다")
        fun `없는 이벤트`() {
            whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(null)

            val exception = assertThrows<EventException> { statusAt(IN_PROGRESS_AT) }

            assertThat(exception.errorCode).isEqualTo(EventErrorCode.EVENT_NOT_FOUND)
            verifyNoInteractions(eventAttendanceRepository, eventEntryRepository)
        }
    }

    @Nested
    @DisplayName("진행 여부(UTC 존 고정 시계, KST 기준 startedAt 포함·expiredAt 배타)")
    inner class InProgress {

        @ParameterizedTest(name = "{displayName} [{0}, {1} → {2}]")
        @CsvSource(
            "GENERAL, 2026-11-24T14:59:59.999999Z, false",
            "GENERAL, 2026-11-24T15:00:00Z, true",
            "GENERAL, 2026-12-01T14:59:59.999999Z, true",
            "GENERAL, 2026-12-01T15:00:00Z, false",
            "GOOGLE_FORM, 2026-11-24T14:59:59.999999Z, false",
            "GOOGLE_FORM, 2026-11-24T15:00:00Z, true",
            "GOOGLE_FORM, 2026-12-01T14:59:59.999999Z, true",
            "GOOGLE_FORM, 2026-12-01T15:00:00Z, false",
            "ATTENDANCE, 2026-11-24T14:59:59.999999Z, false",
            "ATTENDANCE, 2026-11-24T15:00:00Z, true",
            "ATTENDANCE, 2026-12-01T14:59:59.999999Z, true",
            "ATTENDANCE, 2026-12-01T15:00:00Z, false",
            "ENTRY, 2026-11-24T14:59:59.999999Z, false",
            "ENTRY, 2026-11-24T15:00:00Z, true",
            "ENTRY, 2026-12-01T14:59:59.999999Z, true",
            "ENTRY, 2026-12-01T15:00:00Z, false"
        )
        @DisplayName("기간 2026-11-25T00:00 ~ 2026-12-02T00:00(KST)에서 KST 시각으로 진행 여부와 출석·응모 가능 여부를 정한다")
        fun `KST 경계`(type: EventType, instant: String, expected: Boolean) {
            givenEvent(event(type = type))
            if (type == EventType.ATTENDANCE) givenAttendedDates()
            if (type == EventType.ENTRY) givenEntered(false)

            val result = statusAt(Instant.parse(instant))

            assertThat(result.isInProgress).isEqualTo(expected)
            assertThat(result.attendance?.isAttendable).isEqualTo(expected.takeIf { type == EventType.ATTENDANCE })
            assertThat(result.entry?.isEnterable).isEqualTo(expected.takeIf { type == EventType.ENTRY })
        }

        @ParameterizedTest(name = "{displayName} [{0}, JVM {1} → today {2}]")
        @CsvSource(
            "2026-11-28T14:59:59.999999Z, Asia/Seoul, 2026-11-28, true, false, 1",
            "2026-11-28T15:00:00Z, Asia/Seoul, 2026-11-29, false, true, 1",
            "2026-11-28T14:59:59.999999Z, UTC, 2026-11-28, true, false, 1",
            "2026-11-28T15:00:00Z, UTC, 2026-11-29, false, true, 1",
            "2026-11-28T15:00:00Z, America/Los_Angeles, 2026-11-29, false, true, 1"
        )
        @DisplayName("KST 자정(UTC 전날 15:00)에 오늘이 바뀌고, 어제 출석은 '살아 있는 연속'으로 남는다(시계 존·JVM 기본 시간대 무관)")
        fun `KST 자정`(
            instant: String,
            jvmZone: String,
            today: LocalDate,
            hasAttendedToday: Boolean,
            isAttendable: Boolean,
            consecutive: Int
        ) {
            givenEvent(event(type = EventType.ATTENDANCE))
            givenAttendedDates(LocalDate.parse("2026-11-28"))

            val result = DefaultTimeZone.with(jvmZone) { statusAt(Instant.parse(instant)) }

            assertThat(result.attendance?.today).isEqualTo(today)
            assertThat(result.attendance?.hasAttendedToday).isEqualTo(hasAttendedToday)
            assertThat(result.attendance?.isAttendable).isEqualTo(isAttendable)
            assertThat(result.attendance?.consecutiveAttendanceDays).isEqualTo(consecutive)
        }

        @Test
        @DisplayName("시계는 요청마다 한 번만 읽는다: 읽을 때마다 1ms 가는 시계를 KST 자정 0.5ms 전에 두어도 오늘·진행 여부가 같은 순간이다")
        fun `시계는 한 번만 읽는다`() {
            givenEvent(event(type = EventType.ATTENDANCE, expiredAt = "2026-11-29T00:00"))
            givenAttendedDates(LocalDate.parse("2026-11-28"), to = LocalDate.parse("2026-11-28"))
            val clock = TickingClock(Instant.parse("2026-11-28T14:59:59.9995Z"))

            val result = useCase(clock).execute(QUERY)

            assertThat(clock.reads).isOne()
            assertThat(result.isInProgress).isTrue()
            assertThat(result.attendance?.today).isEqualTo(LocalDate.parse("2026-11-28"))
            assertThat(result.attendance?.hasAttendedToday).isTrue()
        }
    }

    @Nested
    @DisplayName("출석 상태 값(명세 5.2.2 예시를 E1로 조회)")
    inner class AttendanceValues {

        @ParameterizedTest(name = "{displayName} [2026-{0} ~ {1}, {2}, 출석 {3}]")
        @CsvSource(
            "12-01T00:00, 12-08T00:00, 12-01T09:00, 12-01, 1, 1, true, false, true",
            "12-01T00:00, 12-08T00:00, 12-02T09:00, 12-01 12-02, 2, 2, true, false, true",
            "12-01T00:00, 12-08T00:00, 12-03T09:00, 12-01 12-02, 2, 2, false, true, true",
            "12-01T00:00, 12-08T00:00, 12-04T09:00, 12-01 12-02, 2, 0, false, true, true",
            "12-01T00:00, 12-08T00:00, 12-04T09:00, 12-01 12-02 12-04, 3, 1, true, false, true",
            "12-01T00:00, 12-08T00:00, 12-09T09:00, 12-01 12-02 12-04, 3, 0, false, false, false",
            "12-01T00:00, 12-08T00:00, 11-30T09:00, 12-01 12-02, 2, 0, false, false, false",
            "12-01T10:00, 12-07T18:00, 12-07T17:00, $SIX_DAYS, 6, 6, false, true, true",
            "12-01T10:00, 12-07T18:00, 12-07T20:00, $SIX_DAYS, 6, 0, false, false, false",
            "12-01T10:00, 12-07T18:00, 12-08T00:00:01, $SIX_DAYS, 6, 0, false, false, false",
            "12-01T10:00, 12-07T18:00, 12-07T20:00, $SIX_DAYS 12-07, 7, 7, true, false, false",
            "12-01T10:00, 12-07T18:00, 12-08T00:00:01, $SIX_DAYS 12-07, 7, 7, false, false, false"
        )
        @DisplayName("진행 중에는 살아 있는 연속, 시작 전은 0, 종료 뒤는 마지막 날 기준으로 기간 안 출석만 센다")
        fun `예시 1·2와 시작 전`(
            startedAt: String,
            expiredAt: String,
            requestedAtKst: String,
            attendedDates: String,
            total: Int,
            consecutive: Int,
            hasAttendedToday: Boolean,
            isAttendable: Boolean,
            inProgress: Boolean
        ) {
            givenEvent(event(EventType.ATTENDANCE, "$YEAR-$startedAt", "$YEAR-$expiredAt"))
            val dates = attendedDates.split(" ").map { LocalDate.parse("$YEAR-$it") }.toTypedArray()
            givenAttendedDates(*dates, from = EXAMPLE_PERIOD_START_DATE, to = EXAMPLE_PERIOD_END_DATE)

            val result = statusAtKst("$YEAR-$requestedAtKst")

            val today = "$YEAR-${requestedAtKst.substringBefore('T')}"
            val start = EXAMPLE_PERIOD_START_DATE
            val end = EXAMPLE_PERIOD_END_DATE
            assertThat(result.isInProgress).isEqualTo(inProgress)
            assertThat(result.attendance)
                .isEqualTo(attendance(today, start, end, hasAttendedToday, isAttendable, total, consecutive))
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @CsvSource("2026-12-01T09:00", "2026-12-01T10:00", "2026-12-01T11:00")
        @DisplayName("예시 3: 시작 = 종료면 기간 날짜가 null이고 일수 0·출석 불가이며 출석 기록을 조회하지 않는다")
        fun `빈 기간`(requestedAtKst: String) {
            givenEvent(event(EventType.ATTENDANCE, "2026-12-01T10:00", "2026-12-01T10:00"))

            val result = statusAtKst(requestedAtKst)

            assertThat(result.isInProgress).isFalse()
            assertThat(result.attendance).isEqualTo(attendance("2026-12-01", null, null, false, false, 0, 0))
            verifyNoInteractions(eventAttendanceRepository)
        }
    }

    private fun givenEvent(event: Event) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event)
    }

    private fun givenEntered(entered: Boolean) {
        whenever(eventEntryRepository.existsByEventIdAndMemberId(EventId(EVENT_ID), MEMBER_PK)).thenReturn(entered)
    }

    private fun useCase(clock: Clock): GetMyEventStatusUseCaseImpl {
        return GetMyEventStatusUseCaseImpl(clock, eventRepository, eventAttendanceRepository, eventEntryRepository)
    }

    private fun givenAttendedDates(
        vararg dates: LocalDate,
        from: LocalDate = PERIOD_START_DATE,
        to: LocalDate = PERIOD_END_DATE
    ) {
        whenever(eventAttendanceRepository.findDates(EventId(EVENT_ID), MEMBER_PK, from, to)).thenReturn(dates.toList())
    }

    private fun attendance(
        today: String,
        periodStartDate: LocalDate?,
        periodEndDate: LocalDate?,
        hasAttendedToday: Boolean,
        isAttendable: Boolean,
        total: Int,
        consecutive: Int
    ): AttendanceStatusResult {
        return AttendanceStatusResult(
            today = LocalDate.parse(today),
            periodStartDate = periodStartDate,
            periodEndDate = periodEndDate,
            hasAttendedToday = hasAttendedToday,
            isAttendable = isAttendable,
            totalAttendanceDays = total,
            consecutiveAttendanceDays = consecutive
        )
    }

    private fun statusAt(instant: Instant): MyEventStatusResult {
        return useCase(Clock.fixed(instant, ZoneOffset.UTC)).execute(QUERY)
    }

    private fun statusAtKst(kst: String): MyEventStatusResult = statusAt(LocalDateTime.parse(kst).toInstant(KST_OFFSET))

    private fun event(
        type: EventType,
        startedAt: String = PERIOD_START,
        expiredAt: String = PERIOD_END
    ): Event {
        return Event.reconstitute(
            id = EventId(EVENT_ID),
            title = "${type.name} 이벤트",
            subTitle = null,
            description = null,
            startedAt = LocalDateTime.parse(startedAt),
            expiredAt = LocalDateTime.parse(expiredAt),
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            type = type,
            googleFormUrl = FORM_URL.takeIf { type == EventType.GOOGLE_FORM },
            status = EventStatusType.ACTIVE,
            createdAt = LocalDateTime.parse(startedAt),
            updatedAt = LocalDateTime.parse(startedAt),
            visibility = ContentVisibility.PUBLIC
        )
    }

    companion object {
        private const val EVENT_ID = 12L
        private const val MEMBER_PK = 7L
        private const val PERIOD_START = "2026-11-25T00:00"
        private const val PERIOD_END = "2026-12-02T00:00"
        private const val YEAR = "2026"
        private const val SIX_DAYS = "12-01 12-02 12-03 12-04 12-05 12-06"
        private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        private val QUERY = GetMyEventStatusQuery(eventId = EVENT_ID, memberPk = MEMBER_PK, scope = ViewerScope.GENERAL)
        private val KST_OFFSET: ZoneOffset = ZoneOffset.ofHours(9)
        private val PERIOD_START_DATE: LocalDate = LocalDate.parse("2026-11-25")
        private val PERIOD_END_DATE: LocalDate = LocalDate.parse("2026-12-01")
        private val EXAMPLE_PERIOD_START_DATE: LocalDate = LocalDate.parse("2026-12-01")
        private val EXAMPLE_PERIOD_END_DATE: LocalDate = LocalDate.parse("2026-12-07")
        private val IN_PROGRESS_AT: Instant = Instant.parse("2026-11-28T01:00:00Z")
    }
}
