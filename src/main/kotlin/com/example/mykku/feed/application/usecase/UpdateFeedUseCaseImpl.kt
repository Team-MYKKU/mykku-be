package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.dto.FeedDetailResult
import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.feed.application.port.input.UpdateFeedUseCase
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.member.domain.entity.Member
import org.springframework.stereotype.Service
import org.springframework.transaction.CannotCreateTransactionException
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UpdateFeedUseCaseImpl(
    private val feedUpdatePrecheck: FeedUpdatePrecheck,
    private val imageUploadService: ImageUploadService,
    private val imageCleanupPort: ImageCleanupPort,
    private val feedUpdateWriter: FeedUpdateWriter
) : UpdateFeedUseCase {

    override fun execute(command: UpdateFeedCommand, member: Member): FeedDetailResult {
        feedUpdatePrecheck.check(command, member)
        val newImages = imageUploadService.uploadFeedImages(command.newImages)
        return writeOrDiscard(command, member, newImages)
    }

    private fun writeOrDiscard(
        command: UpdateFeedCommand,
        member: Member,
        newImages: List<ImageUploadResult>
    ): FeedDetailResult =
        try {
            feedUpdateWriter.write(command, member, newImages)
        } catch (exception: CannotCreateTransactionException) {
            imageCleanupPort.discard(newImages.map { it.url })
            throw exception
        }
}
