package com.example.mykku.event.application.usecase

import com.example.mykku.event.application.dto.SetEventWinnersCommand
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("이벤트 당첨자 저장 UseCase 마감 경계 단위 테스트")
class SetEventWinnersUseCaseImplTest {

    @Mock
    private lateinit var eventRepository: EventRepository

    @Mock
    private lateinit var eventParticipationRepository: EventParticipationRepository

    @Mock
    private lateinit var eventWinnerRepository: EventWinnerRepository

    @Mock
    private lateinit var memberRepository: MemberRepository

    private fun useCase(now: LocalDateTime) = SetEventWinnersUseCaseImpl(
        MutableClock.fixedAt(now),
        eventRepository,
        eventParticipationRepository,
        eventWinnerRepository,
        memberRepository
    )

    @ParameterizedTest(name = "{displayName} [dryRun={0}]")
    @ValueSource(booleans = [true, false])
    @DisplayName("마감 1ns 전이면 dryRun과 상관없이 다른 검증보다 먼저 EV103이고 회원·당첨자를 읽지 않는다")
    fun `마감 1ns 전이면 EV103`(dryRun: Boolean) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event())

        val exception = assertThrows<EventException> {
            useCase(EXPIRED_AT.minusNanos(1)).execute(SetEventWinnersCommand(EVENT_ID, emptyList(), dryRun))
        }

        assertThat(exception.errorCode).isEqualTo(EventErrorCode.EVENT_NOT_EXPIRED)
        verifyNoInteractions(memberRepository, eventWinnerRepository, eventParticipationRepository)
    }

    @ParameterizedTest(name = "{displayName} [dryRun={0}]")
    @ValueSource(booleans = [true, false])
    @DisplayName("마감 시각과 같은 순간이면 dryRun과 상관없이 종료로 보고 다음 검증(빈 목록 EV401)으로 넘어간다")
    fun `마감 시각과 같으면 종료로 본다`(dryRun: Boolean) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event())

        val exception = assertThrows<EventException> {
            useCase(EXPIRED_AT).execute(SetEventWinnersCommand(EVENT_ID, listOf(" "), dryRun))
        }

        assertThat(exception.errorCode).isEqualTo(EventErrorCode.EMPTY_WINNERS)
    }

    private fun event(): Event = Event.reconstitute(
        id = EventId(EVENT_ID),
        title = "당첨자 이벤트",
        subTitle = null,
        description = null,
        startedAt = EXPIRED_AT.minusDays(7),
        expiredAt = EXPIRED_AT,
        thumbnailUrl = "https://example.com/thumbnail.jpg",
        type = EventType.ENTRY,
        googleFormUrl = null,
        status = EventStatusType.ACTIVE,
        createdAt = EXPIRED_AT.minusDays(8),
        updatedAt = EXPIRED_AT.minusDays(8)
    )

    private companion object {
        const val EVENT_ID = 31L
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 8, 12, 34, 56, 123_456_789)
    }
}
