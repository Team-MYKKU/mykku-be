package com.example.mykku.contest.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.dto.ContestWinnerDetailResult
import com.example.mykku.contest.application.dto.GetContestWinnerDetailQuery
import com.example.mykku.contest.application.dto.WinnerDetailResult
import com.example.mykku.contest.application.port.input.GetContestWinnerDetailUseCase
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetContestWinnerDetailUseCaseImpl(
    private val contestRepository: ContestRepository,
    private val contestWinnerRepository: ContestWinnerRepository,
    private val contestParticipationRepository: ContestParticipationRepository,
    private val awardFeedReader: AwardFeedReader,
    private val feedImageRepository: FeedImageRepository,
    private val memberRepository: MemberRepository
) : GetContestWinnerDetailUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetContestWinnerDetailQuery): ContestWinnerDetailResult {
        val scope = query.scope.requireViewer()
        val contest = contestRepository.findById(ContestId.of(query.contestId))
            ?: throw ContestException.contestNotFound()
        contest.requireVisibleTo(scope)

        val winners = contestWinnerRepository.findByContestId(contest.id)
        if (winners.isEmpty()) {
            return ContestWinnerDetailResult(contest.id.value, contest.title, emptyList())
        }

        val context = buildContext(contest, winners, scope)
        val winnerDetails = winners.sortedBy { it.winnerRank }
            .mapNotNull { toWinnerDetail(it, context) }

        return ContestWinnerDetailResult(contest.id.value, contest.title, winnerDetails)
    }

    private fun buildContext(contest: Contest, winners: List<ContestWinner>, scope: ViewerScope): WinnerContext {
        val participationsMap = contestParticipationRepository
            .findAllByIdIn(winners.map { it.participationId })
            .associateBy { it.id.value }
        val feedIds = participationsMap.values.map { FeedId(it.feedId) }
        val feeds = awardFeedReader.read(feedIds, scope)
        val thumbnailUrls = feedImageRepository.findThumbnailUrlsByFeedIds(feedIds)
        val membersMap = resolveMembers(participationsMap.values)
        return WinnerContext(participationsMap, feeds, thumbnailUrls, membersMap, contest.thumbnailUrl)
    }

    private fun resolveMembers(participations: Collection<ContestParticipation>): Map<Long, Member> =
        memberRepository.findByIds(participations.mapNotNull { it.memberPk }.map { MemberPk.of(it) })
            .associateBy { it.id.value }

    private fun toWinnerDetail(winner: ContestWinner, context: WinnerContext): WinnerDetailResult? {
        val participation = context.participationsMap[winner.participationId.value] ?: return null
        val feed = resolveFeed(winner, participation, context.feeds)
        val member = participation.memberPk?.let { context.membersMap[it] }
        return WinnerDetailResult(
            winnerId = winner.id.value,
            winnerRank = winner.winnerRank,
            awardTitle = winner.awardTitle,
            feedId = participation.feedId,
            feedTitle = feed?.title ?: "",
            feedImageUrl = feed?.id?.let { context.thumbnailUrls[it] } ?: context.contestThumbnailUrl,
            authorNickname = member?.nickname ?: "",
            authorProfileImage = member?.profileImage ?: "",
            description = winner.description,
            acceptanceSpeech = winner.acceptanceSpeech
        )
    }

    private fun resolveFeed(winner: ContestWinner, participation: ContestParticipation, feeds: AwardFeeds): Feed? {
        val feed = feeds.visibleFeed(participation.feedId)
        if (feed == null && !feeds.isHidden(participation.feedId)) {
            log.warn(MISSING_FEED, winner.id.value, participation.feedId)
        }
        return feed
    }

    private data class WinnerContext(
        val participationsMap: Map<Long, ContestParticipation>,
        val feeds: AwardFeeds,
        val thumbnailUrls: Map<FeedId, String>,
        val membersMap: Map<Long, Member>,
        val contestThumbnailUrl: String
    )

    companion object {
        private val log = LoggerFactory.getLogger(GetContestWinnerDetailUseCaseImpl::class.java)
        private const val MISSING_FEED =
            "수상작 상세에서 피드를 찾지 못해 feedTitle을 빈 문자열로 냅니다: winnerId={}, feedId={}"
    }
}
