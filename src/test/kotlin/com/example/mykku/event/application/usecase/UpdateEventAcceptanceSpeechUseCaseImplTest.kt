package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.application.dto.UpdateEventAcceptanceSpeechCommand
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.entity.EventParticipation
import com.example.mykku.event.domain.entity.EventWinner
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.domain.vo.EventWinnerId
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("이벤트 수상 소감 등록 UseCase 단위 테스트 - 어드민 범위 거부, 당첨 행·공개 상태·본인 확인 순서, 거부하면 저장하지 않음")
class UpdateEventAcceptanceSpeechUseCaseImplTest {

    @Mock private lateinit var eventWinnerRepository: EventWinnerRepository
    @Mock private lateinit var eventRepository: EventRepository
    @Mock private lateinit var eventParticipationRepository: EventParticipationRepository

    @Test
    @DisplayName("어드민 범위면 당첨 행을 읽기 전에 IllegalStateException이다")
    fun `어드민 범위는 읽기 전에 거부한다`() {
        assertThrows<IllegalStateException> { useCase().execute(command(ViewerScope.ADMIN)) }

        verifyNoInteractions(eventWinnerRepository, eventRepository, eventParticipationRepository)
    }

    @Test
    @DisplayName("당첨 행이 없으면 EV002이고 이벤트·참여를 읽지 않는다")
    fun `당첨 행이 없으면 EV002다`() {
        whenever(eventWinnerRepository.findById(WINNER_ID)).thenReturn(null)

        assertErrorCode(EventErrorCode.EVENT_WINNER_NOT_FOUND)

        verifyNoInteractions(eventRepository, eventParticipationRepository)
    }

    @Test
    @DisplayName("당첨 행의 이벤트를 읽지 못하면 당첨 행이 없는 것과 같은 EV002이고 참여를 읽지 않는다")
    fun `이벤트를 읽지 못하면 EV002다`() {
        whenever(eventWinnerRepository.findById(WINNER_ID)).thenReturn(winner())
        whenever(eventRepository.findById(EVENT_ID)).thenReturn(null)

        assertErrorCode(EventErrorCode.EVENT_WINNER_NOT_FOUND)

        verifyNoInteractions(eventParticipationRepository)
        assertNotSaved()
    }

    @ParameterizedTest(name = "{0}이 {1} 이벤트의 당첨 행")
    @CsvSource("GENERAL, TESTER_ONLY", "GENERAL, PRIVATE", "TESTER, PRIVATE")
    @DisplayName("보는 범위 밖 이벤트의 당첨 행은 EV002이고 참여를 읽지 않고 저장하지 않는다")
    fun `보는 범위 밖 이벤트의 당첨 행은 EV002다`(scope: ViewerScope, visibility: ContentVisibility) {
        whenever(eventWinnerRepository.findById(WINNER_ID)).thenReturn(winner())
        whenever(eventRepository.findById(EVENT_ID)).thenReturn(event(visibility))

        assertErrorCode(EventErrorCode.EVENT_WINNER_NOT_FOUND, scope)

        verifyNoInteractions(eventParticipationRepository)
        assertNotSaved()
    }

    @Test
    @DisplayName("참여 행을 읽지 못하면 EV302이고 저장하지 않는다(콘테스트 소감의 참여 없음과 같은 모양)")
    fun `참여 행을 읽지 못하면 EV302다`() {
        givenVisibleWinner()
        whenever(eventParticipationRepository.findById(PARTICIPATION_ID)).thenReturn(null)

        assertErrorCode(EventErrorCode.EVENT_PARTICIPATION_NOT_FOUND)

        assertNotSaved()
    }

    @Test
    @DisplayName("참여 회원이 요청 회원이 아니거나 탈퇴해 없으면 EV201이고 저장하지 않는다")
    fun `본인이 아니면 EV201이다`() {
        givenVisibleWinner()
        whenever(eventParticipationRepository.findById(PARTICIPATION_ID))
            .thenReturn(participation(OTHER_PK), participation(null))

        assertErrorCode(EventErrorCode.NOT_EVENT_WINNER_OWNER)
        assertErrorCode(EventErrorCode.NOT_EVENT_WINNER_OWNER)

        assertNotSaved(calls = 2)
    }

    @Test
    @DisplayName("본인이면 요청 소감으로 저장하고, 응답은 저장한 뒤 돌려받은 당첨 행의 ID와 소감이다")
    fun `본인이면 저장한 값으로 응답한다`() {
        givenVisibleWinner()
        whenever(eventParticipationRepository.findById(PARTICIPATION_ID)).thenReturn(participation(MEMBER_PK))
        whenever(eventWinnerRepository.updateAcceptanceSpeech(WINNER_ID, SPEECH)).thenReturn(winner("저장된 소감"))

        val result = useCase().execute(command())

        assertThat(result.winnerId).isEqualTo(WINNER_ID.value)
        assertThat(result.acceptanceSpeech).isEqualTo("저장된 소감")
    }

    private fun useCase() =
        UpdateEventAcceptanceSpeechUseCaseImpl(eventWinnerRepository, eventRepository, eventParticipationRepository)

    private fun givenVisibleWinner() {
        whenever(eventWinnerRepository.findById(WINNER_ID)).thenReturn(winner())
        whenever(eventRepository.findById(EVENT_ID)).thenReturn(event(ContentVisibility.PUBLIC))
    }

    private fun assertNotSaved(calls: Int = 1) {
        verify(eventWinnerRepository, times(calls)).findById(WINNER_ID)
        verifyNoMoreInteractions(eventWinnerRepository)
    }

    private fun assertErrorCode(errorCode: EventErrorCode, scope: ViewerScope = ViewerScope.GENERAL) {
        val exception = assertThrows<EventException> { useCase().execute(command(scope)) }
        assertThat(exception.errorCode).isEqualTo(errorCode)
    }

    private fun command(scope: ViewerScope = ViewerScope.GENERAL) =
        UpdateEventAcceptanceSpeechCommand(WINNER_ID.value, MEMBER_PK, SPEECH, scope)

    private fun winner(speech: String = ""): EventWinner = EventWinner.reconstitute(
        id = WINNER_ID, eventId = EVENT_ID, participationId = PARTICIPATION_ID, acceptanceSpeech = speech,
        createdAt = AT, updatedAt = AT
    )

    private fun participation(memberPk: Long?): EventParticipation = EventParticipation.reconstitute(
        id = PARTICIPATION_ID, eventId = EVENT_ID, memberPk = memberPk, createdAt = AT, updatedAt = AT
    )

    private fun event(visibility: ContentVisibility): Event = Event.reconstitute(
        id = EVENT_ID, title = "이벤트", subTitle = null, description = null, startedAt = AT,
        expiredAt = AT.plusDays(1), thumbnailUrl = "https://example.com/t.jpg", type = EventType.GENERAL,
        googleFormUrl = null, status = EventStatusType.WINNER_SELECTED, createdAt = AT, updatedAt = AT,
        visibility = visibility
    )

    private companion object {
        val WINNER_ID = EventWinnerId(11L)
        val EVENT_ID = EventId(22L)
        val PARTICIPATION_ID = EventParticipationId(33L)
        const val MEMBER_PK = 44L
        const val OTHER_PK = 55L
        const val SPEECH = "새 소감"
        val AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
