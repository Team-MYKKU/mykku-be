package com.example.mykku.notice.application.dto

import com.example.mykku.notice.domain.vo.NoticeStatus

data class CreateNoticeCommand(
    val title: String,
    val content: String,
    val isPinned: Boolean,
    val status: NoticeStatus
)

data class UpdateNoticeCommand(
    val noticeId: Long,
    val title: String,
    val content: String,
    val isPinned: Boolean
)

data class ChangeNoticeStatusCommand(
    val noticeId: Long,
    val status: NoticeStatus
)
