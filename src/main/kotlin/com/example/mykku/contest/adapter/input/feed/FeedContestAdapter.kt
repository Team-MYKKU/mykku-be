package com.example.mykku.contest.adapter.input.feed

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.dto.DeleteFeedContestRecordsCommand
import com.example.mykku.contest.application.dto.RecordContestParticipationCommand
import com.example.mykku.contest.application.port.input.DeleteFeedContestRecordsUseCase
import com.example.mykku.contest.application.port.input.GetContestTagTitlesUseCase
import com.example.mykku.contest.application.port.input.GetFeedContestRecordsUseCase
import com.example.mykku.contest.application.port.input.RecordContestParticipationUseCase
import com.example.mykku.feed.application.port.output.FeedContestParticipationPort
import com.example.mykku.feed.application.port.output.FeedContestRecords
import com.example.mykku.feed.application.port.output.FeedContestTagPort
import org.springframework.stereotype.Component

@Component
class FeedContestAdapter(
    private val getContestTagTitlesUseCase: GetContestTagTitlesUseCase,
    private val recordContestParticipationUseCase: RecordContestParticipationUseCase,
    private val getFeedContestRecordsUseCase: GetFeedContestRecordsUseCase,
    private val deleteFeedContestRecordsUseCase: DeleteFeedContestRecordsUseCase
) : FeedContestTagPort, FeedContestParticipationPort {

    override fun findContestTagTitles(titles: Collection<String>): Set<String> =
        getContestTagTitlesUseCase.execute(titles)

    override fun recordParticipation(
        memberPk: Long,
        feedId: Long,
        feedTagTitles: List<String>,
        authorScope: ViewerScope,
        boardVisibility: ContentVisibility
    ) {
        val command = RecordContestParticipationCommand(memberPk, feedId, feedTagTitles, authorScope, boardVisibility)
        recordContestParticipationUseCase.execute(command)
    }

    override fun findRecordsByFeedId(feedId: Long): FeedContestRecords {
        val records = getFeedContestRecordsUseCase.execute(feedId)
        return FeedContestRecords(records.participationIds, records.winnerIds)
    }

    override fun deleteRecords(records: FeedContestRecords) {
        deleteFeedContestRecordsUseCase.execute(
            DeleteFeedContestRecordsCommand(records.participationIds, records.winnerIds)
        )
    }
}
