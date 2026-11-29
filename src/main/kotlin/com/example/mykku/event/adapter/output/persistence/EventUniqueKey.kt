package com.example.mykku.event.adapter.output.persistence

import org.hibernate.exception.ConstraintViolationException

enum class EventUniqueKey(val constraintName: String) {
    ATTENDANCE("uk_event_attendance_event_member_date"),
    ENTRY("uk_event_entry_event_member");

    fun isViolatedBy(exception: Throwable): Boolean {
        return generateSequence(exception) { it.cause }
            .filterIsInstance<ConstraintViolationException>()
            .any { it.constraintName?.substringAfterLast('.') == constraintName }
    }
}
