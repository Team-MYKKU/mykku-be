package com.example.mykku.common.exception

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType

@DisplayName("에러 응답 생성 - 상태·Content-Type·본문은 에러 코드에서 온다")
class ErrorResponseEntityTest {

    @Test
    fun `기본 message는 에러 코드의 message다`() {
        val entity = CommonErrorCode.DATA_INTEGRITY_VIOLATION.toErrorResponseEntity()

        assertThat(entity.statusCode).isEqualTo(HttpStatus.CONFLICT)
        assertThat(entity.headers.contentType).isEqualTo(MediaType.APPLICATION_JSON)
        assertThat(entity.headers.toSingleValueMap()).containsOnlyKeys("Content-Type")
        assertThat(entity.body).isEqualTo(ErrorResponse("C302", "이미 존재하는 값이거나 참조할 수 없는 값입니다"))
    }

    @Test
    fun `message를 주면 code와 상태는 그대로 두고 message만 바꾼다`() {
        val entity = CommonErrorCode.INVALID_INPUT.toErrorResponseEntity("a, b")

        assertThat(entity.statusCode).isEqualTo(HttpStatus.BAD_REQUEST)
        assertThat(entity.headers.contentType).isEqualTo(MediaType.APPLICATION_JSON)
        assertThat(entity.body).isEqualTo(ErrorResponse("C101", "a, b"))
    }
}
