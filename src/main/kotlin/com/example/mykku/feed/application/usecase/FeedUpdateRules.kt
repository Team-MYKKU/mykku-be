package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.policy.FeedLimits
import com.example.mykku.member.domain.entity.Member

internal object FeedUpdateRules {

    fun requireOwner(ownerPk: Long?, member: Member) {
        if (ownerPk != member.id.value) {
            throw FeedException.feedForbiddenAccess()
        }
    }

    fun requireFinalImageCount(existingImageCount: Int, command: UpdateFeedCommand) {
        val finalImageCount = existingImageCount - command.deleteImageIds.size + command.newImages.size
        if (finalImageCount > FeedLimits.IMAGE_MAX_COUNT) {
            throw FeedException.feedImageLimitExceeded()
        }
    }

    fun requireAllFound(foundImageCount: Int, deleteImageIds: List<Long>) {
        if (foundImageCount != deleteImageIds.size) {
            throw FeedException.feedImageNotFound()
        }
    }
}
