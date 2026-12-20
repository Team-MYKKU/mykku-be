package com.example.mykku.contest.application.usecase

import com.example.mykku.contest.application.dto.DeleteFeedContestRecordsCommand
import com.example.mykku.contest.application.port.input.DeleteFeedContestRecordsUseCase
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.contest.domain.vo.ContestWinnerId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DeleteFeedContestRecordsUseCaseImpl(
    private val contestParticipationRepository: ContestParticipationRepository,
    private val contestWinnerRepository: ContestWinnerRepository
) : DeleteFeedContestRecordsUseCase {

    @Transactional
    override fun execute(command: DeleteFeedContestRecordsCommand) {
        contestWinnerRepository.deleteAllByIds(command.winnerIds.map { ContestWinnerId.of(it) })
        contestParticipationRepository.deleteAllByIds(command.participationIds.map { ContestParticipationId.of(it) })
    }
}
