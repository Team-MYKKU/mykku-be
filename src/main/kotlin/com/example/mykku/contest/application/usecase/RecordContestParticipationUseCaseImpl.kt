package com.example.mykku.contest.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.application.dto.RecordContestParticipationCommand
import com.example.mykku.contest.application.port.input.RecordContestParticipationUseCase
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.application.port.output.ContestTagRepository
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.entity.ContestParticipation
import com.example.mykku.contest.domain.entity.ContestTag
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestStatusType
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class RecordContestParticipationUseCaseImpl(
    private val clock: Clock,
    private val contestRepository: ContestRepository,
    private val contestTagRepository: ContestTagRepository,
    private val contestParticipationRepository: ContestParticipationRepository,
    private val activityEventPublisher: ActivityEventPublisher
) : RecordContestParticipationUseCase {

    @Transactional
    override fun execute(command: RecordContestParticipationCommand) {
        val visibilities = command.scope.requireViewer().visibilitiesWithin(command.boardVisibility)
        if (visibilities.isEmpty()) return
        val activeContests = findActiveContests(visibilities)
        if (activeContests.isEmpty()) return

        val feedTagTitles = command.feedTagTitles.toSet()
        val contestTagsMap = contestTagRepository.findByContestIds(activeContests.map { it.id })
            .groupBy { it.contestId }

        activeContests
            .filter { satisfiesContestTags(contestTagsMap[it.id], feedTagTitles) }
            .forEach { recordParticipation(command.memberPk, it.id, command.feedId) }
    }

    private fun findActiveContests(visibilities: Set<ContentVisibility>): List<Contest> =
        contestRepository.findByStatusAndExpiredAtAfterAndVisibilityIn(
            ContestStatusType.ACTIVE,
            LocalDateTime.now(clock),
            visibilities
        )

    private fun satisfiesContestTags(contestTags: List<ContestTag>?, feedTagTitles: Set<String>): Boolean {
        val requiredTags = contestTags?.map { it.title }?.toSet() ?: emptySet()
        return requiredTags.isNotEmpty() && feedTagTitles.containsAll(requiredTags)
    }

    private fun recordParticipation(memberPk: Long, contestId: ContestId, feedId: Long) {
        if (contestParticipationRepository.existsByMemberIdAndContestIdAndFeedId(memberPk, contestId, feedId)) {
            return
        }

        contestParticipationRepository.save(
            ContestParticipation.create(contestId = contestId, feedId = feedId, memberPk = memberPk)
        )
        activityEventPublisher.publish(ActivityEvent(memberPk, ActivityType.CONTEST_PARTICIPATE))
    }
}
