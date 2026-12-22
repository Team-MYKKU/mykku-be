package com.example.mykku.event.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.domain.entity.EventParticipation
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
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
    }

    @Nested
    @DisplayName("findById 메서드")
    inner class FindById {

        @Test
        @DisplayName("참여 ID로 이벤트와 회원 PK를 담은 참여를 조회하고, 없는 ID면 null이다")
        fun `참여 ID로 조회`() {
            val participation = createEventParticipation(EventId(savedEvent.id!!), savedMember.id)
            val saved = eventParticipationRepository.save(participation)
            flushAndClear()

            val found = eventParticipationRepository.findById(saved.id)!!

            assertThat(listOf(found.id, found.eventId)).containsExactly(saved.id, EventId(savedEvent.id!!))
            assertThat(found.memberPk).isEqualTo(savedMember.id)
            assertThat(eventParticipationRepository.findById(EventParticipationId(999_999L))).isNull()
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
            memberPk = memberId
        )
    }
}
