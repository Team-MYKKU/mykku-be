package com.example.mykku.contest.application.usecase

import com.example.mykku.contest.application.port.input.DeleteFeedContestRecordsUseCase
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DeleteFeedContestRecordsUseCaseImpl(
    private val contestParticipationRepository: ContestParticipationRepository,
    private val contestWinnerRepository: ContestWinnerRepository
) : DeleteFeedContestRecordsUseCase {

    @Transactional
    override fun execute(feedId: Long) {
        val participations = contestParticipationRepository.findByFeedId(feedId)
        contestWinnerRepository.deleteAllByParticipationIds(participations.map { it.id })
        contestParticipationRepository.deleteAll(participations)
    }
}
