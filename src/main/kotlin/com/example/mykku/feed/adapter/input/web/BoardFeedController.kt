package com.example.mykku.feed.adapter.input.web

import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.common.util.PageableValidator
import com.example.mykku.feed.application.dto.GetPinnedFeedsQuery
import com.example.mykku.feed.application.dto.GetPopularFeedsQuery
import com.example.mykku.feed.application.dto.ListFeedsQuery
import com.example.mykku.feed.application.port.input.GetPinnedFeedsUseCase
import com.example.mykku.feed.application.port.input.GetPopularFeedsUseCase
import com.example.mykku.feed.application.port.input.ListFeedsUseCase
import com.example.mykku.member.domain.entity.Member
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/boards")
class BoardFeedController(
    private val listFeedsUseCase: ListFeedsUseCase,
    private val getPopularFeedsUseCase: GetPopularFeedsUseCase,
    private val getPinnedFeedsUseCase: GetPinnedFeedsUseCase
) {
    @GetMapping("/{boardId}/feeds")
    fun getFeedsByBoard(
        @PathVariable boardId: Long,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @CurrentMember(required = false) member: Member?
    ): ResponseEntity<ApiResponse<PagedFeedsResponse>> {
        val pageable = PageableValidator.validateAndCreate(page, size)
        val query = ListFeedsQuery(
            boardId = boardId,
            memberPk = member?.id?.value,
            pageable = pageable,
            scope = scopeOf(member)
        )
        val result = listFeedsUseCase.execute(query)
        return ResponseEntity.ok(
            ApiResponse(
                message = "보드별 피드 목록을 성공적으로 조회했습니다.",
                data = PagedFeedsResponse.from(result)
            )
        )
    }

    @GetMapping("/{boardId}/feeds/popular")
    fun getPopularFeedsByBoard(
        @PathVariable boardId: Long,
        @CurrentMember(required = false) member: Member?
    ): ResponseEntity<ApiResponse<PopularFeedsResponse>> {
        val query = GetPopularFeedsQuery(boardId = boardId, memberPk = member?.id?.value, scope = scopeOf(member))
        val result = getPopularFeedsUseCase.execute(query)
        return ResponseEntity.ok(
            ApiResponse(
                message = "인기 피드 목록을 성공적으로 조회했습니다.",
                data = PopularFeedsResponse.from(result)
            )
        )
    }

    @GetMapping("/{boardId}/feeds/pinned")
    fun getPinnedFeedsByBoard(
        @PathVariable boardId: Long,
        @CurrentMember(required = false) member: Member?
    ): ResponseEntity<ApiResponse<PinnedFeedsResponse>> {
        val query = GetPinnedFeedsQuery(boardId = boardId, memberPk = member?.id?.value, scope = scopeOf(member))
        val result = getPinnedFeedsUseCase.execute(query)
        return ResponseEntity.ok(
            ApiResponse(
                message = "고정 피드 목록을 성공적으로 조회했습니다.",
                data = PinnedFeedsResponse.from(result)
            )
        )
    }

    private fun scopeOf(member: Member?): ViewerScope = member?.viewerScope() ?: ViewerScope.GENERAL
}
