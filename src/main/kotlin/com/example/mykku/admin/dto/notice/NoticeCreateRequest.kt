package com.example.mykku.admin.dto.notice

import com.example.mykku.notice.application.dto.CreateNoticeCommand
import com.example.mykku.notice.domain.entity.Notice
import com.example.mykku.notice.domain.vo.NoticeStatus
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

data class NoticeCreateRequest(
    @field:NotBlank(message = NoticeRequestMessages.TITLE_REQUIRED)
    @field:Size(max = Notice.TITLE_MAX_LENGTH, message = NoticeRequestMessages.TITLE_SIZE)
    val title: String,

    @field:NotBlank(message = NoticeRequestMessages.CONTENT_REQUIRED)
    @field:Size(max = Notice.CONTENT_MAX_LENGTH, message = NoticeRequestMessages.CONTENT_SIZE)
    val content: String,

    @field:NotNull(message = NoticeRequestMessages.PINNED_REQUIRED)
    val isPinned: Boolean?,

    @field:NotNull(message = NoticeRequestMessages.STATUS_REQUIRED)
    val status: NoticeStatus?
) {
    fun toCommand(): CreateNoticeCommand = CreateNoticeCommand(title, content, isPinned!!, status!!)
}
