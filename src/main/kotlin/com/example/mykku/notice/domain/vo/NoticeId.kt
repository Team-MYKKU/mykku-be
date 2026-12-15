package com.example.mykku.notice.domain.vo

@JvmInline
value class NoticeId(val value: Long) {
    companion object {
        fun of(value: Long): NoticeId = NoticeId(value)
    }
}
