package com.example.mykku.contest.application.usecase

import com.example.mykku.contest.application.dto.GetMyAwardsQuery
import com.example.mykku.contest.application.dto.MyAwardContestResult
import com.example.mykku.contest.application.dto.PagedMyAwardsResult
import com.example.mykku.contest.application.port.input.GetMyAwardContestsUseCase
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Page
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetMyAwardContestsUseCaseImpl(
    private val contestWinnerRepository: ContestWinnerRepository,
    private val contestRepository: ContestRepository,
    private val contestParticipationRepository: ContestParticipationRepository,
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository
) : GetMyAwardContestsUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetMyAwardsQuery): PagedMyAwardsResult {
        val winnerPage = findVisibleWinners(query)

        val contestsMap = resolveContests(winnerPage.content)

        val participationsMap = resolveParticipations(winnerPage.content)

        val feedIds = participationsMap.values.map { FeedId(it.feedId) }
        val feedsMap = resolveFeeds(feedIds)

        val thumbnailUrls = feedImageRepository.findThumbnailUrlsByFeedIds(feedIds)

        val results = winnerPage.content
            .map { winner -> toResult(winner, contestsMap, participationsMap, feedsMap, thumbnailUrls) }

        return toPagedResult(winnerPage, results)
    }

    private fun findVisibleWinners(query: GetMyAwardsQuery): Page<ContestWinner> {
        val visibilities = query.scope.requireViewer().visibilities
        return contestWinnerRepository
            .findByMemberIdAndContestVisibilityIn(query.memberPk, visibilities, query.pageable)
    }

    private fun resolveContests(winners: List<ContestWinner>): Map<Long, Contest> {
        val contestIds = winners.map { it.contestId }.distinct()
        return contestRepository.findAllByIds(contestIds)
            .associateBy { it.id.value }
    }

    private fun resolveParticipations(winners: List<ContestWinner>): Map<Long, ContestParticipation> {
        val participationIds = winners.map { it.participationId }
        return contestParticipationRepository.findAllByIdIn(participationIds)
            .associateBy { it.id.value }
    }

    private fun resolveFeeds(feedIds: List<FeedId>): Map<Long, Feed> {
        return feedRepository.findAllByIds(feedIds)
            .associateBy { it.requireId().value }
    }

    private fun toResult(
        winner: ContestWinner,
        contestsMap: Map<Long, Contest>,
        participationsMap: Map<Long, ContestParticipation>,
        feedsMap: Map<Long, Feed>,
        thumbnailUrls: Map<FeedId, String>
    ): MyAwardContestResult {
        val contest = contestsMap[winner.contestId.value] ?: missingContest(winner)
        val participation = participationsMap[winner.participationId.value] ?: missingParticipation(winner)
        val feed = participation?.let { feedsMap[it.feedId] ?: missingFeed(winner, it) }

        return MyAwardContestResult(
            contestId = winner.contestId.value,
            contestTitle = contest?.title ?: "",
            thumbnailUrl = contest?.thumbnailUrl ?: "",
            winnerRank = winner.winnerRank,
            awardTitle = winner.awardTitle,
            acceptanceSpeech = winner.acceptanceSpeech,
            feedId = participation?.feedId ?: 0L,
            feedTitle = feed?.title ?: "",
            feedImageUrl = resolveFeedImageUrl(feed, thumbnailUrls, contest)
        )
    }

    private fun resolveFeedImageUrl(feed: Feed?, thumbnailUrls: Map<FeedId, String>, contest: Contest?): String? {
        return feed?.id?.let { thumbnailUrls[it] } ?: contest?.thumbnailUrl
    }

    private fun toPagedResult(
        winnerPage: Page<ContestWinner>,
        results: List<MyAwardContestResult>
    ): PagedMyAwardsResult {
        return PagedMyAwardsResult(
            content = results,
            page = winnerPage.number,
            size = winnerPage.size,
            totalElements = winnerPage.totalElements,
            totalPages = winnerPage.totalPages,
            isLast = winnerPage.isLast
        )
    }

    private fun missingContest(winner: ContestWinner): Contest? {
        log.warn(MISSING_CONTEST, winner.id.value, winner.contestId.value)
        return null
    }

    private fun missingParticipation(winner: ContestWinner): ContestParticipation? {
        log.warn(MISSING_PARTICIPATION, winner.id.value, winner.participationId.value)
        return null
    }

    private fun missingFeed(winner: ContestWinner, participation: ContestParticipation): Feed? {
        log.warn(MISSING_FEED, winner.id.value, participation.feedId)
        return null
    }

    companion object {
        private val log = LoggerFactory.getLogger(GetMyAwardContestsUseCaseImpl::class.java)
        private const val MISSING_CONTEST =
            "내 수상 목록에서 콘테스트를 찾지 못해 contestTitle·thumbnailUrl을 빈 문자열로 냅니다: winnerId={}, contestId={}"
        private const val MISSING_PARTICIPATION =
            "내 수상 목록에서 참여 기록을 찾지 못해 feedId를 0, feedTitle을 빈 문자열로 냅니다: winnerId={}, participationId={}"
        private const val MISSING_FEED =
            "내 수상 목록에서 피드를 찾지 못해 feedTitle을 빈 문자열로 냅니다: winnerId={}, feedId={}"
    }
}
