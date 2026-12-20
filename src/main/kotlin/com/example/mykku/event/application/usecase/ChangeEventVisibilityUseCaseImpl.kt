package com.example.mykku.event.application.usecase

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.event.application.dto.ChangeEventVisibilityCommand
import com.example.mykku.event.application.dto.EventVisibilityResult
import com.example.mykku.event.application.port.input.ChangeEventVisibilityUseCase
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.exception.EventException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ChangeEventVisibilityUseCaseImpl(
    private val eventRepository: EventRepository
) : ChangeEventVisibilityUseCase {

    @Transactional
    override fun execute(command: ChangeEventVisibilityCommand): EventVisibilityResult {
        val id = EventId.of(command.eventId)
        if (!eventRepository.updateVisibility(id, command.visibility)) throw EventException.eventNotFound()
        val event = eventRepository.findById(id) ?: throw EventException.eventNotFound()
        AfterCommit.run { log.info(CHANGE_LOG, id.value, command.visibility) }
        return EventVisibilityResult(id = event.id.value, visibility = event.visibility)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ChangeEventVisibilityUseCaseImpl::class.java)
        private const val CHANGE_LOG = "admin change event visibility eventId={} visibility={}"
    }
}
