package com.example.mykku.feed.application.usecase

import com.example.mykku.common.web.toUploadFile
import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.ImageUploadResult
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.mock.web.MockMultipartFile

@DisplayName("피드 이미지 업로드 위임 테스트")
class FeedImageUploadsTest {

    private val imageUploadService: ImageUploadService = mock()

    @Test
    @DisplayName("받은 파일을 그대로 feed-images 경로 접두로 다건 업로드에 넘기고 결과를 그대로 돌려준다")
    fun `feed-images 접두로 다건 업로드`() {
        val images = listOf(file("a.png"), file("b.png"))
        val results = listOf(ImageUploadResult("https://cdn.test.com/a.png", 1, 2))
        whenever(imageUploadService.uploadImages(images, "feed-images")).thenReturn(results)

        assertThat(imageUploadService.uploadFeedImages(images)).isSameAs(results)
    }

    @Test
    @DisplayName("파일이 없으면 업로드 서비스를 부르지 않고 빈 목록을 돌려준다")
    fun `빈 목록은 업로드하지 않음`() {
        assertThat(imageUploadService.uploadFeedImages(emptyList())).isEmpty()

        verifyNoInteractions(imageUploadService)
    }

    private fun file(name: String) = MockMultipartFile("images", name, "image/png", byteArrayOf(1)).toUploadFile()
}
