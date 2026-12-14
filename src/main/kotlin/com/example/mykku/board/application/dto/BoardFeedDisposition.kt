package com.example.mykku.board.application.dto

/**
 * 게시판을 지우기 전에 그 게시판의 글을 어떻게 처리할지 검증한 결과다.
 */
sealed interface BoardFeedDisposition {

    /** 글이 없다. 처리 방식과 대상 게시판은 보지 않는다. */
    data object None : BoardFeedDisposition

    data object Delete : BoardFeedDisposition

    data class Move(val targetBoardId: Long) : BoardFeedDisposition
}
