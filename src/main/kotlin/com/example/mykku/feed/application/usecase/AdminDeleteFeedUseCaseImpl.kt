package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.port.input.AdminDeleteFeedUseCase
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AdminDeleteFeedUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val feedCascadeDeleter: FeedCascadeDeleter
) : AdminDeleteFeedUseCase {

    @Transactional
    override fun execute(feedId: Long) {
        val feed = feedRepository.findByIdForUpdate(FeedId.of(feedId)) ?: throw FeedException.feedNotFound()
        log.info("admin delete feed id={}, boardId={}, memberId={}", feedId, feed.boardId, feed.memberPk)
        feedCascadeDeleter.deleteFeed(feed)
    }

    companion object {
        private val log = LoggerFactory.getLogger(AdminDeleteFeedUseCaseImpl::class.java)
    }
}
