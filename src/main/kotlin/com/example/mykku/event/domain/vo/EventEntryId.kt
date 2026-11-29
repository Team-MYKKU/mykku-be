package com.example.mykku.event.domain.vo

@JvmInline
value class EventEntryId(val value: Long) {
    companion object {
        fun of(value: Long): EventEntryId = EventEntryId(value)
    }
}
