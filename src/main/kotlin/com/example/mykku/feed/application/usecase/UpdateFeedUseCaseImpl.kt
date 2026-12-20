package com.example.mykku.feed.application.usecase

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.feed.application.dto.FeedDetailResult
import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.feed.application.port.input.UpdateFeedUseCase
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.entity.FeedImage
import com.example.mykku.feed.domain.entity.FeedTag
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.domain.vo.FeedTagTitles
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.policy.FeedLimits
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.member.domain.entity.Member
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class UpdateFeedUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository,
    private val feedTagRepository: FeedTagRepository,
    private val imageUploadService: ImageUploadService,
    private val imageCleanupPort: ImageCleanupPort,
    private val feedDetailAssembler: FeedDetailAssembler
) : UpdateFeedUseCase {

    override fun execute(command: UpdateFeedCommand, member: Member): FeedDetailResult {
        val feed = feedRepository.findByIdOrThrow(FeedId.of(command.feedId))
        validateFeedOwner(feed, member)
        validateFinalImageCount(feed, command)

        val updatedFeed = feed.update(command.title, command.content)

        deleteImages(command.deleteImageIds, feed.requireId())
        val newImageResults = imageUploadService.uploadFeedImages(command.newImages)
        imageCleanupPort.deleteOnRollback(newImageResults.map { it.url })
        addNewImages(newImageResults, feed.requireId())
        val updatedTags = updateTags(command.tags, feed.requireId())

        val savedFeed = feedRepository.update(updatedFeed)
        val remainingImages = feedImageRepository.findByFeedId(savedFeed.requireId())
        return feedDetailAssembler.assemble(savedFeed, remainingImages, updatedTags, member.id.value) { member }
    }

    private fun validateFeedOwner(feed: Feed, member: Member) {
        if (!feed.isOwnedBy(member.id.value)) {
            throw FeedException.feedForbiddenAccess()
        }
    }

    private fun validateFinalImageCount(feed: Feed, command: UpdateFeedCommand) {
        val existingImages = feedImageRepository.findByFeedId(feed.requireId())
        val existingImageCount = existingImages.size
        val deleteImageCount = command.deleteImageIds.size
        val newImageCount = command.newImages.size
        val finalImageCount = existingImageCount - deleteImageCount + newImageCount

        if (finalImageCount > FeedLimits.IMAGE_MAX_COUNT) {
            throw FeedException.feedImageLimitExceeded()
        }
    }

    private fun deleteImages(deleteImageIds: List<Long>, feedId: FeedId) {
        if (deleteImageIds.isEmpty()) return

        val imagesToDelete = feedImageRepository.findAllByIdInAndFeedId(deleteImageIds, feedId)
        if (imagesToDelete.size != deleteImageIds.size) {
            throw FeedException.feedImageNotFound()
        }
        feedImageRepository.deleteAllByIds(deleteImageIds)
        val removedUrls = imagesToDelete.map { it.url }
        AfterCommit.run { log.info(REMOVED_IMAGES_KEPT, removedUrls.size, feedId.value, removedUrls) }
    }

    private fun addNewImages(imageResults: List<ImageUploadResult>, feedId: FeedId) {
        if (imageResults.isEmpty()) return

        val newFeedImages = imageResults.map { imageResult ->
            FeedImage.create(
                url = imageResult.url,
                width = imageResult.width,
                height = imageResult.height,
                feedId = feedId
            )
        }
        feedImageRepository.saveAll(newFeedImages, feedId)
    }

    private fun updateTags(tags: List<String>?, feedId: FeedId): List<FeedTag> {
        if (tags == null) {
            return feedTagRepository.findByFeedId(feedId)
        }

        feedTagRepository.deleteAllByFeedId(feedId)

        val feedTags = FeedTagTitles.of(tags).values.map { tagTitle ->
            FeedTag.create(feedId = feedId, title = tagTitle)
        }
        return feedTagRepository.saveAll(feedTags, feedId)
    }

    companion object {
        private val log = LoggerFactory.getLogger(UpdateFeedUseCaseImpl::class.java)
        const val REMOVED_IMAGES_KEPT = "피드 수정으로 빠진 이미지 {}개는 S3에서 지우지 않습니다: feedId={}, urls={}"
    }
}
