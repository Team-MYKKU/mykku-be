package com.example.mykku.util

import com.example.mykku.common.exception.DomainErrorCode
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.springframework.http.MediaType
import java.nio.charset.StandardCharsets.UTF_8

object ErrorResponseBytes {

    fun of(errorCode: DomainErrorCode, message: String = errorCode.message): String =
        Jackson2Mappers.PLAIN.writeValueAsString(mapOf("code" to errorCode.code, "message" to message))

    fun assertExact(response: Response, errorCode: DomainErrorCode, message: String = errorCode.message) {
        assertThat(response.statusCode).isEqualTo(errorCode.status.value())
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(of(errorCode, message))
    }
}
