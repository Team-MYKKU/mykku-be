package com.example.mykku.event.domain

import com.example.mykku.event.domain.entity.EventParticipation
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("EventParticipation 도메인 엔티티 테스트")
class EventParticipationTest {

    @Nested
    @DisplayName("create 메서드")
    inner class Create {

        @Test
        @DisplayName("정상적으로 이벤트 참여를 생성한다")
        fun `이벤트 참여 생성 - 정상 케이스`() {
            val eventId = EventId(1L)
            val memberId = 100L

            val participation = EventParticipation.create(
                eventId = eventId,
                memberPk = memberId
            )

            assertThat(participation.eventId).isEqualTo(eventId)
            assertThat(participation.memberPk).isEqualTo(memberId)
        }

        @Test
        @DisplayName("이벤트 참여 생성시 id가 0이다")
        fun `이벤트 참여 생성 - id 초기값`() {
            val participation = createEventParticipation()

            assertThat(participation.id.value).isEqualTo(0L)
        }

        @Test
        @DisplayName("이벤트 참여 생성시 createdAt과 updatedAt이 동일하다")
        fun `이벤트 참여 생성 - 시간 동일 검증`() {
            val participation = createEventParticipation()

            assertThat(participation.createdAt).isEqualTo(participation.updatedAt)
        }

        @Test
        @DisplayName("다른 이벤트에 대한 참여를 생성할 수 있다")
        fun `이벤트 참여 생성 - 다른 이벤트`() {
            val eventId1 = EventId(1L)
            val eventId2 = EventId(2L)
            val memberId = 100L

            val participation1 = EventParticipation.create(
                eventId = eventId1,
                memberPk = memberId
            )

            val participation2 = EventParticipation.create(
                eventId = eventId2,
                memberPk = memberId
            )

            assertThat(participation1.eventId).isNotEqualTo(participation2.eventId)
            assertThat(participation1.memberPk).isEqualTo(participation2.memberPk)
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        @DisplayName("저장된 데이터로 EventParticipation을 복원한다")
        fun `복원 - 정상 케이스`() {
            val now = LocalDateTime.now()
            val id = EventParticipationId(1L)
            val eventId = EventId(10L)
            val memberId = 100L

            val participation = EventParticipation.reconstitute(
                id = id,
                eventId = eventId,
                memberPk = memberId,
                createdAt = now,
                updatedAt = now
            )

            assertThat(participation.id).isEqualTo(id)
            assertThat(participation.eventId).isEqualTo(eventId)
            assertThat(participation.memberPk).isEqualTo(memberId)
            assertThat(participation.createdAt).isEqualTo(now)
            assertThat(participation.updatedAt).isEqualTo(now)
        }

        @Test
        @DisplayName("다른 시간으로 복원할 수 있다")
        fun `복원 - 다른 시간`() {
            val createdAt = LocalDateTime.now().minusDays(1)
            val updatedAt = LocalDateTime.now()

            val participation = EventParticipation.reconstitute(
                id = EventParticipationId(1L),
                eventId = EventId(1L),
                memberPk = 100L,
                createdAt = createdAt,
                updatedAt = updatedAt
            )

            assertThat(participation.createdAt).isEqualTo(createdAt)
            assertThat(participation.updatedAt).isEqualTo(updatedAt)
        }

        @Test
        @DisplayName("다양한 회원의 참여를 복원할 수 있다")
        fun `복원 - 다양한 회원`() {
            val now = LocalDateTime.now()
            val eventId = EventId(1L)

            val participation1 = EventParticipation.reconstitute(
                id = EventParticipationId(1L),
                eventId = eventId,
                memberPk = 100L,
                createdAt = now,
                updatedAt = now
            )

            val participation2 = EventParticipation.reconstitute(
                id = EventParticipationId(2L),
                eventId = eventId,
                memberPk = 200L,
                createdAt = now,
                updatedAt = now
            )

            assertThat(participation1.memberPk).isEqualTo(100L)
            assertThat(participation2.memberPk).isEqualTo(200L)
            assertThat(participation1.eventId).isEqualTo(participation2.eventId)
        }

        @Test
        @DisplayName("특정 id로 복원할 수 있다")
        fun `복원 - 특정 id`() {
            val now = LocalDateTime.now()
            val specificId = EventParticipationId(999L)

            val participation = EventParticipation.reconstitute(
                id = specificId,
                eventId = EventId(1L),
                memberPk = 100L,
                createdAt = now,
                updatedAt = now
            )

            assertThat(participation.id.value).isEqualTo(999L)
        }
    }

    @Nested
    @DisplayName("isOwnedBy 메서드")
    inner class IsOwnedBy {

        @Test
        @DisplayName("참여 회원 PK와 같은 회원만 주인이다")
        fun `참여 회원만 주인이다`() {
            val participation = createEventParticipation()

            assertThat(participation.isOwnedBy(100L)).isTrue()
            assertThat(participation.isOwnedBy(101L)).isFalse()
        }

        @Test
        @DisplayName("탈퇴해 회원 PK가 없는(null) 참여는 어느 회원의 것도 아니다")
        fun `탈퇴한 회원의 참여는 누구의 것도 아니다`() {
            val now = LocalDateTime.now()
            val participation = EventParticipation.reconstitute(
                id = EventParticipationId(1L),
                eventId = EventId(1L),
                memberPk = null,
                createdAt = now,
                updatedAt = now
            )

            assertThat(listOf(0L, 1L, 100L).map { participation.isOwnedBy(it) }).containsOnly(false)
        }
    }

    private fun createEventParticipation(): EventParticipation {
        return EventParticipation.create(
            eventId = EventId(1L),
            memberPk = 100L
        )
    }
}
