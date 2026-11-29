package com.example.mykku.event.domain

import com.example.mykku.event.domain.entity.EventEntry
import com.example.mykku.event.domain.vo.EventEntryId
import com.example.mykku.event.domain.vo.EventId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("EventEntry 도메인 엔티티 테스트")
class EventEntryTest {

    @Test
    @DisplayName("새 응모는 id 0으로 이벤트·회원을 담는다")
    fun `생성 - 새 응모`() {
        val entry = EventEntry.create(EventId(3L), memberId = 7L)

        assertThat(entry.id).isEqualTo(EventEntryId(0L))
        assertThat(entry.eventId).isEqualTo(EventId(3L))
        assertThat(entry.memberId).isEqualTo(7L)
    }

    @Test
    @DisplayName("저장된 응모는 id·이벤트·회원 그대로 복원하고, 탈퇴한 회원의 응모는 회원 없이(null) 복원한다")
    fun `복원 - 저장된 응모와 탈퇴한 회원`() {
        val entry = EventEntry.reconstitute(EventEntryId(9L), EventId(3L), 7L)
        val withdrawn = EventEntry.reconstitute(EventEntryId(10L), EventId(3L), null)

        assertThat(entry.id).isEqualTo(EventEntryId(9L))
        assertThat(entry.eventId).isEqualTo(EventId(3L))
        assertThat(entry.memberId).isEqualTo(7L)
        assertThat(withdrawn.id).isEqualTo(EventEntryId(10L))
        assertThat(withdrawn.memberId).isNull()
    }
}
