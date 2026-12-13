package com.example.mykku.feed.adapter.input.web.dto

import org.springframework.web.multipart.MultipartFile

/**
 * 컨트롤러가 요청 파트(CreateFeedRequestDto)와 이미지로 직접 만든다. 바인딩·검증 대상이 아니다.
 * 요청 검증은 CreateFeedRequestDto가, 이미지 수 검사는 컨트롤러가 MAX_IMAGE_COUNT로 한다.
 */
data class CreateFeedRequest(
    val title: String,
    val content: String,
    val boardId: Long,
    val images: List<MultipartFile> = emptyList(),
    val tags: List<String> = emptyList()
) {
    companion object {
        const val MAX_CONTENT_LENGTH = 1000
        const val MAX_IMAGE_COUNT = 10
        const val MAX_TAG_COUNT = 7
    }
}
