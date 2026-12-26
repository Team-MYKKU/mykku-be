package com.example.mykku.contest.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.domain.vo.ContestContent
import com.example.mykku.contest.domain.vo.ContestListFilter
import com.example.mykku.contest.domain.vo.ContestSortType
import org.springframework.data.domain.Pageable
import java.time.LocalDate
import java.time.LocalDateTime

data class CreateContestCommand(
    val title: String,
    val subTitle: String?,
    val description: String?,
    val startedAt: LocalDateTime,
    val expiredAt: LocalDateTime,
    val thumbnailUrl: String,
    val images: List<ContestImageCommand>,
    val tags: List<String>,
    val visibility: ContentVisibility
)

data class ContestImageCommand(
    val url: String,
    val orderIndex: Int
)

data class ContestListQuery(
    val filter: ContestListFilter,
    val sortType: ContestSortType,
    val page: Int,
    val size: Int,
    val scope: ViewerScope
)

data class GetContestParticipantsQuery(
    val contestId: Long,
    val page: Int,
    val size: Int
)

data class SetContestWinnersCommand(
    val contestId: Long,
    val winners: List<WinnerSelectionCommand>
)

data class WinnerSelectionCommand(
    val participationId: Long,
    val winnerRank: Int,
    val awardTitle: String?,
    val description: String
)

data class UpdateAcceptanceSpeechCommand(
    val winnerId: Long,
    val memberPk: Long,
    val acceptanceSpeech: String
)

data class GetMyWinnerStatusQuery(
    val contestId: Long,
    val memberPk: Long,
    val scope: ViewerScope
)

data class GetMyParticipatedContestsQuery(
    val memberPk: Long,
    val pageable: Pageable,
    val scope: ViewerScope
)

data class GetMyAwardsQuery(
    val memberPk: Long,
    val pageable: Pageable,
    val scope: ViewerScope
)

data class GetMyAwardFeedsQuery(
    val memberPk: Long,
    val pageable: Pageable,
    val scope: ViewerScope
)

data class GetMyAwardsPreviewQuery(
    val memberPk: Long,
    val scope: ViewerScope
)

data class UpsertContestWinnerAnnouncementCommand(
    val contestId: Long,
    val title: String,
    val content: String,
    val announcedAt: LocalDate
)

data class UpdateContestCommand(
    val contestId: Long,
    val content: ContestContent,
    val thumbnailUrl: String?,
    val keepImageUrls: List<String>,
    val newImageUrls: List<String>,
    val tags: List<String>
)

data class GetContestWinnersListQuery(
    val scope: ViewerScope
)

data class ChangeContestVisibilityCommand(
    val contestId: Long,
    val visibility: ContentVisibility
)

data class RecordContestParticipationCommand(
    val memberPk: Long,
    val feedId: Long,
    val feedTagTitles: List<String>,
    val scope: ViewerScope,
    val boardVisibility: ContentVisibility
)

data class DeleteFeedContestRecordsCommand(
    val participationIds: List<Long>,
    val winnerIds: List<Long>
)

data class GetContestQuery(
    val contestId: Long,
    val scope: ViewerScope
)

data class GetContestForEditQuery(
    val contestId: Long
)

data class GetContestDeletionSummariesQuery(
    val contestIds: List<Long>
)

data class GetContestWinnerDetailQuery(
    val contestId: Long,
    val scope: ViewerScope
)

data class GetContestWinnerAnnouncementQuery(
    val contestId: Long,
    val scope: ViewerScope
)

data class DeleteContestCommand(
    val contestId: Long
)
