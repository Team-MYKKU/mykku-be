package com.example.mykku.feed.application.usecase

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.feed.application.dto.FeedDetailResult
import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.entity.FeedImage
import com.example.mykku.feed.domain.entity.FeedTag
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.domain.vo.FeedTagTitles
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.member.domain.entity.Member
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

@Component
class FeedUpdateWriter(
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository,
    private val feedTagRepository: FeedTagRepository,
    private val imageCleanupPort: ImageCleanupPort,
    private val feedDetailAssembler: FeedDetailAssembler,
    private val feedVisibilityGuard: FeedVisibilityGuard
) {

    @Transactional
    fun write(command: UpdateFeedCommand, member: Member, newImages: List<ImageUploadResult>): FeedDetailResult {
        imageCleanupPort.deleteOnRollback(newImages.map { it.url })
        val feed = feedRepository.findByIdForUpdate(FeedId.of(command.feedId)) ?: throw FeedException.feedNotFound()
        val board = feedVisibilityGuard.requireVisibleBoard(feed, command.boardScope)
        FeedUpdateRules.requireOwner(feed.memberPk, member)
        FeedUpdateRules.requireFinalImageCount(feedImageRepository.findByFeedId(feed.requireId()).size, command)

        val updatedFeed = feed.update(command.title, command.content)

        deleteImages(command.deleteImageIds, feed.requireId())
        addNewImages(newImages, feed.requireId())
        val updatedTags = updateTags(command.tags, feed.requireId())

        val savedFeed = feedRepository.update(updatedFeed)
        val remainingImages = feedImageRepository.findByFeedId(savedFeed.requireId())
        return feedDetailAssembler.assemble(savedFeed, board, remainingImages, updatedTags, member.id.value) { member }
    }

    private fun deleteImages(deleteImageIds: List<Long>, feedId: FeedId) {
        if (deleteImageIds.isEmpty()) return

        val imagesToDelete = feedImageRepository.findAllByIdInAndFeedId(deleteImageIds, feedId)
        FeedUpdateRules.requireAllFound(imagesToDelete.size, deleteImageIds)
        feedImageRepository.deleteAllByIds(deleteImageIds)
        val removedUrls = imagesToDelete.map { it.url }
        AfterCommit.run { updateFeedLog.info(REMOVED_IMAGES_KEPT, removedUrls.size, feedId.value, removedUrls) }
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
        const val REMOVED_IMAGES_KEPT = "피드 수정으로 빠진 이미지 {}개는 S3에서 지우지 않습니다: feedId={}, urls={}"
        private val updateFeedLog = LoggerFactory.getLogger(UpdateFeedUseCaseImpl::class.java)
    }
}
