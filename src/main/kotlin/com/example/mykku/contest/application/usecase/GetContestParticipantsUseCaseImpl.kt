package com.example.mykku.contest.application.usecase

import com.example.mykku.common.util.PageableValidator
import com.example.mykku.contest.application.dto.ContestParticipantResult
import com.example.mykku.contest.application.dto.ContestParticipantsHeaderResult
import com.example.mykku.contest.application.dto.ContestParticipantsResult
import com.example.mykku.contest.application.dto.CurrentContestWinnerResult
import com.example.mykku.contest.application.dto.GetContestParticipantsQuery
import com.example.mykku.contest.application.dto.PagedContestParticipantsResult
import com.example.mykku.contest.application.port.input.GetContestParticipantsUseCase
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestTagRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.MemberPk
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class GetContestParticipantsUseCaseImpl(
    private val clock: Clock,
    private val contestRepository: ContestRepository,
    private val contestTagRepository: ContestTagRepository,
    private val contestParticipationRepository: ContestParticipationRepository,
    private val contestWinnerRepository: ContestWinnerRepository,
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository,
    private val memberRepository: MemberRepository,
    private val likeFeedRepository: LikeFeedRepository
) : GetContestParticipantsUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetContestParticipantsQuery): ContestParticipantsResult {
        val contest = contestRepository.findById(ContestId.of(query.contestId))
            ?: throw ContestException.contestNotFound()
        val pageable = PageableValidator.validateAndCreate(query.page, query.size, PARTICIPATION_SORT)
        val participationPage = contestParticipationRepository.findByContestId(contest.id, pageable)
        val winners = contestWinnerRepository.findByContestId(contest.id).sortedBy { it.winnerRank }
        val winnerParticipations = contestParticipationRepository.findAllByIdIn(winners.map { it.participationId })
        val details = loadDetails(participationPage.content + winnerParticipations)
        val participants = participationPage.content.map { toParticipantResult(it, contest, details) }
        return ContestParticipantsResult(
            contest = toHeaderResult(contest),
            currentWinners = toCurrentWinnerResults(winners, winnerParticipations, details),
            participants = PagedContestParticipantsResult.of(participationPage, participants)
        )
    }

    private fun loadDetails(participations: List<ContestParticipation>): ParticipationDetails {
        val feedIds = participations.map { it.feedId }.distinct()
        val memberPks = participations.mapNotNull { it.memberPk }.distinct().map { MemberPk.of(it) }
        return ParticipationDetails(
            feedTitles = feedRepository.findAllByIds(feedIds.map { FeedId.of(it) })
                .associate { it.requireId().value to it.title },
            imageUrls = feedImageRepository.findThumbnailUrlsByFeedIds(feedIds.map { FeedId.of(it) })
                .mapKeys { it.key.value },
            members = memberRepository.findByIds(memberPks).associateBy { it.id.value },
            likeCounts = likeFeedRepository.countByTargetIdIn(feedIds)
        )
    }

    private fun toHeaderResult(contest: Contest): ContestParticipantsHeaderResult {
        val now = LocalDateTime.now(clock)
        return ContestParticipantsHeaderResult(
            id = contest.id.value,
            title = contest.title,
            startedAt = contest.startedAt,
            expiredAt = contest.expiredAt,
            status = contest.resolveStatus(now),
            tags = contestTagRepository.findByContestIds(listOf(contest.id)).map { it.title },
            winnerSelectable = contest.isExpired(now)
        )
    }

    private fun toCurrentWinnerResults(
        winners: List<ContestWinner>,
        participations: List<ContestParticipation>,
        details: ParticipationDetails
    ): List<CurrentContestWinnerResult> {
        val participationsById = participations.associateBy { it.id.value }
        return winners.map { winner ->
            val participation = participationsById[winner.participationId.value] ?: missingParticipation(winner)
            CurrentContestWinnerResult(
                participationId = winner.participationId.value,
                winnerRank = winner.winnerRank,
                awardTitle = winner.awardTitle,
                description = winner.description,
                feedTitle = participation?.let { details.feedTitles[it.feedId] ?: missingFeedTitle(it) } ?: "",
                authorMemberId = participation?.memberPk?.let { details.members[it]?.memberId }
            )
        }
    }

    private fun toParticipantResult(
        participation: ContestParticipation,
        contest: Contest,
        details: ParticipationDetails
    ): ContestParticipantResult {
        val author = participation.memberPk?.let { details.members[it] }
        return ContestParticipantResult(
            participationId = participation.id.value,
            feedId = participation.feedId,
            feedTitle = details.feedTitles[participation.feedId] ?: missingFeedTitle(participation),
            imageUrl = details.imageUrls[participation.feedId],
            authorMemberId = author?.memberId,
            authorNickname = author?.nickname,
            authorWithdrawn = author == null,
            likeCount = details.likeCounts[participation.feedId] ?: 0,
            participatedAt = participation.createdAt,
            participatedBeforeStart = participation.createdAt.isBefore(contest.startedAt)
        )
    }

    private fun missingParticipation(winner: ContestWinner): ContestParticipation? {
        log.warn(MISSING_PARTICIPATION, winner.id.value, winner.participationId.value)
        return null
    }

    private fun missingFeedTitle(participation: ContestParticipation): String {
        log.warn(MISSING_FEED, participation.id.value, participation.feedId)
        return ""
    }

    companion object {
        private val log = LoggerFactory.getLogger(GetContestParticipantsUseCaseImpl::class.java)
        private val PARTICIPATION_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        private const val MISSING_PARTICIPATION = "어드민 참여자 화면에서 현재 수상자의 참여 기록을 찾지 못해 " +
            "feedTitle을 빈 문자열, authorMemberId를 null로 냅니다: winnerId={}, participationId={}"
        private const val MISSING_FEED =
            "어드민 참여자 화면에서 참여 기록의 피드를 찾지 못해 feedTitle을 빈 문자열로 냅니다: participationId={}, feedId={}"
    }
}

private data class ParticipationDetails(
    val feedTitles: Map<Long, String>,
    val imageUrls: Map<Long, String>,
    val members: Map<Long, Member>,
    val likeCounts: Map<Long, Int>
)
