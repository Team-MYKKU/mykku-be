package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.GetEventWinnerSelectionQuery
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.Clock
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("어드민 당첨자 화면 UseCase 단위 테스트(유형·응모자 수)")
class GetEventWinnerSelectionUseCaseImplTest {

    @Mock
    private lateinit var eventRepository: EventRepository

    @Mock
    private lateinit var eventWinnerRepository: EventWinnerRepository

    @Mock
    private lateinit var eventParticipationRepository: EventParticipationRepository

    @Mock
    private lateinit var memberRepository: MemberRepository

    @Mock
    private lateinit var eventEntryRepository: EventEntryRepository

    private var clock: Clock = Clock.systemDefaultZone()

    private val useCase: GetEventWinnerSelectionUseCaseImpl
        get() = GetEventWinnerSelectionUseCaseImpl(
            clock,
            eventRepository,
            eventWinnerRepository,
            eventParticipationRepository,
            memberRepository,
            eventEntryRepository
        )

    @Test
    @DisplayName("ENTRY 이벤트는 유형과 그 이벤트의 응모 행 수(탈퇴자 행 포함)를 싣는다")
    fun `응모 이벤트의 응모자 수`() {
        givenEvent(EventType.ENTRY)
        whenever(eventEntryRepository.countByEventIds(listOf(EventId(EVENT_ID)))).thenReturn(mapOf(EVENT_ID to 5))

        val result = useCase.execute(GetEventWinnerSelectionQuery(EVENT_ID))

        assertThat(result.type).isEqualTo(EventType.ENTRY)
        assertThat(result.entrantCount).isEqualTo(5)
        assertThat(result.winnerMemberIds).isEmpty()
        assertThat(result.withdrawnWinnerCount).isZero()
    }

    @Test
    @DisplayName("응모가 없는 ENTRY 이벤트는 응모자 수가 0이다")
    fun `응모 없는 응모 이벤트`() {
        givenEvent(EventType.ENTRY)
        whenever(eventEntryRepository.countByEventIds(listOf(EventId(EVENT_ID)))).thenReturn(emptyMap())

        assertThat(useCase.execute(GetEventWinnerSelectionQuery(EVENT_ID)).entrantCount).isZero()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventType::class, names = ["ENTRY"], mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("ENTRY가 아닌 이벤트는 유형을 싣고 응모자 수는 0이며 응모 기록을 읽지 않는다")
    fun `응모 이벤트가 아님`(type: EventType) {
        givenEvent(type)

        val result = useCase.execute(GetEventWinnerSelectionQuery(EVENT_ID))

        assertThat(result.type).isEqualTo(type)
        assertThat(result.entrantCount).isZero()
        verifyNoInteractions(eventEntryRepository)
    }

    @Test
    @DisplayName("마감 시각과 같은 순간이면 선정 가능(winnerSelectable=true)이고 상태는 EXPIRED다")
    fun `마감 시각과 같으면 선정 가능`() {
        givenEvent(EventType.ENTRY)
        clock = MutableClock.fixedAt(EXPIRED_AT)

        val result = useCase.execute(GetEventWinnerSelectionQuery(EVENT_ID))

        assertThat(result.winnerSelectable).isTrue()
        assertThat(result.status).isEqualTo(EventStatusType.EXPIRED)
    }

    @Test
    @DisplayName("마감 1ns 전이면 선정 불가(winnerSelectable=false)이고 상태는 ACTIVE다")
    fun `마감 1ns 전이면 선정 불가`() {
        givenEvent(EventType.ENTRY)
        clock = MutableClock.fixedAt(EXPIRED_AT.minusNanos(1))

        val result = useCase.execute(GetEventWinnerSelectionQuery(EVENT_ID))

        assertThat(result.winnerSelectable).isFalse()
        assertThat(result.status).isEqualTo(EventStatusType.ACTIVE)
    }

    private fun givenEvent(type: EventType) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event(type))
        whenever(eventWinnerRepository.findByEventId(EventId(EVENT_ID))).thenReturn(emptyList())
    }

    private fun event(type: EventType): Event {
        return Event.reconstitute(
            id = EventId(EVENT_ID),
            title = "당첨자 이벤트",
            subTitle = null,
            description = null,
            startedAt = STARTED_AT,
            expiredAt = EXPIRED_AT,
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            type = type,
            googleFormUrl = "https://forms.gle/abc123".takeIf { type == EventType.GOOGLE_FORM },
            status = EventStatusType.ACTIVE,
            createdAt = STARTED_AT,
            updatedAt = STARTED_AT,
            visibility = ContentVisibility.PUBLIC
        )
    }

    companion object {
        private const val EVENT_ID = 21L
        private val STARTED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 1, 0, 0)
        private val EXPIRED_AT: LocalDateTime = STARTED_AT.plusDays(7)
    }
}
