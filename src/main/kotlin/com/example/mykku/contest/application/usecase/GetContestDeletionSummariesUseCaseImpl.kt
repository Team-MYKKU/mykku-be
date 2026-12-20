package com.example.mykku.contest.application.usecase

import com.example.mykku.contest.application.dto.ContestDeletionSummaryResult
import com.example.mykku.contest.application.dto.GetContestDeletionSummariesQuery
import com.example.mykku.contest.application.port.input.GetContestDeletionSummariesUseCase
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.vo.ContestId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetContestDeletionSummariesUseCaseImpl(
    private val contestParticipationRepository: ContestParticipationRepository,
    private val contestWinnerRepository: ContestWinnerRepository
) : GetContestDeletionSummariesUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetContestDeletionSummariesQuery): Map<Long, ContestDeletionSummaryResult> {
        val ids = query.contestIds.map { ContestId.of(it) }
        val participationCounts = contestParticipationRepository.countByContestIds(ids)
        val winnerCounts = contestWinnerRepository.countByContestIds(ids)
        return query.contestIds.associateWith {
            ContestDeletionSummaryResult(participationCounts[it] ?: 0, winnerCounts[it] ?: 0)
        }
    }
}
