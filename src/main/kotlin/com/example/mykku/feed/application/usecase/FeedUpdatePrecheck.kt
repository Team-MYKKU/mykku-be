package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.member.domain.entity.Member
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

@Component
class FeedUpdatePrecheck(
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository
) {

    @Transactional(readOnly = true)
    fun check(command: UpdateFeedCommand, member: Member) {
        val feedId = FeedId.of(command.feedId)
        val owner = feedRepository.findOwner(feedId) ?: throw FeedException.feedNotFound()
        FeedUpdateRules.requireOwner(owner.memberPk, member)
        FeedUpdateRules.requireFinalImageCount(feedImageRepository.countByFeedId(feedId), command)
        Feed.validateUpdatedContent(command.content)
        if (command.deleteImageIds.isEmpty()) return

        val found = feedImageRepository.countByIdInAndFeedId(command.deleteImageIds, feedId)
        FeedUpdateRules.requireAllFound(found, command.deleteImageIds)
    }
}
