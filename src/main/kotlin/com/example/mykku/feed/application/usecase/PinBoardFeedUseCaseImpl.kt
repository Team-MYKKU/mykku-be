package com.example.mykku.feed.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.util.AfterCommit
import com.example.mykku.feed.application.dto.ExpectedPinnedFeed
import com.example.mykku.feed.application.dto.PinBoardFeedCommand
import com.example.mykku.feed.application.dto.UnpinBoardFeedCommand
import com.example.mykku.feed.application.port.input.PinBoardFeedUseCase
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.exception.FeedsNotInBoardException
import com.example.mykku.feed.exception.PinnedFeedChangedException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PinBoardFeedUseCaseImpl(
    private val boardRepository: BoardRepository,
    private val feedRepository: FeedRepository,
    private val pinnedFeedReader: PinnedFeedReader
) : PinBoardFeedUseCase {

    @Transactional
    override fun pin(command: PinBoardFeedCommand) {
        val board = lockBoard(command.boardId, command.expected)
        val feed = feedRepository.findById(FeedId.of(command.feedId)) ?: throw FeedException.feedNotFound()
        if (feed.boardId != command.boardId) throw FeedsNotInBoardException.forPin(command.feedId)
        boardRepository.updatePinnedFeed(board.id, command.feedId)
        AfterCommit.run { log.info(PIN_LOG, board.id.value, command.feedId, board.pinnedFeedId) }
    }

    @Transactional
    override fun unpin(command: UnpinBoardFeedCommand) {
        val board = lockBoard(command.boardId, command.expected)
        boardRepository.updatePinnedFeed(board.id, null)
        AfterCommit.run { log.info(UNPIN_LOG, board.id.value, board.pinnedFeedId) }
    }

    private fun lockBoard(boardId: Long, expected: ExpectedPinnedFeed): Board {
        val board = boardRepository.findByIdForUpdate(BoardId.of(boardId)) ?: throw BoardException.boardNotFound()
        val shownFeedId = pinnedFeedReader.read(board)?.id?.value
        if (expected.allows(shownFeedId)) return board
        throw PinnedFeedChangedException(boardId, expected, shownFeedId, board.pinnedFeedId)
    }

    companion object {
        private val log = LoggerFactory.getLogger(PinBoardFeedUseCaseImpl::class.java)
        private const val PIN_LOG = "admin pin feed boardId={}, feedId={}, previousFeedId={}"
        private const val UNPIN_LOG = "admin unpin feed boardId={}, previousFeedId={}"
    }
}
