package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.OfficialFeedCreateRequest
import com.example.mykku.admin.dto.feed.OfficialFeedUpdateRequest
import com.example.mykku.admin.service.AdminOfficialFeedService
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedResponse
import com.example.mykku.feed.adapter.input.web.dto.FeedDetailResponse
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile

@RestController
@RequestMapping("/admin/api/v1")
class AdminOfficialFeedApiController(
    private val adminOfficialFeedService: AdminOfficialFeedService
) {

    @PostMapping("/boards/{boardId}/feeds", consumes = ["multipart/form-data"])
    fun create(
        @PathVariable boardId: Long,
        @RequestPart("request") @Valid request: OfficialFeedCreateRequest,
        @RequestPart("images", required = false) images: List<MultipartFile>?
    ): ResponseEntity<ApiResponse<CreateFeedResponse>> {
        val result = adminOfficialFeedService.create(boardId, request, images.orEmpty())
        return ResponseEntity.ok(ApiResponse(message = "공식 계정 글이 작성되었습니다", data = CreateFeedResponse.from(result)))
    }

    @PatchMapping("/feeds/{feedId}", consumes = ["multipart/form-data"])
    fun update(
        @PathVariable feedId: Long,
        @RequestPart("request") @Valid request: OfficialFeedUpdateRequest,
        @RequestPart("images", required = false) images: List<MultipartFile>?
    ): ResponseEntity<ApiResponse<FeedDetailResponse>> {
        val result = adminOfficialFeedService.update(feedId, request, images.orEmpty())
        return ResponseEntity.ok(ApiResponse(message = "공식 계정 글이 수정되었습니다", data = FeedDetailResponse.from(result)))
    }
}
