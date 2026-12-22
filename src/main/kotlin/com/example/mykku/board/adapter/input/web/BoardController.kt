package com.example.mykku.board.adapter.input.web

import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.board.application.dto.ListBoardsQuery
import com.example.mykku.board.application.port.input.ListBoardsUseCase
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.member.domain.entity.Member
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/boards")
class BoardController(
    private val listBoardsUseCase: ListBoardsUseCase
) {
    @GetMapping
    fun getBoards(
        @CurrentMember(required = false) member: Member?
    ): ResponseEntity<ApiResponse<BoardResponses>> {
        val results = listBoardsUseCase.execute(ListBoardsQuery(member?.viewerScope() ?: ViewerScope.GENERAL))
        val response = BoardResponses(
            boards = results.map { BoardResponse.from(it) }
        )
        return ResponseEntity.ok(
            ApiResponse(
                message = "게시판 목록을 성공적으로 조회했습니다.",
                data = response
            )
        )
    }
}
