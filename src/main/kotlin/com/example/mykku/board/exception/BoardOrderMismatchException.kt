package com.example.mykku.board.exception

import com.example.mykku.common.exception.BaseDomainException
import com.example.mykku.common.exception.CommonErrorCode

class BoardOrderMismatchException(
    val missingBoardIds: List<Long>,
    val duplicatedBoardIds: List<Long>,
    val unknownBoardIds: List<Long>
) : BaseDomainException(
    CommonErrorCode.INVALID_INPUT,
    "$MESSAGE: missing=$missingBoardIds, duplicated=$duplicatedBoardIds, unknown=$unknownBoardIds"
) {

    companion object {
        const val MESSAGE = "게시판 순서에는 지금 있는 게시판 ID를 빠짐없이 한 번씩만 보내야 합니다"
    }
}
