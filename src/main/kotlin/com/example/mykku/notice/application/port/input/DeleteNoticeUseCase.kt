package com.example.mykku.notice.application.port.input

interface DeleteNoticeUseCase {
    fun execute(noticeId: Long)
}
