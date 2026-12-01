package com.example.mykku.util

import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

object DatetimeSecondColumn {

    fun storedValueOf(written: LocalDateTime): LocalDateTime =
        written.roundedHalfUpTo(ChronoUnit.MICROS).roundedHalfUpTo(ChronoUnit.SECONDS)

    private fun LocalDateTime.roundedHalfUpTo(unit: ChronoUnit): LocalDateTime =
        plus(unit.duration.dividedBy(2)).truncatedTo(unit)
}
