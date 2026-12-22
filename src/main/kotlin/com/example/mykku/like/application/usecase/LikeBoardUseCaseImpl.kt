package com.example.mykku.like.application.usecase

import com.example.mykku.board.application.port.output.BoardRepository
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.board.exception.BoardException
import com.example.mykku.common.domain.vo.ViewerScope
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
        val scope = command.scope.requireViewer()
        requireNotLiked(command.memberPk, command.boardId)
        requireVisibleBoard(command.boardId, scope)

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
        if (likeBoardRepository.deleteByMemberIdAndBoardId(command.memberPk, command.boardId) == 0) {
            throw LikeException.likeBoardNotFound()
        }
    }

    @Transactional(readOnly = true)
    override fun getLikedBoards(query: GetLikedBoardsQuery): Page<LikeBoardInfoResult> {
        val hiddenBoardIds = boardRepository.findIdsHiddenFrom(query.scope.requireViewer().visibilities)
        return likeBoardRepository.findAllByMemberPkExcludingBoards(query.memberPk, hiddenBoardIds, query.pageable)
            .map { LikeBoardInfoResult(id = it.id, title = it.title, logo = it.logo) }
    }

    private fun requireNotLiked(memberPk: Long, boardId: Long) {
        if (likeBoardRepository.existsByMemberIdAndBoardId(memberPk, boardId)) {
            throw LikeException.likeBoardAlreadyLiked()
        }
    }

    private fun requireVisibleBoard(boardId: Long, scope: ViewerScope) {
        val board = boardRepository.findById(BoardId.of(boardId)) ?: throw BoardException.boardNotFound()
        board.requireVisibleTo(scope)
    }
}
