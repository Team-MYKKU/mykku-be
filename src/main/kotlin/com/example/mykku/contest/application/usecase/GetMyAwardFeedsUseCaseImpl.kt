package com.example.mykku.contest.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.application.dto.GetMyAwardFeedsQuery
import com.example.mykku.contest.application.port.input.GetMyAwardFeedsUseCase
import com.example.mykku.contest.application.port.output.AwardFeedPort
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.feed.application.dto.PagedFeedsResult
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetMyAwardFeedsUseCaseImpl(
    private val contestWinnerRepository: ContestWinnerRepository,
    private val contestParticipationRepository: ContestParticipationRepository,
    private val awardFeedPort: AwardFeedPort
) : GetMyAwardFeedsUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetMyAwardFeedsQuery): PagedFeedsResult {
        val scope = query.scope.requireViewer()
        val feedIds = getAwardFeedIds(query.memberPk, scope.visibilities)
        if (feedIds.isEmpty()) return emptyPagedResult(query)
        return awardFeedPort.findPagedFeeds(feedIds, query.memberPk, query.pageable, scope)
    }

    private fun getAwardFeedIds(memberPk: Long, visibilities: Set<ContentVisibility>): List<Long> {
        val winners = contestWinnerRepository.findAllByMemberIdAndContestVisibilityIn(memberPk, visibilities)
        if (winners.isEmpty()) return emptyList()

        val participationIds = winners.map { it.participationId }
        val participations = contestParticipationRepository.findAllByIdIn(participationIds)
        return participations.map { it.feedId }.distinct()
    }

    private fun emptyPagedResult(query: GetMyAwardFeedsQuery): PagedFeedsResult {
        return PagedFeedsResult(
            feeds = emptyList(),
            currentPage = query.pageable.pageNumber,
            totalPages = 0,
            totalElements = 0,
            size = query.pageable.pageSize,
            hasNext = false,
            hasPrevious = false
        )
    }
}
