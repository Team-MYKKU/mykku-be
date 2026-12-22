package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.dto.FeedDetailResult
import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.feed.application.port.input.UpdateFeedUseCase
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.image.ImageUploadService
import com.example.mykku.member.domain.entity.Member
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UpdateFeedUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository,
    private val imageUploadService: ImageUploadService,
    private val feedUpdateWriter: FeedUpdateWriter
) : UpdateFeedUseCase {

    override fun execute(command: UpdateFeedCommand, member: Member): FeedDetailResult {
        checkBeforeUpload(command, member)
        val newImages = imageUploadService.uploadFeedImages(command.newImages)
        return feedUpdateWriter.write(command, member, newImages)
    }

    private fun checkBeforeUpload(command: UpdateFeedCommand, member: Member) {
        val feedId = FeedId.of(command.feedId)
        val owner = feedRepository.findOwner(feedId) ?: throw FeedException.feedNotFound()
        FeedUpdateRules.requireOwner(owner.memberPk, member)
        FeedUpdateRules.requireFinalImageCount(feedImageRepository.countByFeedId(feedId), command)
        Feed.validateUpdatedContent(command.content)
        if (command.deleteImageIds.isEmpty()) return

        val found = feedImageRepository.countByIdInAndFeedId(command.deleteImageIds, feedId)
        FeedUpdateRules.requireAllFound(found, command.deleteImageIds)
    }

    companion object {
        const val REMOVED_IMAGES_KEPT = "피드 수정으로 빠진 이미지 {}개는 S3에서 지우지 않습니다: feedId={}, urls={}"
    }
}
