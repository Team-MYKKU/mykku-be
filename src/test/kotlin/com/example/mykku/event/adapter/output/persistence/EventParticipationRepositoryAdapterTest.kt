package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.domain.entity.EventParticipation
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@DisplayName("EventParticipationRepositoryAdapter 통합 테스트")
class EventParticipationRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var eventParticipationRepository: EventParticipationRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    private lateinit var savedEvent: EventJpaEntity
    private lateinit var savedMember: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        savedEvent = eventJpaRepository.save(createEventJpaEntity())
        savedMember = createAndSaveMember(memberId = "testMember1")
    }

    @Nested
    @DisplayName("save 메서드")
    inner class Save {

        @Test
        @DisplayName("이벤트 참여를 저장하고 ID가 생성된다")
        fun `이벤트 참여 저장 - 정상 케이스`() {
            val participation = createEventParticipation(
                eventId = EventId(savedEvent.id!!),
                memberId = savedMember.id
            )

            val savedParticipation = eventParticipationRepository.save(participation)

            assertThat(savedParticipation.id.value).isGreaterThan(0)
            assertThat(savedParticipation.eventId.value).isEqualTo(savedEvent.id)
        }

        @Test
        @DisplayName("존재하지 않는 이벤트에 참여하면 예외가 발생한다")
        fun `이벤트 참여 저장 - 존재하지 않는 이벤트`() {
            val participation = createEventParticipation(
                eventId = EventId(999999L),
                memberId = savedMember.id
            )

            assertThatThrownBy {
                eventParticipationRepository.save(participation)
            }.isInstanceOf(EventException::class.java)
                .extracting("errorCode")
                .isEqualTo(EventErrorCode.EVENT_NOT_FOUND)
        }

        @Test
        @DisplayName("존재하지 않는 회원이 참여하면 예외가 발생한다")
        fun `이벤트 참여 저장 - 존재하지 않는 회원`() {
            val participation = createEventParticipation(
                eventId = EventId(savedEvent.id!!),
                memberId = 999999L
            )

            assertThatThrownBy {
                eventParticipationRepository.save(participation)
            }.isInstanceOf(MemberException::class.java)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("findEventsByMemberId 메서드")
    inner class FindEventsByMemberId {

        @Test
        @DisplayName("회원이 참여한 이벤트 목록을 조회한다")
        fun `회원 참여 이벤트 조회 - 정상 케이스`() {
            saveParticipation(savedEvent, savedMember)
            val pageable = PageRequest.of(0, 10)

            val page = eventParticipationRepository.findEventsByMemberId(savedMember.id, pageable)

            assertThat(page.content).hasSize(1)
            assertThat(page.content[0].id.value).isEqualTo(savedEvent.id)
        }

        @Test
        @DisplayName("여러 이벤트에 참여한 회원의 이벤트 목록을 조회한다")
        fun `회원 참여 이벤트 조회 - 여러 이벤트`() {
            val event2 = eventJpaRepository.save(createEventJpaEntity())
            val event3 = eventJpaRepository.save(createEventJpaEntity())
            saveParticipation(savedEvent, savedMember)
            saveParticipation(event2, savedMember)
            saveParticipation(event3, savedMember)
            val pageable = PageRequest.of(0, 10)

            val page = eventParticipationRepository.findEventsByMemberId(savedMember.id, pageable)

            assertThat(page.content).hasSize(3)
        }

        @Test
        @DisplayName("존재하지 않는 회원 ID로 조회하면 예외가 발생한다")
        fun `회원 참여 이벤트 조회 - 존재하지 않는 회원`() {
            val pageable = PageRequest.of(0, 10)

            assertThatThrownBy {
                eventParticipationRepository.findEventsByMemberId(999999L, pageable)
            }.isInstanceOf(MemberException::class.java)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        }

        @Test
        @DisplayName("참여한 이벤트가 없으면 빈 페이지를 반환한다")
        fun `회원 참여 이벤트 조회 - 참여 이벤트 없음`() {
            val pageable = PageRequest.of(0, 10)

            val page = eventParticipationRepository.findEventsByMemberId(savedMember.id, pageable)

            assertThat(page.content).isEmpty()
        }

        @Test
        @DisplayName("다른 회원의 참여는 회원 참여 이벤트 목록과 totalElements에 들어가지 않는다")
        fun `회원 참여 이벤트 조회 - 다른 회원의 참여는 제외한다`() {
            val otherMember = createAndSaveMember(
                memberId = "otherMember1",
                email = "other@example.com",
                socialId = "67890"
            )
            val myEvent = eventJpaRepository.save(createEventJpaEntity())
            val othersEvent = eventJpaRepository.save(createEventJpaEntity())
            listOf(savedEvent, myEvent).forEach { saveParticipation(it, savedMember) }
            listOf(savedEvent, othersEvent).forEach { saveParticipation(it, otherMember) }
            flushAndClear()

            val page = eventParticipationRepository.findEventsByMemberId(savedMember.id, PageRequest.of(0, 10))

            assertThat(page.content.map { it.id.value }).containsExactlyInAnyOrder(savedEvent.id!!, myEvent.id!!)
            assertThat(page.totalElements).isEqualTo(2)
        }
    }

    private fun createEventJpaEntity(): EventJpaEntity {
        return EventJpaEntity(
            title = "테스트 이벤트",
            description = "테스트 이벤트 설명",
            startedAt = LocalDateTime.now(),
            expiredAt = LocalDateTime.now().plusDays(7),
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            status = EventStatusType.ACTIVE
        )
    }

    private fun createEventParticipation(eventId: EventId, memberId: Long): EventParticipation {
        return EventParticipation.create(
            eventId = eventId,
            memberId = memberId
        )
    }

    private fun saveParticipation(event: EventJpaEntity, member: MemberJpaEntity) {
        val participation = createEventParticipation(
            eventId = EventId(event.id!!),
            memberId = member.id
        )
        eventParticipationRepository.save(participation)
    }
}
