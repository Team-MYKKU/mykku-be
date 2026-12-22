package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.SetEventWinnersCommand
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.entity.EventParticipation
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import com.example.mykku.util.MutableClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("이벤트 당첨자 저장 UseCase 마감 경계·참여 저장 전 회원 확인 단위 테스트")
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
        stubEvent(dryRun)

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
        stubEvent(dryRun)

        val exception = assertThrows<EventException> {
            useCase(EXPIRED_AT).execute(SetEventWinnersCommand(EVENT_ID, listOf(" "), dryRun))
        }

        assertThat(exception.errorCode).isEqualTo(EventErrorCode.EMPTY_WINNERS)
    }

    @Test
    @DisplayName("참여가 없는 당첨자는 저장 직전에 회원을 다시 확인하고, 없으면 MB001이고 참여·당첨을 저장하지 않는다")
    fun `참여 저장 직전 회원이 없으면 MB001`() {
        stubWinnerSelection()

        val exception = assertThrows<MemberException> {
            useCase(EXPIRED_AT).execute(SetEventWinnersCommand(EVENT_ID, listOf("winner"), false))
        }

        assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        verify(eventParticipationRepository, never()).save(any())
        verify(eventWinnerRepository, never()).saveAll(any())
    }

    @Test
    @DisplayName("참여가 없는 당첨자는 회원 확인 → 참여 저장 → 당첨 저장 순서다")
    fun `회원 확인 뒤 참여를 저장한다`() {
        stubWinnerSelection()
        whenever(memberRepository.findById(MemberPk.of(MEMBER_PK))).thenReturn(member())
        whenever(eventParticipationRepository.save(any())).thenAnswer { it.getArgument<EventParticipation>(0) }

        useCase(EXPIRED_AT).execute(SetEventWinnersCommand(EVENT_ID, listOf("winner"), false))

        inOrder(memberRepository, eventParticipationRepository, eventWinnerRepository) {
            verify(memberRepository).findById(MemberPk.of(MEMBER_PK))
            verify(eventParticipationRepository).save(any())
            verify(eventWinnerRepository).saveAll(any())
        }
    }

    private fun stubEvent(dryRun: Boolean) {
        if (dryRun) {
            whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event())
            return
        }
        whenever(eventRepository.findByIdForUpdate(EventId(EVENT_ID))).thenReturn(event())
    }

    private fun stubWinnerSelection() {
        whenever(eventRepository.findByIdForUpdate(EventId(EVENT_ID))).thenReturn(event())
        whenever(memberRepository.findByMemberIds(listOf("winner"))).thenReturn(listOf(member()))
        whenever(eventParticipationRepository.findAllByEventId(EventId(EVENT_ID))).thenReturn(emptyList())
        whenever(eventWinnerRepository.findByEventId(EventId(EVENT_ID))).thenReturn(emptyList())
    }

    private fun member(): Member = Member.reconstitute(
        id = MEMBER_PK,
        memberId = "winner",
        nickname = "당첨자",
        roleId = null,
        profileImage = "",
        provider = SocialProvider.EMAIL,
        socialId = null,
        email = "winner@example.com",
        password = "encoded",
        emailVerified = true,
        createdAt = EXPIRED_AT.minusDays(30)
    )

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
        updatedAt = EXPIRED_AT.minusDays(8),
        visibility = ContentVisibility.PUBLIC
    )

    private companion object {
        const val EVENT_ID = 31L
        const val MEMBER_PK = 5L
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 8, 12, 34, 56, 123_456_789)
    }
}
