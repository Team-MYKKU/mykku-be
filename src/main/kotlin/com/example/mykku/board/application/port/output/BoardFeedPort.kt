package com.example.mykku.board.application.port.output

interface BoardFeedPort {
    fun countByBoardId(boardId: Long): Int
    fun moveFeeds(fromBoardId: Long, toBoardId: Long)
    fun deleteFeeds(boardId: Long)
}
