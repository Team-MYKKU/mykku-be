package com.example.mykku.admin.service

import ch.qos.logback.classic.Level
import com.example.mykku.image.ImageUploadService
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@DisplayName("UploadedImageRollback - 수정이 실패하면 올린 이미지를 하나씩 지우려 하고, 지우지 못해도 WARN만 남기고 원래 예외를 던진다")
class UploadedImageRollbackTest {

    private val imageUploadService: ImageUploadService = mock()
    private val rollback = UploadedImageRollback(imageUploadService)

    @Test
    fun `삭제가 실패해도 나머지 이미지를 지우려 하고 원래 예외를 그대로 던지며 WARN을 남긴다`() {
        val failure = IllegalStateException("수정 실패")
        doThrow(RuntimeException("저장소 오류")).whenever(imageUploadService).delete(FIRST)

        val (thrown, warnings) = LogCapture(UploadedImageRollback::class.java).use { logs ->
            assertThrows<IllegalStateException> { rollback.runOrDelete(listOf(FIRST, SECOND)) { throw failure } } to
                logs.messages(Level.WARN)
        }

        assertThat(thrown).isSameAs(failure)
        verify(imageUploadService).delete(SECOND)
        assertThat(warnings).containsExactly("업로드한 이미지를 되돌리지 못했습니다: $FIRST")
    }

    @Test
    fun `수정이 성공하면 이미지를 지우지 않고 결과를 돌려준다`() {
        assertThat(rollback.runOrDelete(listOf(FIRST)) { "결과" }).isEqualTo("결과")
        verifyNoInteractions(imageUploadService)
    }

    private companion object {
        const val FIRST = "https://test-bucket.s3.amazonaws.com/images/first.jpg"
        const val SECOND = "https://test-bucket.s3.amazonaws.com/images/second.jpg"
    }
}
