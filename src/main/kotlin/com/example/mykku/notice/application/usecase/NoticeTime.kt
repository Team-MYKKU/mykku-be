package com.example.mykku.notice.application.usecase

import com.example.mykku.common.util.KstTime
import java.time.Clock
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

internal object NoticeTime {

    fun now(clock: Clock): LocalDateTime = KstTime.now(clock).truncatedTo(ChronoUnit.MICROS)
}
