package com.example.mykku.notice.exception

import com.example.mykku.common.exception.DomainErrorCode
import org.springframework.http.HttpStatus

enum class NoticeErrorCode(
    override val code: String,
    override val status: HttpStatus,
    override val message: String
) : DomainErrorCode {
    NOTICE_NOT_FOUND("NT001", HttpStatus.NOT_FOUND, "공지사항을 찾을 수 없습니다")
}
