package com.example.mykku.common.exception

import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity

/**
 * 에러 응답을 만든다. 모든 예외 핸들러가 이 형식을 쓴다.
 *
 * - 상태: 에러 코드의 상태
 * - Content-Type: application/json (Accept와 상관없이 명시)
 * - 본문: ErrorResponse(code, message). message 기본값은 에러 코드의 message다.
 */
fun DomainErrorCode.toErrorResponseEntity(message: String = this.message): ResponseEntity<ErrorResponse> =
    ResponseEntity
        .status(status)
        .contentType(MediaType.APPLICATION_JSON)
        .body(ErrorResponse(code, message))
