package com.example.mykku.event.application.usecase

import com.example.mykku.event.application.dto.EventEntrantResult
import com.example.mykku.event.application.dto.EventEntrantsResult
import com.example.mykku.event.application.dto.GetEventEntrantsQuery
import com.example.mykku.event.application.port.input.GetEventEntrantsUseCase
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetEventEntrantsUseCaseImpl(
    private val eventRepository: EventRepository,
    private val eventEntryRepository: EventEntryRepository,
    private val memberRepository: MemberRepository
) : GetEventEntrantsUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetEventEntrantsQuery): EventEntrantsResult {
        val event = eventRepository.findById(EventId.of(query.eventId)) ?: throw EventException.eventNotFound()
        event.requireType(EventType.ENTRY)
        val page = eventEntryRepository.findEntrants(event.id, query.pageable)
        val memberPks = page.content.mapNotNull { it.memberId }.distinct().map { MemberPk.of(it) }
        val membersByPk = memberRepository.findIdentitiesByIds(memberPks).associateBy { it.id }
        val content = page.content.map { EventEntrantResult.of(it, it.memberId?.let(membersByPk::get)) }
        return EventEntrantsResult.of(event, page, content)
    }
}
