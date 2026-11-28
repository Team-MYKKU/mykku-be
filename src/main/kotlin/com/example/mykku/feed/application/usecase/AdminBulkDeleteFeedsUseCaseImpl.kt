package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.feed.application.dto.BulkDeleteFeedsCommand
import com.example.mykku.feed.application.dto.BulkDeleteFeedsCommand.Companion.MAX_FEEDS_PER_CALL
import com.example.mykku.feed.application.dto.BulkDeleteFeedsResult
import com.example.mykku.feed.application.port.input.AdminBulkDeleteFeedsUseCase
import com.example.mykku.feed.application.port.output.AdminFeedQueryRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedsNotInBoardException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

@Service
class AdminBulkDeleteFeedsUseCaseImpl(
    private val boardRepository: BoardRepository,
    private val feedRepository: FeedRepository,
    private val adminFeedQueryRepository: AdminFeedQueryRepository,
    private val feedCascadeDeleter: FeedCascadeDeleter
) : AdminBulkDeleteFeedsUseCase {

    @Transactional(isolation = Isolation.READ_COMMITTED)
    override fun execute(command: BulkDeleteFeedsCommand): BulkDeleteFeedsResult {
        if (!boardRepository.existsById(BoardId.of(command.boardId))) throw BoardException.boardNotFound()
        val feeds = when (command) {
            is BulkDeleteFeedsCommand.ByIds -> feedsInBoard(command)
            is BulkDeleteFeedsCommand.ByFilter -> newestMatching(command)
        }
        feeds.forEach { feedCascadeDeleter.deleteFeed(it) }
        val result = BulkDeleteFeedsResult(feeds.size, remainingAfter(command))
        afterCommit { logDeletion(command, feeds, result) }
        return result
    }

    private fun feedsInBoard(command: BulkDeleteFeedsCommand.ByIds): List<Feed> {
        val requested = command.feedIds.distinct()
        val feeds = feedRepository.findAllByIds(requested.map { FeedId.of(it) })
            .filter { it.boardId == command.boardId }
        val invalid = requested - feeds.map { it.id!!.value }.toSet()
        if (invalid.isNotEmpty()) throw FeedsNotInBoardException(invalid)
        return feeds
    }

    private fun newestMatching(command: BulkDeleteFeedsCommand.ByFilter): List<Feed> {
        val ids = adminFeedQueryRepository.findNewestIds(command.boardId, command.filter, MAX_FEEDS_PER_CALL)
        return feedRepository.findAllByIds(ids)
    }

    private fun remainingAfter(command: BulkDeleteFeedsCommand): Long = when (command) {
        is BulkDeleteFeedsCommand.ByIds -> 0
        is BulkDeleteFeedsCommand.ByFilter -> adminFeedQueryRepository.count(command.boardId, command.filter)
    }

    private fun logDeletion(command: BulkDeleteFeedsCommand, feeds: List<Feed>, result: BulkDeleteFeedsResult) {
        val filter = (command as? BulkDeleteFeedsCommand.ByFilter)?.filter
        log.info(
            "admin bulk delete feeds boardId={}, mode={}, createdBefore={}, keyword={}, deleted={}, remaining={}, " +
                "feedIds={}",
            command.boardId,
            command.mode,
            filter?.createdBefore,
            filter?.titleKeyword?.let(::escapeLineBreaks),
            result.deletedCount,
            result.remainingCount,
            feeds.map { it.id!!.value }
        )
    }

    private fun escapeLineBreaks(value: String): String = value.replace("\r", "\\r").replace("\n", "\\n")

    private fun afterCommit(action: () -> Unit) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return action()
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = action()
        })
    }

    companion object {
        private val log = LoggerFactory.getLogger(AdminBulkDeleteFeedsUseCaseImpl::class.java)
    }
}
