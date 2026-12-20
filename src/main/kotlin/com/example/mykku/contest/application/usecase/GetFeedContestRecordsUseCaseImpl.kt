package com.example.mykku.contest.application.usecase

import com.example.mykku.contest.application.dto.FeedContestRecordsResult
import com.example.mykku.contest.application.port.input.GetFeedContestRecordsUseCase
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetFeedContestRecordsUseCaseImpl(
    private val contestParticipationRepository: ContestParticipationRepository,
    private val contestWinnerRepository: ContestWinnerRepository
) : GetFeedContestRecordsUseCase {

    @Transactional(readOnly = true)
    override fun execute(feedId: Long): FeedContestRecordsResult {
        val participationIds = contestParticipationRepository.findByFeedId(feedId).map { it.id }
        val winners = contestWinnerRepository.findByParticipationIds(participationIds)
        return FeedContestRecordsResult(participationIds.map { it.value }, winners.map { it.id.value })
    }
}
