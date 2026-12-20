package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.EnterEventCommand
import com.example.mykku.event.application.dto.EntryStatusResult
import com.example.mykku.event.application.dto.MyEventStatusResult
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.entity.EventEntry
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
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
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

@ExtendWith(MockitoExtension::class)
@DisplayName("응모 UseCase 단위 테스트")
class EnterEventUseCaseImplTest {

    @Mock
    private lateinit var eventRepository: EventRepository

    @Mock
    private lateinit var eventEntryRepository: EventEntryRepository

    @Nested
    @DisplayName("검증 순서(EV001 → EV108 → EV102 → MB201 → EV301)")
    inner class Order {

        @Test
        @DisplayName("이벤트가 없으면 유형·기간·프로필보다 먼저 EV001이고 응모 기록을 읽지 않는다")
        fun `없는 이벤트`() {
            whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(null)

            assertEventError(EventErrorCode.EVENT_NOT_FOUND) { enterAt(ENDED_AT, member(null)) }

            verifyNoInteractions(eventEntryRepository)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(value = EventType::class, names = ["ENTRY"], mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("유형이 ENTRY가 아니면 기간·프로필보다 먼저 EV108이고 응모 기록을 읽지 않는다")
        fun `유형 불일치`(type: EventType) {
            givenEvent(entryEvent(type = type))

            assertEventError(EventErrorCode.EVENT_TYPE_MISMATCH) { enterAt(ENDED_AT, member(null)) }

            verifyNoInteractions(eventEntryRepository)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @CsvSource("2026-11-24T14:59:59.999999Z", "2026-12-01T15:00:00Z")
        @DisplayName("참여 가능 구간 밖(시작 전·종료 뒤)이면 프로필보다 먼저 EV102이고 응모 기록을 읽지 않는다")
        fun `기간 밖`(instant: String) {
            givenEvent(entryEvent())

            assertEventError(EventErrorCode.EVENT_NOT_ACTIVE) { enterAt(Instant.parse(instant), member(null)) }

            verifyNoInteractions(eventEntryRepository)
        }

        @ParameterizedTest(name = "{displayName} [memberId={0}, nickname={1}]")
        @CsvSource(", 응모왕", "entrant, ", ", ")
        @DisplayName("아이디나 닉네임이 없으면 응모 여부보다 먼저 MB201이고 응모 기록을 읽지 않는다")
        fun `프로필 미완성`(memberId: String?, nickname: String?) {
            givenEvent(entryEvent())

            val exception = assertThrows<MemberException> { enterAt(IN_PROGRESS_AT, member(memberId, nickname)) }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.PROFILE_NOT_COMPLETED)
            verifyNoInteractions(eventEntryRepository)
        }

        @Test
        @DisplayName("이미 응모했으면 EV301이고 저장하지 않는다")
        fun `이미 응모`() {
            givenEvent(entryEvent())
            whenever(eventEntryRepository.existsByEventIdAndMemberId(EventId(EVENT_ID), MEMBER_PK)).thenReturn(true)

            assertEventError(EventErrorCode.ALREADY_PARTICIPATED) { enterAt(IN_PROGRESS_AT) }

            verify(eventEntryRepository, never()).save(any())
        }

        @Test
        @DisplayName("저장이 경합으로 EV301을 던지면 그대로 던진다")
        fun `저장 경합`() {
            givenEvent(entryEvent())
            givenNotEntered()
            whenever(eventEntryRepository.save(any())).thenThrow(EventException.alreadyParticipated())

            assertEventError(EventErrorCode.ALREADY_PARTICIPATED) { enterAt(IN_PROGRESS_AT) }

            verify(eventEntryRepository).existsByEventIdAndMemberId(EventId(EVENT_ID), MEMBER_PK)
            verify(eventEntryRepository).save(any())
            verifyNoMoreInteractions(eventEntryRepository)
        }
    }

    @Nested
    @DisplayName("참여 가능 구간(UTC 존 고정 시계, KST 기준 startedAt 포함·expiredAt 배타)")
    inner class Period {

        @ParameterizedTest(name = "{displayName} [{0}, JVM {1}]")
        @CsvSource(
            "2026-11-24T15:00:00Z, Asia/Seoul",
            "2026-12-01T14:59:59.999999Z, Asia/Seoul",
            "2026-11-24T15:00:00Z, UTC",
            "2026-12-01T14:59:59.999999Z, America/Los_Angeles"
        )
        @DisplayName("기간 2026-11-25T00:00 ~ 2026-12-02T00:00(KST)의 시작 순간과 종료 1μs 전은 시계 존·JVM 기본 시간대와 무관하게 응모한다")
        fun `KST 경계 - 기간 안`(instant: String, jvmZone: String) {
            givenEvent(entryEvent())
            givenEnterable()

            val result = DefaultTimeZone.with(jvmZone) { enterAt(Instant.parse(instant)) }

            assertThat(result.isInProgress).isTrue()
            assertThat(result.entry).isEqualTo(EntryStatusResult(hasEntered = true, isEnterable = false))
        }

        @ParameterizedTest(name = "{displayName} [{0}, JVM {1}]")
        @CsvSource(
            "2026-11-24T14:59:59.999999Z, Asia/Seoul",
            "2026-12-01T15:00:00Z, Asia/Seoul",
            "2026-11-24T14:59:59.999999Z, UTC",
            "2026-12-01T15:00:00Z, America/Los_Angeles"
        )
        @DisplayName("같은 기간의 시작 1μs 전과 종료 순간은 시계 존·JVM 기본 시간대와 무관하게 EV102이고 응모 기록을 읽지 않는다")
        fun `KST 경계 - 기간 밖`(instant: String, jvmZone: String) {
            givenEvent(entryEvent())

            DefaultTimeZone.with(jvmZone) {
                assertEventError(EventErrorCode.EVENT_NOT_ACTIVE) { enterAt(Instant.parse(instant)) }
            }

            verifyNoInteractions(eventEntryRepository)
        }

        @Test
        @DisplayName("시계는 요청마다 한 번만 읽는다: 읽을 때마다 1ms 가는 시계를 종료 0.5ms 전에 두어도 진행 중으로 응모한다")
        fun `시계는 한 번만 읽는다`() {
            givenEvent(entryEvent(expiredAt = "2026-11-29T00:00"))
            givenEnterable()
            val clock = TickingClock(Instant.parse("2026-11-28T14:59:59.9995Z"))

            val result = EnterEventUseCaseImpl(clock, eventRepository, eventEntryRepository).execute(COMMAND, member())

            assertThat(clock.reads).isOne()
            assertThat(result.isInProgress).isTrue()
            assertThat(result.entry).isEqualTo(EntryStatusResult(hasEntered = true, isEnterable = false))
        }
    }

    @Nested
    @DisplayName("결과 매핑")
    inner class ResultMapping {

        @Test
        @DisplayName("응모한 뒤의 상태를 공통 상태 응답 모양으로 돌려준다(응모함, 응모 불가, 출석 상태 없음)")
        fun `응모 뒤 상태`() {
            givenEvent(entryEvent())
            givenEnterable()

            val result = enterAt(IN_PROGRESS_AT)

            assertThat(result).isEqualTo(
                MyEventStatusResult(
                    eventId = EVENT_ID,
                    type = EventType.ENTRY,
                    isInProgress = true,
                    attendance = null,
                    entry = EntryStatusResult(hasEntered = true, isEnterable = false)
                )
            )
        }

        @Test
        @DisplayName("응모 여부는 이벤트 id·회원 PK로 확인하고, 같은 값으로 응모를 저장한다")
        fun `포트 인자`() {
            givenEvent(entryEvent())
            givenEnterable()

            enterAt(IN_PROGRESS_AT)

            verify(eventEntryRepository).existsByEventIdAndMemberId(EventId(EVENT_ID), MEMBER_PK)
            val saved = argumentCaptor<EventEntry>().apply { verify(eventEntryRepository).save(capture()) }
            assertThat(saved.firstValue.eventId).isEqualTo(EventId(EVENT_ID))
            assertThat(saved.firstValue.memberPk).isEqualTo(MEMBER_PK)
        }
    }

    private fun givenEvent(event: Event) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event)
    }

    private fun givenNotEntered() {
        whenever(eventEntryRepository.existsByEventIdAndMemberId(EventId(EVENT_ID), MEMBER_PK)).thenReturn(false)
    }

    private fun givenEnterable() {
        givenNotEntered()
        whenever(eventEntryRepository.save(any())).thenAnswer { it.getArgument<EventEntry>(0) }
    }

    private fun enterAt(instant: Instant, member: Member = member()): MyEventStatusResult {
        val clock = Clock.fixed(instant, ZoneOffset.UTC)
        return EnterEventUseCaseImpl(clock, eventRepository, eventEntryRepository).execute(COMMAND, member)
    }

    private fun assertEventError(errorCode: EventErrorCode, action: () -> Unit) {
        val exception = assertThrows<EventException> { action() }

        assertThat(exception.errorCode).isEqualTo(errorCode)
    }

    private fun entryEvent(
        startedAt: String = PERIOD_START,
        expiredAt: String = PERIOD_END,
        type: EventType = EventType.ENTRY
    ): Event {
        return Event.reconstitute(
            id = EventId(EVENT_ID),
            title = "응모 이벤트",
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

    private fun member(memberId: String? = "entrant", nickname: String? = "응모왕"): Member {
        return Member.reconstitute(
            id = MEMBER_PK,
            memberId = memberId,
            nickname = nickname,
            roleId = null,
            profileImage = "",
            provider = SocialProvider.GOOGLE,
            socialId = "entrant-social",
            email = "entrant@example.com",
            password = null,
            emailVerified = true,
            createdAt = LocalDateTime.parse(PERIOD_START)
        )
    }

    companion object {
        private const val EVENT_ID = 12L
        private const val MEMBER_PK = 7L
        private const val PERIOD_START = "2026-11-25T00:00"
        private const val PERIOD_END = "2026-12-02T00:00"
        private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        private val COMMAND = EnterEventCommand(eventId = EVENT_ID)
        private val IN_PROGRESS_AT: Instant = Instant.parse("2026-11-28T01:00:00Z")
        private val ENDED_AT: Instant = Instant.parse("2026-12-01T15:00:00Z")
    }
}
