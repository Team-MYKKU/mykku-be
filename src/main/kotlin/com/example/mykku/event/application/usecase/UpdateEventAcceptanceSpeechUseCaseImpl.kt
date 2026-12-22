package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.application.dto.UpdateEventAcceptanceSpeechCommand
import com.example.mykku.event.application.dto.UpdateEventAcceptanceSpeechResult
import com.example.mykku.event.application.port.input.UpdateEventAcceptanceSpeechUseCase
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.EventWinner
import com.example.mykku.event.domain.vo.EventWinnerId
import com.example.mykku.event.exception.EventException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class UpdateEventAcceptanceSpeechUseCaseImpl(
    private val eventWinnerRepository: EventWinnerRepository,
    private val eventRepository: EventRepository,
    private val eventParticipationRepository: EventParticipationRepository
) : UpdateEventAcceptanceSpeechUseCase {

    @Transactional
    override fun execute(command: UpdateEventAcceptanceSpeechCommand): UpdateEventAcceptanceSpeechResult {
        val scope = command.scope.requireViewer()
        val winner = findVisibleWinner(EventWinnerId.of(command.winnerId), scope)
        requireOwner(winner, command.memberPk)

        winner.updateAcceptanceSpeech(command.acceptanceSpeech)
        val updatedWinner = eventWinnerRepository.updateAcceptanceSpeech(winner.id, winner.acceptanceSpeech)
        return UpdateEventAcceptanceSpeechResult(
            winnerId = updatedWinner.id.value,
            acceptanceSpeech = updatedWinner.acceptanceSpeech
        )
    }

    private fun findVisibleWinner(winnerId: EventWinnerId, scope: ViewerScope): EventWinner {
        val winner = eventWinnerRepository.findById(winnerId) ?: throw EventException.eventWinnerNotFound()
        val event = eventRepository.findById(winner.eventId)
        if (event == null || !event.isVisibleTo(scope)) {
            throw EventException.eventWinnerNotFound()
        }
        return winner
    }

    private fun requireOwner(winner: EventWinner, memberPk: Long) {
        val participation = eventParticipationRepository.findById(winner.participationId)
            ?: throw EventException.eventParticipationNotFound()

        if (!participation.isOwnedBy(memberPk)) {
            throw EventException.notEventWinnerOwner()
        }
    }
}
