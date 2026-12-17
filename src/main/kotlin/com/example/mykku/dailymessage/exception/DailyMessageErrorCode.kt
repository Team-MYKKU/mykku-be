package com.example.mykku.dailymessage.exception

import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.dailymessage.policy.DailyMessageLimits
import org.springframework.http.HttpStatus

enum class DailyMessageErrorCode(
    override val code: String,
    override val status: HttpStatus,
    override val message: String
) : DomainErrorCode {

    DAILY_MESSAGE_NOT_FOUND("DM001", HttpStatus.NOT_FOUND, "일상 메시지를 찾을 수 없습니다"),
    DAILY_MESSAGE_COMMENT_NOT_FOUND("DM002", HttpStatus.NOT_FOUND, "일상 메시지 댓글을 찾을 수 없습니다"),

    DAILY_MESSAGE_CONTENT_TOO_LONG(
        "DM101",
        HttpStatus.BAD_REQUEST,
        "일상 메시지 내용은 ${DailyMessageLimits.CONTENT_MAX_LENGTH}자 이하여야 합니다"
    ),
    DAILY_MESSAGE_COMMENT_CONTENT_TOO_LONG(
        "DM102",
        HttpStatus.BAD_REQUEST,
        "일상 메시지 댓글은 ${DailyMessageLimits.COMMENT_CONTENT_MAX_LENGTH}자 이하여야 합니다"
    ),
    REPLY_DEPTH_EXCEEDED("DM103", HttpStatus.BAD_REQUEST, "답글에는 답글을 작성할 수 없습니다"),

    COMMENT_FORBIDDEN_ACCESS("DM201", HttpStatus.FORBIDDEN, "댓글에 접근할 권한이 없습니다"),

    DAILY_MESSAGE_DATE_ALREADY_EXISTS("DM301", HttpStatus.CONFLICT, "해당 날짜의 일상 메시지가 이미 존재합니다")
}
