package com.example.mykku.common.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockMultipartFile

@DisplayName("MultipartFile을 UploadFile로 감싸기")
class MultipartUploadFilesTest {

    @Test
    fun `이름·타입·크기·빈 파일 여부를 그대로 옮기고 바이트는 읽을 때 가져온다`() {
        var reads = 0
        val file = object : MockMultipartFile("image", "a.png", "image/png", byteArrayOf(1, 2, 3)) {
            override fun getBytes(): ByteArray = super.getBytes().also { reads++ }
        }

        val upload = file.toUploadFile()

        assertThat(listOf(upload.originalFilename, upload.contentType)).containsExactly("a.png", "image/png")
        assertThat(upload.size).isEqualTo(3L)
        assertThat(upload.isEmpty).isFalse()
        assertThat(reads).isZero()
        assertThat(upload.readBytes()).containsExactly(1, 2, 3)
        assertThat(reads).isEqualTo(1)
    }

    @Test
    fun `빈 파일과 목록도 같은 순서로 옮긴다`() {
        val files = listOf(
            MockMultipartFile("i", "b.png", null, ByteArray(0)),
            MockMultipartFile("i", "c.gif", null, byteArrayOf(9))
        )

        val uploads = files.toUploadFiles()

        assertThat(uploads.map { it.originalFilename }).containsExactly("b.png", "c.gif")
        assertThat(uploads.map { it.isEmpty }).containsExactly(true, false)
        assertThat(uploads[0].contentType).isNull()
    }
}
