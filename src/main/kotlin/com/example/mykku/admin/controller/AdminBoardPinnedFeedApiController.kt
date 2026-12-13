package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.board.PinFeedRequest
import com.example.mykku.admin.dto.board.PinnedFeedResponse
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.feed.application.dto.ExpectedPinnedFeed
import com.example.mykku.feed.application.dto.UnpinBoardFeedCommand
import com.example.mykku.feed.application.port.input.PinBoardFeedUseCase
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/admin/api/v1/boards/{boardId}/pinned-feed")
class AdminBoardPinnedFeedApiController(
    private val pinBoardFeedUseCase: PinBoardFeedUseCase
) {

    @PutMapping
    fun pin(
        @PathVariable boardId: Long,
        @Valid @RequestBody request: PinFeedRequest
    ): ResponseEntity<ApiResponse<PinnedFeedResponse>> {
        val command = request.toCommand(boardId)
        pinBoardFeedUseCase.pin(command)
        return ResponseEntity.ok(ApiResponse(message = "고정 글이 지정되었습니다", data = PinnedFeedResponse.from(command)))
    }

    @DeleteMapping
    fun unpin(
        @PathVariable boardId: Long,
        @RequestParam(required = false) expectedFeedId: Long?
    ): ResponseEntity<ApiResponse<Nothing?>> {
        val expected = expectedFeedId?.let { ExpectedPinnedFeed.Exactly(it) } ?: ExpectedPinnedFeed.Any
        pinBoardFeedUseCase.unpin(UnpinBoardFeedCommand(boardId, expected))
        return ResponseEntity.ok(ApiResponse(message = "고정 글이 해제되었습니다", data = null))
    }
}
