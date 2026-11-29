package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.BoardFeedCountResponse
import com.example.mykku.admin.dto.feed.BulkDeleteFeedsRequest
import com.example.mykku.admin.dto.feed.BulkDeleteFeedsResponse
import com.example.mykku.admin.dto.feed.FeedsNotInBoardResponse
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.common.exception.ExceptionLoggingSupport
import com.example.mykku.feed.application.port.input.AdminBulkDeleteFeedsUseCase
import com.example.mykku.feed.application.port.input.CountAdminBoardFeedsUseCase
import com.example.mykku.feed.domain.vo.BoardFeedFilter
import com.example.mykku.feed.exception.FeedsNotInBoardException
import jakarta.validation.Valid
import org.slf4j.LoggerFactory
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDateTime

@RestController
@RequestMapping("/admin/api/v1/boards/{boardId}/feeds")
class AdminBoardFeedApiController(
    private val countAdminBoardFeedsUseCase: CountAdminBoardFeedsUseCase,
    private val adminBulkDeleteFeedsUseCase: AdminBulkDeleteFeedsUseCase
) {

    private val logger = LoggerFactory.getLogger(AdminBoardFeedApiController::class.java)

    @GetMapping("/count")
    fun count(
        @PathVariable boardId: Long,
        @RequestParam(required = false)
        @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss", fallbackPatterns = ["yyyy-MM-dd'T'HH:mm"])
        createdBefore: LocalDateTime?,
        @RequestParam(required = false) keyword: String?
    ): ResponseEntity<ApiResponse<BoardFeedCountResponse>> {
        val result = countAdminBoardFeedsUseCase.execute(boardId, BoardFeedFilter.of(createdBefore, keyword))
        val response = BoardFeedCountResponse.from(result)
        return ResponseEntity.ok(ApiResponse(message = "게시판 글 수를 조회했습니다", data = response))
    }

    @PostMapping("/bulk-delete")
    fun bulkDelete(
        @PathVariable boardId: Long,
        @Valid @RequestBody request: BulkDeleteFeedsRequest
    ): ResponseEntity<ApiResponse<BulkDeleteFeedsResponse>> {
        val result = adminBulkDeleteFeedsUseCase.execute(request.toCommand(boardId))
        return ResponseEntity.ok(ApiResponse(message = "게시글을 삭제했습니다", data = BulkDeleteFeedsResponse.from(result)))
    }

    @ExceptionHandler(FeedsNotInBoardException::class)
    fun handleFeedsNotInBoard(exception: FeedsNotInBoardException): ResponseEntity<FeedsNotInBoardResponse> {
        ExceptionLoggingSupport.logException(logger, exception)
        val errorCode = exception.errorCode
        return ResponseEntity
            .status(errorCode.status)
            .contentType(MediaType.APPLICATION_JSON)
            .body(FeedsNotInBoardResponse(errorCode.code, FeedsNotInBoardException.MESSAGE, exception.invalidFeedIds))
    }
}
