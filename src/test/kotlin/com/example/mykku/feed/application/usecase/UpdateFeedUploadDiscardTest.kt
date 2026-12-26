package com.example.mykku.feed.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.web.toUploadFile
import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.member.domain.entity.Member
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.mock.web.MockMultipartFile
import org.springframework.transaction.CannotCreateTransactionException

@ExtendWith(MockitoExtension::class)
@DisplayName("피드 수정 - 업로드 뒤 쓰기 트랜잭션을 열지 못하면 올린 이미지를 버리고, 연 뒤의 실패는 롤백 정리에 맡긴다 (BUG-20 리뷰 반영)")
class UpdateFeedUploadDiscardTest {

    @Mock
    private lateinit var feedUpdatePrecheck: FeedUpdatePrecheck

    @Mock
    private lateinit var imageUploadService: ImageUploadService

    @Mock
    private lateinit var imageCleanupPort: ImageCleanupPort

    @Mock
    private lateinit var feedUpdateWriter: FeedUpdateWriter

    private val image = MockMultipartFile("images", "new.png", "image/png", "img".toByteArray()).toUploadFile()

    private val command = UpdateFeedCommand(FEED_ID, null, null, null, emptyList(), listOf(image), ViewerScope.GENERAL)

    private val member = mock<Member>()

    private val useCase by lazy {
        UpdateFeedUseCaseImpl(feedUpdatePrecheck, imageUploadService, imageCleanupPort, feedUpdateWriter)
    }

    @Test
    fun `쓰기 트랜잭션을 열지 못하면 올린 이미지를 버리고 같은 예외를 던진다`() {
        val failure = CannotCreateTransactionException("pool exhausted")
        whenever(imageUploadService.uploadImages(any(), any())).thenReturn(listOf(ImageUploadResult(URL, 10, 10)))
        whenever(feedUpdateWriter.write(command, member, listOf(ImageUploadResult(URL, 10, 10)))).thenThrow(failure)

        assertThrows<CannotCreateTransactionException> { useCase.execute(command, member) }

        verify(imageCleanupPort).discard(listOf(URL))
    }

    @Test
    fun `쓰기 트랜잭션 안의 실패는 직접 버리지 않는다`() {
        val uploaded = listOf(ImageUploadResult(URL, 10, 10))
        whenever(imageUploadService.uploadImages(any(), any())).thenReturn(uploaded)
        whenever(feedUpdateWriter.write(command, member, uploaded)).thenThrow(DataIntegrityViolationException("dup"))

        assertThrows<DataIntegrityViolationException> { useCase.execute(command, member) }

        verifyNoInteractions(imageCleanupPort)
    }

    private companion object {
        const val FEED_ID = 10L
        const val URL = "https://cdn.example.com/feed-images/new.png"
    }
}
