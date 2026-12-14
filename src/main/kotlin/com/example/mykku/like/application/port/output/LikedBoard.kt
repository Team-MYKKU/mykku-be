package com.example.mykku.like.application.port.output

/**
 * 회원이 즐겨찾기한 게시판 한 건의 읽기 모델이다. id는 즐겨찾기(like_board) 행의 id다.
 */
data class LikedBoard(
    val id: Long,
    val title: String,
    val logo: String
)
