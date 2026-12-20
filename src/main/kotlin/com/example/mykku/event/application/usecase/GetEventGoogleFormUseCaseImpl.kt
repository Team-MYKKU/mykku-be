package com.example.mykku.event.application.usecase

import com.example.mykku.common.util.KstTime
import com.example.mykku.event.application.dto.EventGoogleFormResult
import com.example.mykku.event.application.dto.GetEventGoogleFormQuery
import com.example.mykku.event.application.port.input.GetEventGoogleFormUseCase
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.domain.entity.Member
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
class GetEventGoogleFormUseCaseImpl(
    private val clock: Clock,
    private val eventRepository: EventRepository
) : GetEventGoogleFormUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetEventGoogleFormQuery, member: Member): EventGoogleFormResult {
        val now = KstTime.now(clock)
        val event = eventRepository.findById(EventId.of(query.eventId)) ?: throw EventException.eventNotFound()
        event.requireVisibleTo(member.viewerScope())
        event.requireType(EventType.GOOGLE_FORM)
        event.requireInProgress(now)
        member.requireProfileCompleted()
        return EventGoogleFormResult(eventId = event.id.value, googleFormUrl = storedGoogleFormUrl(event))
    }

    private fun storedGoogleFormUrl(event: Event): String {
        return event.googleFormUrl?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("구글폼 이벤트에 저장된 구글폼 링크가 없습니다(데이터 불일치): eventId=${event.id.value}")
    }
}
