package com.example.mykku.admin.dto.notice

import com.example.mykku.notice.application.dto.ChangeNoticeStatusCommand
import com.example.mykku.notice.domain.vo.NoticeStatus
import jakarta.validation.constraints.NotNull

data class NoticeStatusChangeRequest(
    @field:NotNull(message = NoticeRequestMessages.STATUS_REQUIRED)
    val status: NoticeStatus?
) {
    fun toCommand(noticeId: Long): ChangeNoticeStatusCommand = ChangeNoticeStatusCommand(noticeId, status!!)
}
