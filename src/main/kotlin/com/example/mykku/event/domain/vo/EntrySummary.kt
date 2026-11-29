package com.example.mykku.event.domain.vo

data class EntrySummary(
    val hasEntered: Boolean,
    val isEnterable: Boolean
) {
    companion object {
        fun of(hasEntered: Boolean, phase: EventPhase): EntrySummary {
            return EntrySummary(
                hasEntered = hasEntered,
                isEnterable = phase == EventPhase.IN_PROGRESS && !hasEntered
            )
        }
    }
}
