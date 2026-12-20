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
import com.example.mykku.like.application.port.output.LikeBoardRepository
import com.example.mykku.like.domain.entity.LikeBoardEntity
import com.example.mykku.like.exception.LikeException
import org.springframework.data.domain.Page
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class LikeBoardUseCaseImpl(
    private val likeBoardRepository: LikeBoardRepository,
    private val boardRepository: BoardRepository
) : LikeBoardUseCase {

    @Transactional
    override fun likeBoard(command: LikeBoardCommand): LikeBoardResult {
        requireNotLiked(command.memberPk, command.boardId)
        validateBoardExists(command.boardId)

        val likeBoard = LikeBoardEntity.create(
            memberPk = command.memberPk,
            boardId = command.boardId
        )

        val saved = likeBoardRepository.save(likeBoard)

        return LikeBoardResult(
            id = saved.requireId().value,
            boardId = saved.boardId
        )
    }

    @Transactional
    override fun unlikeBoard(command: UnlikeBoardCommand) {
        requireLiked(command.memberPk, command.boardId)
        likeBoardRepository.deleteByMemberIdAndBoardId(command.memberPk, command.boardId)
    }

    @Transactional(readOnly = true)
    override fun getLikedBoards(query: GetLikedBoardsQuery): Page<LikeBoardInfoResult> {
        return likeBoardRepository.findAllByMemberIdWithBoardInfo(query.memberPk, query.pageable)
            .map { LikeBoardInfoResult(id = it.id, title = it.title, logo = it.logo) }
    }

    private fun requireNotLiked(memberPk: Long, boardId: Long) {
        if (likeBoardRepository.existsByMemberIdAndBoardId(memberPk, boardId)) {
            throw LikeException.likeBoardAlreadyLiked()
        }
    }

    private fun validateBoardExists(boardId: Long) {
        boardRepository.findById(BoardId.of(boardId)) ?: throw BoardException.boardNotFound()
    }

    private fun requireLiked(memberPk: Long, boardId: Long) {
        if (!likeBoardRepository.existsByMemberIdAndBoardId(memberPk, boardId)) {
            throw LikeException.likeBoardNotFound()
        }
    }
}
