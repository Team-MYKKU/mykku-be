package com.example.mykku.like.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.like.application.dto.GetLikedBoardsQuery
import com.example.mykku.like.application.dto.LikeBoardCommand
import com.example.mykku.like.application.dto.LikeBoardInfoResult
import com.example.mykku.like.application.dto.LikeBoardResult
import com.example.mykku.like.application.dto.UnlikeBoardCommand
import com.example.mykku.like.application.port.input.LikeBoardUseCase
import com.example.mykku.like.application.port.output.LikeBoardPort
import com.example.mykku.like.domain.entity.LikeBoardEntity
import com.example.mykku.like.exception.LikeException
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class LikeBoardService(
    private val likeBoardPort: LikeBoardPort,
    private val boardRepository: BoardRepository
) : LikeBoardUseCase {

    @Transactional
    override fun likeBoard(command: LikeBoardCommand): LikeBoardResult {
        validateNotAlreadyLiked(command.memberId, command.boardId)
        validateBoardExists(command.boardId)

        val likeBoard = LikeBoardEntity.create(
            memberId = command.memberId,
            boardId = command.boardId
        )

        val saved = likeBoardPort.save(likeBoard)

        return LikeBoardResult(
            id = saved.requireId().value,
            memberId = saved.memberId,
            boardId = saved.boardId
        )
    }

    @Transactional
    override fun unlikeBoard(command: UnlikeBoardCommand) {
        validateAlreadyLiked(command.memberId, command.boardId)
        likeBoardPort.deleteByMemberIdAndBoardId(command.memberId, command.boardId)
    }

    @Transactional(readOnly = true)
    override fun getLikedBoards(query: GetLikedBoardsQuery): Page<LikeBoardInfoResult> {
        val pageable = PageRequest.of(
            query.page,
            query.size,
            Sort.by(Sort.Direction.DESC, "createdAt")
        )
        return likeBoardPort.findAllByMemberIdWithBoardInfo(query.memberId, pageable)
            .map { LikeBoardInfoResult(id = it.id, title = it.title, logo = it.logo) }
    }

    private fun validateNotAlreadyLiked(memberId: Long, boardId: Long) {
        if (likeBoardPort.existsByMemberIdAndBoardId(memberId, boardId)) {
            throw LikeException.likeBoardAlreadyLiked()
        }
    }

    private fun validateBoardExists(boardId: Long) {
        boardRepository.findById(BoardId.of(boardId)) ?: throw BoardException.boardNotFound()
    }

    private fun validateAlreadyLiked(memberId: Long, boardId: Long) {
        if (!likeBoardPort.existsByMemberIdAndBoardId(memberId, boardId)) {
            throw LikeException.likeBoardNotFound()
        }
    }
}
