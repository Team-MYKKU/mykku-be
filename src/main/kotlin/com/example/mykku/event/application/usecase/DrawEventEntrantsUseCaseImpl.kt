package com.example.mykku.event.application.usecase

import com.example.mykku.common.util.KstTime
import com.example.mykku.event.application.dto.DrawEventEntrantsQuery
import com.example.mykku.event.application.dto.DrawEventEntrantsResult
import com.example.mykku.event.application.dto.DrawnEntrantResult
import com.example.mykku.event.application.port.input.DrawEventEntrantsUseCase
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.application.dto.MemberIdentityItem
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.Collections
import java.util.random.RandomGenerator

@Service
class DrawEventEntrantsUseCaseImpl(
    private val clock: Clock,
    private val randomGenerator: RandomGenerator,
    private val eventRepository: EventRepository,
    private val eventEntryRepository: EventEntryRepository,
    private val memberRepository: MemberRepository
) : DrawEventEntrantsUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: DrawEventEntrantsQuery): DrawEventEntrantsResult {
        val event = findDrawableEvent(query.eventId)
        val entrantCount = eventEntryRepository.countByEventIds(listOf(event.id))[event.id.value] ?: 0
        val candidates = findCandidates(event.id)
        val winners = shuffle(candidates).take(query.count)
        logDraw(event, query, candidates, winners)
        return DrawEventEntrantsResult(
            event.id.value,
            entrantCount,
            candidates.size,
            winners.map { DrawnEntrantResult(memberId = it.memberId!!, nickname = it.nickname!!) }
        )
    }

    private fun logDraw(
        event: Event,
        query: DrawEventEntrantsQuery,
        candidates: List<MemberIdentityItem>,
        winners: List<MemberIdentityItem>
    ) {
        log.info(
            "admin draw event entrants eventId={}, count={}, eligibleCount={}, drawnMemberPks={}",
            event.id.value,
            query.count,
            candidates.size,
            winners.map { it.id }
        )
    }

    private fun findDrawableEvent(eventId: Long): Event {
        val event = eventRepository.findById(EventId.of(eventId)) ?: throw EventException.eventNotFound()
        event.requireType(EventType.ENTRY)
        event.requireExpired(KstTime.now(clock))
        return event
    }

    private fun findCandidates(eventId: EventId): List<MemberIdentityItem> {
        val memberPks = eventEntryRepository.findEntrantMemberIds(eventId)
        val membersByPk = memberPks.chunked(MEMBER_LOOKUP_CHUNK_SIZE)
            .flatMap { chunk -> memberRepository.findIdentitiesByIds(chunk.map { MemberPk.of(it) }) }
            .associateBy { it.id }
        return memberPks.mapNotNull { membersByPk[it] }
            .filter { it.isProfileComplete }
    }

    private fun shuffle(candidates: List<MemberIdentityItem>): List<MemberIdentityItem> {
        val shuffled = candidates.toMutableList()
        Collections.shuffle(shuffled, randomGenerator)
        return shuffled
    }

    companion object {
        private const val MEMBER_LOOKUP_CHUNK_SIZE = 1000
        private val log = LoggerFactory.getLogger(DrawEventEntrantsUseCaseImpl::class.java)
    }
}
