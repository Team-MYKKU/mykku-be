package com.example.mykku.event.application.port.output

import com.example.mykku.event.domain.entity.EventWinnerAnnouncement
import com.example.mykku.event.domain.vo.EventId
import java.time.LocalDate

interface EventWinnerAnnouncementRepository {
    /**
     * 그 이벤트의 공지를 조회한 뒤 있으면 갱신하고 없으면 삽입한다.
     * 네이티브 upsert는 쓰지 않는다. 동시 첫 저장의 패자는 UNIQUE 위반으로 409 C302를 받는다.
     */
    fun upsertByEventId(
        eventId: EventId,
        title: String,
        content: String,
        announcedAt: LocalDate
    ): EventWinnerAnnouncement

    fun findByEventId(eventId: EventId): EventWinnerAnnouncement?
}
