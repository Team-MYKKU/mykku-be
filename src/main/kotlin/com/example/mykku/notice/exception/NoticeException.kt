package com.example.mykku.notice.exception

import com.example.mykku.common.exception.BaseDomainException

class NoticeException(errorCode: NoticeErrorCode) : BaseDomainException(errorCode) {

    companion object {
        fun noticeNotFound(): NoticeException = NoticeException(NoticeErrorCode.NOTICE_NOT_FOUND)
    }
}
