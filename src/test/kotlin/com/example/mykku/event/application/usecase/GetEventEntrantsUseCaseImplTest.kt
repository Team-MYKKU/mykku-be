package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.EventEntrantItem
import com.example.mykku.event.application.dto.EventEntrantResult
import com.example.mykku.event.application.dto.EventEntrantsResult
import com.example.mykku.event.application.dto.GetEventEntrantsQuery
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.application.dto.MemberIdentityItem
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@ExtendWith(MockitoExtension::class)
@DisplayName("어드민 응모자 목록 UseCase 단위 테스트")
class GetEventEntrantsUseCaseImplTest {

    @Mock
    private lateinit var eventRepository: EventRepository

    @Mock
    private lateinit var eventEntryRepository: EventEntryRepository

    @Mock
    private lateinit var memberRepository: MemberRepository

    @InjectMocks
    private lateinit var useCase: GetEventEntrantsUseCaseImpl

    @Test
    @DisplayName("이벤트가 없으면 EV001이고 응모 기록을 읽지 않는다")
    fun `없는 이벤트`() {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(null)

        assertEventError(EventErrorCode.EVENT_NOT_FOUND) { useCase.execute(QUERY) }

        verifyNoInteractions(eventEntryRepository, memberRepository)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(value = EventType::class, names = ["ENTRY"], mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("유형이 ENTRY가 아니면 EV108이고 응모 기록을 읽지 않는다")
    fun `유형 불일치`(type: EventType) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event(type))

        assertEventError(EventErrorCode.EVENT_TYPE_MISMATCH) { useCase.execute(QUERY) }

        verifyNoInteractions(eventEntryRepository, memberRepository)
    }

    @Test
    @DisplayName(
        "응모 순서대로 아이디·닉네임을 채우고, 탈퇴자(회원 PK 없음)와 조회 사이 사라진 회원은 탈퇴로 보이며, " +
            "추첨 대상은 아이디·닉네임이 모두 있는 회원뿐이다"
    )
    fun `응모자 행 매핑`() {
        val entries = listOf(101L to 7L, 102L to null, 103L to 8L, 104L to 9L, 105L to 7L, 106L to 10L)
        givenEntrants(entries.map { (entryId, memberPk) -> item(entryId, memberPk) })
        val found = listOf(identity(9L, null, "아이디없음"), identity(7L, "entrant7", "응모왕"), identity(10L, "nonick", null))
        whenever(memberRepository.findIdentitiesByIds(listOf(7L, 8L, 9L, 10L).map { MemberPk(it) })).thenReturn(found)

        val result = useCase.execute(QUERY)

        assertThat(result.content).containsExactly(
            entrant(101, "entrant7", "응모왕", withdrawn = false, drawEligible = true),
            entrant(102, null, null, withdrawn = true, drawEligible = false),
            entrant(103, null, null, withdrawn = true, drawEligible = false),
            entrant(104, null, "아이디없음", withdrawn = false, drawEligible = false),
            entrant(105, "entrant7", "응모왕", withdrawn = false, drawEligible = true),
            entrant(106, "nonick", null, withdrawn = false, drawEligible = false)
        )
    }

    @Test
    @DisplayName("이벤트 제목·기간과 페이지 정보(페이지·크기·전체 건수·전체 페이지·마지막 여부)를 그대로 싣는다")
    fun `머리와 페이지 정보`() {
        givenEntrants(emptyList())

        val result = useCase.execute(QUERY)

        assertThat(result).isEqualTo(
            EventEntrantsResult(
                eventId = EVENT_ID, title = "응모 이벤트",
                startedAt = LocalDateTime.parse(PERIOD_START), expiredAt = LocalDateTime.parse(PERIOD_END),
                content = emptyList(), page = 1, size = 10, totalElements = 25, totalPages = 3, isLast = false
            )
        )
    }

    private fun givenEntrants(items: List<EventEntrantItem>) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event(EventType.ENTRY))
        whenever(eventEntryRepository.findEntrants(EventId(EVENT_ID), PAGEABLE))
            .thenReturn(PageImpl(items, PAGEABLE, TOTAL_ENTRANTS))
    }

    private fun assertEventError(errorCode: EventErrorCode, action: () -> Unit) {
        val exception = assertThrows<EventException> { action() }

        assertThat(exception.errorCode).isEqualTo(errorCode)
    }

    private fun item(entryId: Long, memberPk: Long?): EventEntrantItem {
        return EventEntrantItem(entryId = entryId, memberPk = memberPk, enteredAt = enteredAt(entryId))
    }

    private fun enteredAt(entryId: Long): LocalDateTime = ENTERED_AT.plusSeconds(entryId)

    private fun event(type: EventType): Event {
        return Event.reconstitute(
            id = EventId(EVENT_ID),
            title = "응모 이벤트",
            subTitle = null,
            description = null,
            startedAt = LocalDateTime.parse(PERIOD_START),
            expiredAt = LocalDateTime.parse(PERIOD_END),
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            type = type,
            googleFormUrl = "https://forms.gle/abc123".takeIf { type == EventType.GOOGLE_FORM },
            status = EventStatusType.ACTIVE,
            createdAt = LocalDateTime.parse(PERIOD_START),
            updatedAt = LocalDateTime.parse(PERIOD_START),
            visibility = ContentVisibility.PUBLIC
        )
    }

    private fun identity(pk: Long, memberId: String?, nickname: String?): MemberIdentityItem {
        return MemberIdentityItem(id = pk, memberId = memberId, nickname = nickname)
    }

    private fun entrant(
        entryId: Long,
        memberId: String?,
        nickname: String?,
        withdrawn: Boolean,
        drawEligible: Boolean
    ): EventEntrantResult {
        return EventEntrantResult(entryId, memberId, nickname, withdrawn, drawEligible, enteredAt(entryId))
    }

    companion object {
        private const val EVENT_ID = 12L
        private const val TOTAL_ENTRANTS = 25L
        private const val PERIOD_START = "2026-11-25T00:00"
        private const val PERIOD_END = "2026-12-02T00:00"
        private val PAGEABLE = PageRequest.of(1, 10)
        private val QUERY = GetEventEntrantsQuery(eventId = EVENT_ID, pageable = PAGEABLE)
        private val ENTERED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 26, 9, 0, 0, 123_456_000)
    }
}
