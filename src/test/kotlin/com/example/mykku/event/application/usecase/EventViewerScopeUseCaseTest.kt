package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.application.dto.GetEventQuery
import com.example.mykku.event.application.dto.GetEventWinnerAnnouncementQuery
import com.example.mykku.event.application.dto.GetEventWinnersQuery
import com.example.mykku.event.application.dto.GetMyAwardEventsQuery
import com.example.mykku.event.application.dto.GetMyEventStatusQuery
import com.example.mykku.event.application.dto.GetMyEventWinnerStatusQuery
import com.example.mykku.event.application.dto.GetMyParticipatedEventsQuery
import com.example.mykku.event.application.port.output.EventAttendanceRepository
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventImageRepository
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerAnnouncementRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.entity.EventWinnerAnnouncement
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.application.port.output.MemberRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageRequest
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("이벤트 조회 UseCase 보는 범위 단위 테스트 - 앱 전용 포트는 어드민 범위를 거부하고, 함께 쓰는 포트는 어드민 범위로 모두 본다")
class EventViewerScopeUseCaseTest {

    @Mock private lateinit var eventRepository: EventRepository
    @Mock private lateinit var eventImageRepository: EventImageRepository
    @Mock private lateinit var eventWinnerRepository: EventWinnerRepository
    @Mock private lateinit var eventAttendanceRepository: EventAttendanceRepository
    @Mock private lateinit var eventEntryRepository: EventEntryRepository
    @Mock private lateinit var eventParticipationRepository: EventParticipationRepository
    @Mock private lateinit var eventWinnerAnnouncementRepository: EventWinnerAnnouncementRepository
    @Mock private lateinit var memberRepository: MemberRepository

    private val clock: Clock = Clock.systemDefaultZone()

    @AfterEach
    fun noRepositoryCalls() {
        verifyNoInteractions(eventImageRepository, eventAttendanceRepository, eventEntryRepository)
    }

    @Test
    @DisplayName("상세·내 상태는 어드민 범위면 이벤트를 읽기 전에 IllegalStateException이다")
    fun `상세와 내 상태`() {
        assertThrows<IllegalStateException> {
            GetEventUseCaseImpl(clock, eventRepository, eventImageRepository, eventWinnerRepository)
                .execute(GetEventQuery(EVENT_ID, MEMBER_PK, ViewerScope.ADMIN))
        }
        assertThrows<IllegalStateException> {
            GetMyEventStatusUseCaseImpl(clock, eventRepository, eventAttendanceRepository, eventEntryRepository)
                .execute(GetMyEventStatusQuery(EVENT_ID, MEMBER_PK, ViewerScope.ADMIN))
        }
        verifyNoInteractions(eventRepository, eventWinnerRepository)
    }

    @Test
    @DisplayName("내 당첨 상태·당첨자 목록은 어드민 범위면 이벤트를 읽기 전에 IllegalStateException이다")
    fun `내 당첨 상태와 당첨자`() {
        assertThrows<IllegalStateException> {
            GetMyEventWinnerStatusUseCaseImpl(eventRepository, eventWinnerRepository)
                .execute(GetMyEventWinnerStatusQuery(EVENT_ID, MEMBER_PK, ViewerScope.ADMIN))
        }
        assertThrows<IllegalStateException> {
            val useCase = GetEventWinnersUseCaseImpl(
                eventRepository, eventWinnerRepository, eventParticipationRepository, memberRepository
            )
            useCase.execute(GetEventWinnersQuery(EVENT_ID, ViewerScope.ADMIN))
        }
        verifyNoInteractions(eventRepository, eventWinnerRepository, eventParticipationRepository, memberRepository)
    }

    @Test
    @DisplayName("내 당첨·내 참여 목록은 어드민 범위면 목록을 읽기 전에 IllegalStateException이다")
    fun `내 당첨과 내 참여 목록`() {
        assertThrows<IllegalStateException> {
            GetMyAwardEventsUseCaseImpl(eventWinnerRepository, eventRepository)
                .execute(GetMyAwardEventsQuery(MEMBER_PK, PAGE, ViewerScope.ADMIN))
        }
        assertThrows<IllegalStateException> {
            GetMyParticipatedEventsUseCaseImpl(clock, eventRepository, eventWinnerRepository, memberRepository)
                .execute(GetMyParticipatedEventsQuery(MEMBER_PK, PAGE, ViewerScope.ADMIN))
        }
        verifyNoInteractions(eventRepository, eventWinnerRepository, memberRepository)
    }

    @Test
    @DisplayName("어드민이 함께 쓰는 발표 공지 UseCase는 어드민 범위로 비공개 이벤트의 공지도 읽는다")
    fun `발표 공지는 어드민 범위로 비공개도 읽는다`() {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event(ContentVisibility.PRIVATE))
        whenever(eventWinnerAnnouncementRepository.findByEventId(EventId(EVENT_ID))).thenReturn(announcement())

        val result = GetEventWinnerAnnouncementUseCaseImpl(eventRepository, eventWinnerAnnouncementRepository)
            .execute(GetEventWinnerAnnouncementQuery(EVENT_ID, ViewerScope.ADMIN))

        assertThat(result.title).isEqualTo("발표")
    }

    private fun event(visibility: ContentVisibility): Event = Event.reconstitute(
        id = EventId(EVENT_ID), title = "이벤트", subTitle = null, description = null, startedAt = AT,
        expiredAt = AT.plusDays(1), thumbnailUrl = "https://example.com/t.jpg", type = EventType.GENERAL,
        googleFormUrl = null, status = EventStatusType.WINNER_SELECTED, createdAt = AT, updatedAt = AT,
        visibility = visibility
    )

    private fun announcement(): EventWinnerAnnouncement =
        EventWinnerAnnouncement.create(EventId(EVENT_ID), "발표", "내용", LocalDate.of(2026, 12, 2))

    private companion object {
        const val EVENT_ID = 7L
        const val MEMBER_PK = 3L
        val PAGE: PageRequest = PageRequest.of(0, 20)
        val AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
