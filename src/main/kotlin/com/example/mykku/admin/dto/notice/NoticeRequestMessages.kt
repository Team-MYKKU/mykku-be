package com.example.mykku.admin.dto.notice

import com.example.mykku.notice.domain.entity.Notice

object NoticeRequestMessages {
    const val TITLE_REQUIRED = "제목은 필수입니다"
    const val TITLE_SIZE = "제목은 ${Notice.TITLE_MAX_LENGTH}자 이하여야 합니다"
    const val CONTENT_REQUIRED = "본문은 필수입니다"
    const val CONTENT_SIZE = "본문은 ${Notice.CONTENT_MAX_LENGTH}자 이하여야 합니다"
    const val PINNED_REQUIRED = "고정 여부는 필수입니다"
    const val STATUS_REQUIRED = "게시 상태는 필수입니다"
}
